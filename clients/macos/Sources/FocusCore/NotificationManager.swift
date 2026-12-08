import Foundation
import UserNotifications

/// Manages UNUserNotificationCenter authorization, actionable categories, and triggers.
///
/// - Pomodoro completion → `pomodoro-complete` category (Start Break / Extend 5m / Mark Done)
@MainActor
public final class NotificationManager: NSObject, UNUserNotificationCenterDelegate {
    public static let shared = NotificationManager()

    private let center = UNUserNotificationCenter.current()

    private override init() {
        super.init()
        center.delegate = self
    }

    /// Request notification authorization and register actionable categories.
    public func requestAuthorization() async -> Bool {
        let granted = (try? await center.requestAuthorization(options: [.alert, .sound, .badge])) ?? false
        registerCategories()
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

        center.setNotificationCategories([pomodoroComplete])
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
            switch action {
            case "mark-done":
                if let taskId, let task = service.tasks.first(where: { $0.id == taskId }) {
                    _ = await service.setDone(task: task, done: true)
                }
            case "extend-5m":
                service.startTimer(taskId: taskId, mode: .pomodoro, totalSeconds: 5 * 60)
            default:
                break
            }
        }

        completionHandler()
    }
}