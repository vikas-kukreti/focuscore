import Cocoa
import SwiftUI

// MARK: - Global hotkey

/// System-wide hotkey (Control+Shift+Space) that opens the menu bar quick-add popover.
@MainActor
public final class GlobalHotkey {
    public static let shared = GlobalHotkey()

    /// Invoked on the main thread when Control+Shift+Space is pressed.
    public var onTrigger: (() -> Void)?

    nonisolated(unsafe) private var monitor: Any?

    private init() {}

    public func register() {
        unregister()
        monitor = NSEvent.addGlobalMonitorForEvents(matching: .keyDown) { [weak self] event in
            guard let self = self else { return }
            let flags = event.modifierFlags.intersection(.deviceIndependentFlagsMask)
            let isControlShiftSpace = flags.contains(.control)
                && flags.contains(.shift)
                && !flags.contains(.option)
                && !flags.contains(.command)
                && event.keyCode == 49 // Space
            if isControlShiftSpace {
                DispatchQueue.main.async { self.onTrigger?() }
            }
        }
    }

    nonisolated public func unregister() {
        if let monitor = monitor {
            NSEvent.removeMonitor(monitor)
            self.monitor = nil
        }
    }

    deinit {
        unregister()
    }
}

// MARK: - Popover coordinator

/// Owns the NSPopover used by the global hotkey to open the quick-add popover programmatically.
///
/// MenuBarExtra handles click-to-open natively, but has no public API to open its popover
/// programmatically, so the hotkey opens this separate NSPopover. Both popovers host the same
/// `MenuBarView` and read from the shared `FocusCoreService`, so state stays consistent.
@MainActor
public final class PopoverCoordinator: NSObject, ObservableObject, NSPopoverDelegate {
    public static let shared = PopoverCoordinator()
    public let popover = NSPopover()
    @Published public private(set) var focusQuickAddToken: Int = 0

    // NSPopover requires an anchor view that belongs to a visible window.
    // A detached NSView makes AppKit throw when the global hotkey fires.
    private var anchorWindow: NSWindow?
    private var anchorView: NSView?

    private override init() {
        super.init()
        popover.behavior = .transient
        popover.animates = true
        popover.delegate = self
        popover.contentViewController = NSHostingController(
            rootView: MenuBarView(focusQuickAddOnAppear: true, isCoordinatorPopover: true)
                .environmentObject(FocusCoreService.shared)
                .environmentObject(self)
        )
    }

    public func openQuickAdd() {
        focusQuickAddToken &+= 1
        if let existingMenuBarPopover = activeMenuBarPopoverWindow() {
            existingMenuBarPopover.makeKeyAndOrderFront(nil)
            NSApp.activate(ignoringOtherApps: true)
            return
        }
        guard !popover.isShown else {
            popover.contentViewController?.view.window?.makeKeyAndOrderFront(nil)
            NSApp.activate(ignoringOtherApps: true)
            return
        }
        anchorAndShow()
    }

    public func close() {
        if popover.isShown {
            popover.performClose(nil)
        }
        anchorWindow?.orderOut(nil)
    }

    private func activeMenuBarPopoverWindow() -> NSWindow? {
        let ownPopoverWindow = popover.contentViewController?.view.window
        return NSApp.windows.first { win in
            guard win.isVisible,
                  win !== anchorWindow,
                  win !== ownPopoverWindow,
                  !OverlayWindowRegistry.owns(win)
            else { return false }
            let className = String(describing: type(of: win))
            if className.contains("StatusBarWindow") && win.frame.height <= 44 {
                return false
            }
            return win.frame.width >= 300 && win.frame.height >= 200
        }
    }

    private func anchorAndShow() {
        // Anchor near the menu bar (top of the main screen). MenuBarExtra does
        // not expose its status-item button, so use a retained, invisible
        // borderless window as the popover's anchor.
        guard let screen = NSScreen.main else { return }
        let barHeight: CGFloat = 26
        let rect = NSRect(x: screen.visibleFrame.midX - 160,
                          y: screen.visibleFrame.maxY - barHeight,
                          width: 320, height: 1)

        if anchorWindow == nil {
            let window = NSWindow(contentRect: rect,
                                  styleMask: .borderless,
                                  backing: .buffered,
                                  defer: false)
            window.isOpaque = false
            window.backgroundColor = .clear
            window.hasShadow = false
            window.ignoresMouseEvents = true
            window.isReleasedWhenClosed = false
            window.level = .statusBar
            window.collectionBehavior = [.canJoinAllSpaces, .fullScreenAuxiliary]
            let view = NSView(frame: NSRect(origin: .zero, size: rect.size))
            window.contentView = view
            anchorWindow = window
            anchorView = view
        }

        anchorWindow?.setFrame(rect, display: false)
        anchorWindow?.orderFront(nil)

        guard let view = anchorView else { return }
        popover.show(relativeTo: view.bounds, of: view, preferredEdge: .minY)
    }

    public func popoverDidClose(_ notification: Notification) {
        anchorWindow?.orderOut(nil)
    }
}
