import AppKit
import SwiftUI

// MARK: - Sidebar destinations

enum SidebarDestination: String, CaseIterable, Identifiable {
    case today = "Today"
    case all = "All Tasks"
    case completed = "Completed"
    case focus = "Focus"
    case settings = "Settings"

    var id: String { rawValue }

    var title: String { rawValue }

    var symbol: String {
        switch self {
        case .today: return "sun.max"
        case .all: return "tray"
        case .completed: return "checkmark.circle"
        case .focus: return "timer"
        case .settings: return "gearshape"
        }
    }

    var activeSymbol: String {
        switch self {
        case .today: return "sun.max.fill"
        case .all: return "tray.fill"
        case .completed: return "checkmark.circle.fill"
        case .focus: return "timer"
        case .settings: return "gearshape.fill"
        }
    }

    var isTaskList: Bool {
        switch self {
        case .today, .all, .completed: return true
        case .focus, .settings: return false
        }
    }

    var shortcutHint: String? {
        switch self {
        case .today: return "⌘1"
        case .all: return "⌘2"
        case .completed: return nil
        case .focus: return "⌘3"
        case .settings: return "⌘,"
        }
    }
}

// MARK: - Shared navigation & selection state

@MainActor
final class AppNavigationState: ObservableObject {
    static let shared = AppNavigationState()

    @Published var destination: SidebarDestination = .today
    @Published var searchText: String = ""
    @Published var selectedTaskId: UUID? = nil
    @Published var inspectedTaskId: UUID? = nil
    @Published var sheetTaskId: UUID? = nil
    @Published var focusQuickAddToken: Int = 0
    @Published var focusSearchToken: Int = 0
    @Published var expandSidebarToken: Int = 0
    @Published var isSearchFocused: Bool = false
    @Published var isQuickAddFocused: Bool = false

    private init() {}

    func selectDestination(_ next: SidebarDestination) {
        destination = next
        if !next.isTaskList {
            inspectedTaskId = nil
            sheetTaskId = nil
        }
    }

    func triggerNewTask() {
        if destination != .today && destination != .all {
            destination = .today
        }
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

    static func isInToday(_ task: TaskModel) -> Bool {
        guard let date = task.scheduledDate else { return true }
        return Calendar.current.isDateInToday(date)
    }

    static func openSort(_ lhs: TaskModel, _ rhs: TaskModel) -> Bool {
        (lhs.sortOrder, lhs.title.lowercased()) < (rhs.sortOrder, rhs.title.lowercased())
    }

    static func todayOpenTasks(from service: FocusCoreService) -> [TaskModel] {
        topLevelTasks(from: service)
            .filter { $0.status != "done" && isInToday($0) }
            .sorted(by: openSort)
    }

    static func allOpenTasks(from service: FocusCoreService) -> [TaskModel] {
        topLevelTasks(from: service)
            .filter { $0.status != "done" }
            .sorted(by: openSort)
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

    static func tasks(for destination: SidebarDestination, searchText: String, in service: FocusCoreService) -> [TaskModel] {
        let base: [TaskModel]
        switch destination {
        case .today:
            base = todayOpenTasks(from: service)
        case .all:
            base = allOpenTasks(from: service)
        case .completed:
            base = completedTasks(from: service)
        case .focus, .settings:
            base = []
        }

        let trimmed = searchText.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return base }
        return base.filter {
            $0.title.localizedCaseInsensitiveContains(trimmed) ||
            $0.notes.localizedCaseInsensitiveContains(trimmed)
        }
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
