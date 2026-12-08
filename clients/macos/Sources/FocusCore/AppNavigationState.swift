import AppKit
import SwiftUI

// MARK: - Sidebar destinations

enum SidebarDestination: String, CaseIterable, Identifiable {
    case today = "Today"
    case inbox = "Inbox"
    case calendar = "Calendar"
    case pomodoro = "Pomodoro"
    case settings = "Settings"
    case completed = "Completed"

    /// The five primary navigation items rendered as the sidebar's main list.
    static let primaryCases: [SidebarDestination] = [.today, .inbox, .calendar, .pomodoro, .settings]

    var id: String { rawValue }

    var title: String { rawValue }

    var symbol: String {
        switch self {
        case .today: return "sun.max"
        case .inbox: return "tray"
        case .calendar: return "calendar"
        case .pomodoro: return "timer"
        case .settings: return "gearshape"
        case .completed: return "checkmark.circle"
        }
    }

    var activeSymbol: String {
        switch self {
        case .today: return "sun.max.fill"
        case .inbox: return "tray.fill"
        case .calendar: return "calendar"
        case .pomodoro: return "timer"
        case .settings: return "gearshape.fill"
        case .completed: return "checkmark.circle.fill"
        }
    }

    /// True for destinations that display tasks and support search and the task detail inspector.
    var isTaskList: Bool {
        switch self {
        case .today, .inbox, .calendar, .completed: return true
        case .pomodoro, .settings: return false
        }
    }

    var shortcutHint: String? {
        switch self {
        case .today: return "⌘1"
        case .inbox: return "⌘2"
        case .calendar: return "⌘3"
        case .pomodoro: return "⌘4"
        case .settings: return "⌘,"
        case .completed: return nil
        }
    }
}

// MARK: - Shared navigation & selection state

@MainActor
final class AppNavigationState: ObservableObject {
    static let shared = AppNavigationState()

    @Published var destination: SidebarDestination = .today
    @Published var selectedCalendarDate: Date = Calendar.current.startOfDay(for: Date())
    @Published var searchText: String = ""
    @Published var selectedTaskId: UUID? = nil
    @Published var inspectedTaskId: UUID? = nil
    @Published var sheetTaskId: UUID? = nil
    @Published var focusQuickAddToken: Int = 0
    @Published var focusSearchToken: Int = 0
    @Published var expandSidebarToken: Int = 0
    @Published var isSearchFocused: Bool = false
    @Published var isQuickAddFocused: Bool = false
    var pendingQuickAddFocus: Bool = false

    private init() {}

    func selectDestination(_ next: SidebarDestination) {
        destination = next
        if !next.isTaskList {
            inspectedTaskId = nil
            sheetTaskId = nil
        }
    }

    func openCalendar(on date: Date) {
        selectedCalendarDate = Calendar.current.startOfDay(for: date)
        selectDestination(.calendar)
    }

    func triggerNewTask() {
        if destination != .today && destination != .inbox && destination != .calendar {
            destination = .today
        }
        pendingQuickAddFocus = true
        focusQuickAddToken &+= 1
    }

    func triggerSearch() {
        expandSidebarToken &+= 1
        focusSearchToken &+= 1
    }

    func openTask(_ taskId: UUID, inlineInspector: Bool) {
        selectedTaskId = taskId
        if inlineInspector {
            inspectedTaskId = taskId
            sheetTaskId = nil
        } else {
            sheetTaskId = taskId
        }
    }

    func clearSelectionIfDeleted(_ taskId: UUID) {
        if selectedTaskId == taskId { selectedTaskId = nil }
        if inspectedTaskId == taskId { inspectedTaskId = nil }
        if sheetTaskId == taskId { sheetTaskId = nil }
    }
}

// MARK: - Window coordination

@MainActor
final class MainWindowCoordinator {
    static let shared = MainWindowCoordinator()

    weak var mainWindow: NSWindow?
    private var openWindowAction: OpenWindowAction?

    private init() {}

    func register(window: NSWindow) {
        guard mainWindow !== window else { return }
        mainWindow = window
        window.isMovableByWindowBackground = true
        window.titlebarAppearsTransparent = true
    }

    func register(openWindow: OpenWindowAction) {
        openWindowAction = openWindow
    }

