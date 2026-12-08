import Cocoa
import SwiftUI

// MARK: - FocusCoreApp

@main
struct FocusCoreApp: App {
    @NSApplicationDelegateAdaptor(AppDelegate.self) var appDelegate

    init() {
        // Wire the global hotkey (Control+Shift+Space) to open the compact quick-add panel.
        GlobalHotkey.shared.onTrigger = {
            PopoverCoordinator.shared.openQuickAdd()
        }
    }

    var body: some Scene {
        Window("FocusCore", id: "main") {
            MainWindowView()
                .environmentObject(FocusCoreService.shared)
                .environmentObject(AppNavigationState.shared)
        }
        .defaultSize(width: 1180, height: 760)
        .windowStyle(.hiddenTitleBar)
        .windowResizability(.contentMinSize)
        .commands {
            FocusMenuCommands()
        }

        MenuBarExtra {
            MenuBarCoreView()
                .environmentObject(FocusCoreService.shared)
                .environmentObject(AppNavigationState.shared)
        } label: {
            MenuBarLabelView()
                .environmentObject(FocusCoreService.shared)
        }
        // A window-style extra renders the compact core layout (timer card,
        // active/Today tasks, quick add, Open FocusCore) instead of a plain menu.
        .menuBarExtraStyle(.window)
    }
}

// MARK: - Menu commands

private struct FocusMenuCommands: Commands {
    var body: some Commands {
        CommandGroup(replacing: .newItem) {
            NewTaskCommandButton()
        }

        CommandGroup(replacing: .appSettings) {
            SettingsCommandButton()
        }

        CommandGroup(replacing: .sidebar) {
            Button("Toggle Sidebar") {
                NotificationCenter.default.post(name: .focusCoreToggleSidebar, object: nil)
            }
            .keyboardShortcut("s", modifiers: [.command, .control])
        }

        CommandGroup(before: .windowList) {
            OpenMainWindowCommandButton()
            Divider()
        }

        CommandMenu("Navigate") {
            NavigateCommandButtons()
        }
    }
}

private struct NewTaskCommandButton: View {
    @Environment(\.openWindow) private var openWindow

    var body: some View {
        Button("New Task") {
            AppNavigationState.shared.triggerNewTask()
            MainWindowCoordinator.shared.openMainWindow(using: openWindow)
        }
        .keyboardShortcut("n", modifiers: .command)
    }
}

private struct SettingsCommandButton: View {
    @Environment(\.openWindow) private var openWindow

    var body: some View {
        Button("Settings…") {
            AppNavigationState.shared.selectDestination(.settings)
            MainWindowCoordinator.shared.openMainWindow(using: openWindow)
        }
        .keyboardShortcut(",", modifiers: .command)
    }
}

private struct OpenMainWindowCommandButton: View {
    @Environment(\.openWindow) private var openWindow

    var body: some View {
        Button("Open FocusCore") {
            MainWindowCoordinator.shared.openMainWindow(using: openWindow)
        }
        .keyboardShortcut("0", modifiers: .command)
    }
}

private struct NavigateCommandButtons: View {
    @Environment(\.openWindow) private var openWindow

    var body: some View {
        Button("Today") {
            navigate(to: .today)
        }
        .keyboardShortcut("1", modifiers: .command)

        Button("Inbox") {
            navigate(to: .inbox)
        }
        .keyboardShortcut("2", modifiers: .command)

        Button("Calendar") {
            navigate(to: .calendar)
        }
        .keyboardShortcut("3", modifiers: .command)

        Button("Pomodoro") {
            navigate(to: .pomodoro)
        }
        .keyboardShortcut("4", modifiers: .command)

        Divider()

        Button("Completed") {
            navigate(to: .completed)
        }

        Divider()

        Button("Search Tasks") {
            AppNavigationState.shared.triggerSearch()
            MainWindowCoordinator.shared.openMainWindow(using: openWindow)
        }
        .keyboardShortcut("f", modifiers: .command)
    }

    private func navigate(to destination: SidebarDestination) {
        AppNavigationState.shared.selectDestination(destination)
        MainWindowCoordinator.shared.openMainWindow(using: openWindow)
    }
}

// MARK: - App delegate

@MainActor
final class AppDelegate: NSObject, NSApplicationDelegate {
    nonisolated(unsafe) private var localKeyMonitor: Any?

    func applicationDidFinishLaunching(_ notification: Notification) {
        FocusCoreService.shared.open()
        Task {
            await NotificationManager.shared.requestAuthorization()
        }
        GlobalHotkey.shared.register()
        localKeyMonitor = NSEvent.addLocalMonitorForEvents(matching: .keyDown) { event in
            let flags = event.modifierFlags.intersection(.deviceIndependentFlagsMask)
            let isBareSpace = event.keyCode == 49
                && !flags.contains(.command)
                && !flags.contains(.control)
                && !flags.contains(.option)
                && !flags.contains(.shift)
            guard isBareSpace else { return event }

            let shouldToggle = MainActor.assumeIsolated { () -> Bool in
                if NSApp.keyWindow?.firstResponder is NSText { return false }

                let service = FocusCoreService.shared
                switch service.timerState.kind {
                case .running:
                    service.pauseTimer()
                    return true
                case .paused:
                    service.resumeTimer()
                    return true
                default:
                    return false
                }
            }
            return shouldToggle ? nil : event
        }
    }

    func applicationShouldTerminateAfterLastWindowClosed(_ sender: NSApplication) -> Bool {
        false
    }

    func applicationShouldHandleReopen(_ sender: NSApplication, hasVisibleWindows flag: Bool) -> Bool {
        if MainWindowCoordinator.shared.openMainWindow() {
            return false
        }
        return true
    }

    func applicationWillTerminate(_ notification: Notification) {
        if let localKeyMonitor {
            NSEvent.removeMonitor(localKeyMonitor)
            self.localKeyMonitor = nil
        }
        GlobalHotkey.shared.unregister()
        FocusCoreService.shared.close()
    }
}
