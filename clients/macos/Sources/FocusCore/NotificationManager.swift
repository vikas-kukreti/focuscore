import Foundation
import UserNotifications

/// Manages UNUserNotificationCenter authorization, actionable categories, and triggers.
///
/// - Pomodoro completion → `pomodoro-complete` category (Start Break / Extend 5m / Mark Done)
/// - Task reminders → `task-reminder` category (Snooze 10m / Snooze 1h / Complete)
@MainActor
public final class NotificationManager: NSObject, UNUserNotificationCenterDelegate {
    public static let shared = NotificationManager()

    private let center = UNUserNotificationCenter.current()
    private var rescheduleGeneration: UInt64 = 0

    private override init() {
        super.init()
        center.delegate = self
    }

    /// Request notification authorization and register actionable categories.
    public func requestAuthorization() async -> Bool {
        let granted = (try? await center.requestAuthorization(options: [.alert, .sound, .badge])) ?? false
        registerCategories()
        if granted {
            let service = FocusCoreService.shared
            if service.isOpen && !service.tasks.isEmpty {
                await rescheduleTaskReminders(tasks: service.tasks)
            }
        }
        return granted
    }

    public func registerCategories() {
        let pomodoroComplete = UNNotificationCategory(
            identifier: "pomodoro-complete",
            actions: [
                UNNotificationAction(identifier: "start-break", title: "Start Break", options: []),
                UNNotificationAction(identifier: "extend-5m", title: "Extend 5m", options: []),
                UNNotificationAction(identifier: "mark-done", title: "Mark Done",
                                     options: [.authenticationRequired])
            ],
            intentIdentifiers: [],
            hiddenPreviewsBodyPlaceholder: "",
            categorySummaryFormat: nil,
            options: [.customDismissAction]
        )

        let taskReminder = UNNotificationCategory(
            identifier: "task-reminder",
            actions: [
                UNNotificationAction(identifier: "snooze-10m", title: "Snooze 10m", options: []),
                UNNotificationAction(identifier: "snooze-1h", title: "Snooze 1h", options: []),
                UNNotificationAction(identifier: "complete-task", title: "Complete", options: [])
            ],
            intentIdentifiers: [],
            hiddenPreviewsBodyPlaceholder: "",
            categorySummaryFormat: nil,
            options: [.customDismissAction]
        )

        center.setNotificationCategories([pomodoroComplete, taskReminder])
    }

    // MARK: - Scheduling

    /// Post an immediate break-start notification with a rotating quote.
    public func scheduleBreakStarted(taskId: UUID?, title: String) {
        let content = UNMutableNotificationContent()
        content.title = "Break time"
        content.body = Quotes.breakQuote()
        content.categoryIdentifier = "pomodoro-complete"
        content.sound = .default
        if let taskId {
            content.userInfo = ["taskId": taskId.uuidString]
        }
        let request = UNNotificationRequest(
            identifier: "break-start",
            content: content,
            trigger: nil
        )
        center.add(request)
    }

    /// Post an immediate break-finished notification.
    public func scheduleBreakEnded() {
        let content = UNMutableNotificationContent()
        content.title = "Break complete"
        content.body = Quotes.endQuote()
        content.categoryIdentifier = "pomodoro-complete"
        content.sound = .default
        center.add(UNNotificationRequest(identifier: "break-end", content: content, trigger: nil))
    }

    /// Post an immediate Pomodoro completion notification.
    public func schedulePomodoroCompletion(taskId: UUID, title: String) {
        let content = UNMutableNotificationContent()
        content.title = "Pomodoro complete"
        content.body = title
        content.categoryIdentifier = "pomodoro-complete"
        content.sound = .default
        content.userInfo = ["taskId": taskId.uuidString]
        let request = UNNotificationRequest(
            identifier: "pomodoro-\(taskId.uuidString)",
            content: content,
            trigger: nil
        )
        center.add(request) { error in
            if let error = error {
                print("FocusCore: failed to post pomodoro notification: \(error)")
            }
        }
    }

    /// Removes all pending `task-reminder-*` notifications and reschedules valid live reminders.
    public func rescheduleTaskReminders(tasks: [TaskModel]) async {
        rescheduleGeneration &+= 1
        let generation = rescheduleGeneration

        let pendingIds = await Self.fetchPendingReminderIds()
        guard generation == rescheduleGeneration else { return }
        if !pendingIds.isEmpty {
            center.removePendingNotificationRequests(withIdentifiers: pendingIds)
        }

        let authorized = await Self.fetchIsAuthorized()
        guard generation == rescheduleGeneration, authorized else { return }
        scheduleTaskReminders(tasks: tasks)
    }

