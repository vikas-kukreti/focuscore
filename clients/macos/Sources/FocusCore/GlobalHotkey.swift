import Cocoa
import SwiftUI

// MARK: - Global hotkey

/// System-wide hotkey (Control+Shift+Space) that opens the compact quick-add panel.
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

// MARK: - Quick-add panel coordinator

/// Owns the non-activating floating panel used by the global hotkey to capture
/// a task quickly without opening or stealing focus to the main FocusCore window.
@MainActor
public final class PopoverCoordinator: NSObject, ObservableObject {
    public static let shared = PopoverCoordinator()

    @Published public private(set) var focusQuickAddToken: Int = 0

    private var panel: QuickAddPanel?

    private override init() {
        super.init()
    }

    public func openQuickAdd() {
        let panel = ensurePanel()
        positionPanel(panel)
        panel.orderFrontRegardless()
        panel.makeKey()
        Swift.Task { @MainActor [weak self] in
            self?.focusQuickAddToken &+= 1
        }
    }

    public func close() {
        panel?.orderOut(nil)
    }

    func owns(_ candidate: NSWindow) -> Bool {
        panel === candidate
    }

    private func ensurePanel() -> QuickAddPanel {
        if let panel { return panel }

        let rootView = QuickAddPopoverView()
            .environmentObject(FocusCoreService.shared)
            .environmentObject(self)

        let hosting = NSHostingController(rootView: rootView)
        hosting.sizingOptions = []

        let rect = NSRect(x: 0, y: 0, width: 372, height: 122)
        let newPanel = QuickAddPanel(
            contentRect: rect,
            styleMask: [.nonactivatingPanel, .borderless],
            backing: .buffered,
            defer: false
        )
        newPanel.contentViewController = hosting
        newPanel.isFloatingPanel = true
        newPanel.level = .statusBar
        newPanel.collectionBehavior = [.canJoinAllSpaces, .fullScreenAuxiliary]
        newPanel.backgroundColor = .clear
        newPanel.isOpaque = false
        newPanel.hasShadow = true
        newPanel.isReleasedWhenClosed = false
        newPanel.hidesOnDeactivate = false
        newPanel.onClose = { [weak self] in
            self?.close()
        }
        panel = newPanel
        return newPanel
    }

    private func positionPanel(_ panel: QuickAddPanel) {
        let mouse = NSEvent.mouseLocation
        let screen = NSScreen.screens.first(where: { $0.frame.contains(mouse) })
            ?? NSScreen.main
            ?? NSScreen.screens.first
        guard let screen else { return }

        let width: CGFloat = 372
        let height: CGFloat = 122
        let x = screen.visibleFrame.midX - (width / 2)
        let y = screen.visibleFrame.maxY - height - 10
        panel.setFrame(NSRect(x: x, y: y, width: width, height: height), display: true)
    }
}

@MainActor
private final class QuickAddPanel: NSPanel {
    var onClose: (@MainActor () -> Void)?

    override var canBecomeKey: Bool { true }
    override var canBecomeMain: Bool { false }

    override func resignKey() {
        super.resignKey()
        onClose?()
    }

    override func cancelOperation(_ sender: Any?) {
        onClose?()
    }

    override func keyDown(with event: NSEvent) {
        if event.keyCode == 53 {
            onClose?()
            return
        }
        super.keyDown(with: event)
    }
}
