import Cocoa
import SwiftUI

// MARK: - FocusCoreApp

@main
struct FocusCoreApp: App {
    @NSApplicationDelegateAdaptor(AppDelegate.self) var appDelegate

    init() {
        // Wire the global hotkey (Control+Shift+Space) to open the quick-add popover.
        GlobalHotkey.shared.onTrigger = {
            PopoverCoordinator.shared.openQuickAdd()
        }
    }

    var body: some Scene {
        MenuBarExtra {
            MenuBarView()
                .environmentObject(FocusCoreService.shared)
                .environmentObject(PopoverCoordinator.shared)
        } label: {
            MenuBarLabelView()
                .environmentObject(FocusCoreService.shared)
        }
        // A window-style extra renders the custom SwiftUI layout (timer card,
        // task list, quick add) instead of collapsing it into a native menu.
        .menuBarExtraStyle(.window)
    }
}

// MARK: - App delegate

/// Menu-bar-only application: LSUIElement is set in Info.plist, so there is no dock
/// icon and no main window. All UI is driven from the menu bar item and the global hotkey.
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

    func applicationWillTerminate(_ notification: Notification) {
        if let localKeyMonitor {
            NSEvent.removeMonitor(localKeyMonitor)
            self.localKeyMonitor = nil
        }
        GlobalHotkey.shared.unregister()
        FocusCoreService.shared.close()
    }
}