    @discardableResult
    func bringToFrontIfExisting() -> Bool {
        guard let win = mainWindow, win.isVisible || win.isMiniaturized else {
            return false
        }
        if win.isMiniaturized {
            win.deminiaturize(nil)
        }
        if NSApp.isHidden {
            NSApp.unhide(nil)
        }
        win.makeKeyAndOrderFront(nil)
        NSApp.activate(ignoringOtherApps: true)
        return true
    }

    @discardableResult
    func openMainWindow(using explicitAction: OpenWindowAction? = nil) -> Bool {
        if let explicitAction {
            openWindowAction = explicitAction
        }
        if NSApp.isHidden {
            NSApp.unhide(nil)
        }
        if bringToFrontIfExisting() {
            return true
        }
        if let action = explicitAction ?? openWindowAction {
            action(id: "main")
            NSApp.activate(ignoringOtherApps: true)
            return true
        }
        return false
    }
}

// MARK: - NSWindow bridge

struct WindowAccessor: NSViewRepresentable {
    let onWindow: @MainActor (NSWindow) -> Void

    func makeNSView(context: Context) -> WindowObserverView {
        let view = WindowObserverView()
        view.onWindow = onWindow
        return view
    }

    func updateNSView(_ nsView: WindowObserverView, context: Context) {
        nsView.onWindow = onWindow
        if let window = nsView.window {
            onWindow(window)
        }
    }

    final class WindowObserverView: NSView {
        var onWindow: (@MainActor (NSWindow) -> Void)?

        override func viewDidMoveToWindow() {
            super.viewDidMoveToWindow()
            if let window {
                onWindow?(window)
            }
        }
    }
}

// MARK: - Shared task & sync queries

@MainActor
enum FocusTaskQueries {
    static func topLevelTasks(from service: FocusCoreService) -> [TaskModel] {
        service.tasks.filter { $0.deletedAt == nil && $0.parentId == nil }
    }

    static func isInToday(_ task: TaskModel, now: Date = Date(), calendar: Calendar = .current) -> Bool {
        guard let date = task.scheduledDate else { return false }
        return calendar.startOfDay(for: date) <= calendar.startOfDay(for: now)
    }

    static func isOverdue(_ task: TaskModel, now: Date = Date(), calendar: Calendar = .current) -> Bool {
        guard let date = task.scheduledDate else { return false }
        return calendar.startOfDay(for: date) < calendar.startOfDay(for: now)
    }

    static func isInInbox(_ task: TaskModel) -> Bool {
        task.scheduledDate == nil
    }

    static func openSort(_ lhs: TaskModel, _ rhs: TaskModel) -> Bool {
        (lhs.sortOrder, lhs.title.lowercased()) < (rhs.sortOrder, rhs.title.lowercased())
    }

    static func calendarSort(_ lhs: TaskModel, _ rhs: TaskModel) -> Bool {
        let lhsDone = lhs.status == "done" ? 1 : 0
        let rhsDone = rhs.status == "done" ? 1 : 0
        if lhsDone != rhsDone {
            return lhsDone < rhsDone
        }
        return openSort(lhs, rhs)
    }

    static func todayOpenTasks(from service: FocusCoreService) -> [TaskModel] {
        let now = Date()
        let cal = Calendar.current
        return topLevelTasks(from: service)
            .filter { $0.status != "done" && isInToday($0, now: now, calendar: cal) }
            .sorted(by: openSort)
    }

    static func inboxOpenTasks(from service: FocusCoreService) -> [TaskModel] {
        topLevelTasks(from: service)
            .filter { $0.status != "done" && isInInbox($0) }
            .sorted(by: openSort)
    }

    static func tasks(on day: Date, in service: FocusCoreService, calendar: Calendar = .current) -> [TaskModel] {
        topLevelTasks(from: service)
            .filter {
                guard let scheduled = $0.scheduledDate else { return false }
                return calendar.isDate(scheduled, inSameDayAs: day)
            }
            .sorted(by: calendarSort)
    }

    /// Internal query retained for search fallback; not exposed as a primary sidebar item.
    static func allOpenTasks(from service: FocusCoreService) -> [TaskModel] {
        topLevelTasks(from: service)
            .filter { $0.status != "done" }
            .sorted(by: openSort)
    }

    static func matchingAllOpenTasks(searchText: String, in service: FocusCoreService) -> [TaskModel] {
        filter(allOpenTasks(from: service), searchText: searchText)
    }