    /// Schedules calendar notifications for all live tasks with an active future reminder.
    public func scheduleTaskReminders(tasks: [TaskModel], now: Date = Date()) {
        let calendar = Calendar.current
        for task in tasks {
            guard let fireDate = Self.reminderFireDate(for: task, now: now, calendar: calendar) else {
                continue
            }
            let content = UNMutableNotificationContent()
            content.title = task.title
            let detail = Self.reminderDetail(for: task)
            if !detail.isEmpty {
                content.body = detail
            }
            content.categoryIdentifier = "task-reminder"
            content.sound = .default
            content.userInfo = ["taskId": task.id.uuidString]

            let comps = calendar.dateComponents(
                [.year, .month, .day, .hour, .minute, .second],
                from: fireDate
            )
            let trigger = UNCalendarNotificationTrigger(dateMatching: comps, repeats: false)
            let request = UNNotificationRequest(
                identifier: Self.reminderIdentifier(for: task.id),
                content: content,
                trigger: trigger
            )
            center.add(request) { error in
                if let error = error {
                    print("FocusCore: failed to schedule task reminder: \(error)")
                }
            }
        }
    }

    public static func reminderIdentifier(for taskId: UUID) -> String {
        "task-reminder-\(taskId.uuidString)"
    }

    public static func reminderFireDate(
        for task: TaskModel,
        now: Date = Date(),
        calendar: Calendar = .current
    ) -> Date? {
        guard task.deletedAt == nil,
              task.status != "done",
              task.reminderEnabled,
              let scheduledDate = task.scheduledDate,
              let reminderTimeMin = task.reminderTimeMin else {
            return nil
        }

        let clampedMin = max(0, min(1439, reminderTimeMin))
        var comps = calendar.dateComponents([.year, .month, .day], from: scheduledDate)
        comps.hour = clampedMin / 60
        comps.minute = clampedMin % 60
        comps.second = 0
        guard let scheduledReminderDate = calendar.date(from: comps) else {
            return nil
        }

        let offsetMin = max(0, task.reminderOffsetMin)
        let baseFireDate: Date
        if offsetMin > 0 && offsetMin % 1440 == 0 {
            let offsetDays = offsetMin / 1440
            baseFireDate = calendar.date(byAdding: .day, value: -offsetDays, to: scheduledReminderDate)
                ?? scheduledReminderDate.addingTimeInterval(-TimeInterval(offsetMin * 60))
        } else {
            baseFireDate = scheduledReminderDate.addingTimeInterval(-TimeInterval(offsetMin * 60))
        }

        let fireDate: Date
        if let snoozedUntilMs = task.snoozedUntilMs,
           Double(snoozedUntilMs) / 1000.0 > now.timeIntervalSince1970 {
            fireDate = Date(timeIntervalSince1970: Double(snoozedUntilMs) / 1000.0)
        } else {
            fireDate = baseFireDate
        }

        guard fireDate > now else { return nil }
        return fireDate
    }

    private static func reminderDetail(for task: TaskModel) -> String {
        var parts: [String] = []
        if let timeMin = task.scheduledTimeMin, timeMin >= 0 {
            let clamped = min(1439, timeMin)
            parts.append(String(format: "%02d:%02d", clamped / 60, clamped % 60))
        }
        if let durationMin = task.durationMin, durationMin > 0 {
            parts.append("\(durationMin)m")
        }
        return parts.joined(separator: " · ")
    }

    nonisolated private static func fetchPendingReminderIds() async -> [String] {
        await withCheckedContinuation { continuation in
            UNUserNotificationCenter.current().getPendingNotificationRequests { requests in
                let ids = requests.map(\.identifier).filter { $0.hasPrefix("task-reminder-") }
                continuation.resume(returning: ids)
            }
        }
    }

    nonisolated private static func fetchIsAuthorized() async -> Bool {
        await withCheckedContinuation { continuation in
            UNUserNotificationCenter.current().getNotificationSettings { settings in
                let status = settings.authorizationStatus
                continuation.resume(returning: status == .authorized || status == .provisional)
            }
        }
    }

    // MARK: - UNUserNotificationCenterDelegate

    // These methods are called on a background queue by the system, so they must be nonisolated
    nonisolated public func userNotificationCenter(_ center: UNUserNotificationCenter,
                                       willPresent notification: UNNotification,
                                       withCompletionHandler completionHandler:
                                       @escaping (UNNotificationPresentationOptions) -> Void) {
        completionHandler([.banner, .sound, .list])
    }

    nonisolated public func userNotificationCenter(_ center: UNUserNotificationCenter,
                                       didReceive response: UNNotificationResponse,
                                       withCompletionHandler completionHandler: @escaping () -> Void) {
        let action = response.actionIdentifier
        let taskId = (response.notification.request.content.userInfo["taskId"] as? String)
            .flatMap { UUID(uuidString: $0) }

        Swift.Task { @MainActor in
            let service = FocusCoreService.shared
            if !service.isOpen {
                service.open()
            }
            if service.tasks.isEmpty {
                await service.refreshTasks()
            }
            switch action {
            case "mark-done", "complete-task":
                if let taskId, let task = service.tasks.first(where: { $0.id == taskId }) {
                    _ = await service.setDone(task: task, done: true)
                }
            case "extend-5m":
                service.startTimer(taskId: taskId, mode: .pomodoro, totalSeconds: 5 * 60)
            case "snooze-10m":
                if let taskId {
                    await service.snoozeTask(taskId: taskId, until: Date().addingTimeInterval(10 * 60))
                }
            case "snooze-1h":
                if let taskId {
                    await service.snoozeTask(taskId: taskId, until: Date().addingTimeInterval(60 * 60))
                }
            default:
                break
            }
        }

        completionHandler()
    }
}