    static func completedTasks(from service: FocusCoreService) -> [TaskModel] {
        topLevelTasks(from: service)
            .filter { $0.status == "done" }
            .sorted { lhs, rhs in
                if lhs.updatedAt != rhs.updatedAt {
                    return lhs.updatedAt > rhs.updatedAt
                }
                return lhs.title.lowercased() < rhs.title.lowercased()
            }
    }

    static func filter(_ tasks: [TaskModel], searchText: String) -> [TaskModel] {
        let trimmed = searchText.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return tasks }
        return tasks.filter {
            $0.title.localizedCaseInsensitiveContains(trimmed) ||
            $0.notes.localizedCaseInsensitiveContains(trimmed)
        }
    }

    static func tasks(
        for destination: SidebarDestination,
        searchText: String,
        selectedCalendarDate: Date = Date(),
        in service: FocusCoreService
    ) -> [TaskModel] {
        let base: [TaskModel]
        switch destination {
        case .today:
            base = todayOpenTasks(from: service)
        case .inbox:
            base = inboxOpenTasks(from: service)
        case .calendar:
            base = tasks(on: selectedCalendarDate, in: service)
        case .completed:
            base = completedTasks(from: service)
        case .pomodoro, .settings:
            base = []
        }

        return filter(base, searchText: searchText)
    }

    static func subtaskCounts(from service: FocusCoreService) -> [UUID: (done: Int, total: Int)] {
        var counts: [UUID: (Int, Int)] = [:]
        for task in service.tasks where task.deletedAt == nil {
            guard let parentId = task.parentId else { continue }
            let cur = counts[parentId] ?? (0, 0)
            counts[parentId] = (cur.0 + (task.status == "done" ? 1 : 0), cur.1 + 1)
        }
        return counts
    }

    static func activeTask(in service: FocusCoreService) -> TaskModel? {
        guard let id = service.timerState.taskId else { return nil }
        return service.tasks.first { $0.id == id && $0.deletedAt == nil }
    }

    static func formattedClock(seconds: Int) -> String {
        let total = max(0, seconds)
        return String(format: "%02d:%02d", total / 60, total % 60)
    }

    static func formattedDurationSummary(seconds: Int) -> String {
        let mins = max(0, seconds) / 60
        if mins >= 60 {
            let hours = mins / 60
            let rem = mins % 60
            return rem > 0 ? "\(hours)h \(rem)m" : "\(hours)h"
        }
        return "\(mins)m"
    }
}

@MainActor
enum FocusSyncPresentation {
    static func color(for service: FocusCoreService) -> Color {
        switch service.syncStatus {
        case .connected: return FocusTheme.successAccent
        case .syncing: return FocusTheme.pauseAccent
        case .error: return FocusTheme.errorAccent
        case .disconnected: return FocusTheme.pauseAccent
        case .localOnly: return FocusTheme.textMuted
        }
    }

    static func shortLabel(for service: FocusCoreService) -> String {
        switch service.syncStatus {
        case .connected: return "Synced"
        case .syncing: return "Syncing…"
        case .error: return "Sync error"
        case .disconnected: return "Not synced"
        case .localOnly: return "Local only"
        }
    }

    static func detailedLabel(for service: FocusCoreService) -> String {
        if let error = service.errorMessage { return error }
        switch service.syncStatus {
        case .connected:
            if let last = service.lastSyncAt {
                let relative = RelativeDateTimeFormatter()
                relative.unitsStyle = .short
                return "Synced " + relative.localizedString(for: last, relativeTo: Date())
            }
            return "Synced just now."
        case .syncing:
            return "Syncing…"
        case .error:
            return "Sync error · tasks stay local."
        case .disconnected:
            return "Sync configured · not synced yet."
        case .localOnly:
            return "Stored locally on this Mac."
        }
    }

    static func helpText(for service: FocusCoreService) -> String {
        if let last = service.lastSyncAt {
            let relative = RelativeDateTimeFormatter()
            relative.unitsStyle = .short
            return "Last synced \(relative.localizedString(for: last, relativeTo: Date()))"
        }
        return service.isSyncConfigured
            ? "Configured but not synced yet. Click to sync."
            : "No server configured. Tasks stay on this Mac. Click to set up sync."
    }
}
