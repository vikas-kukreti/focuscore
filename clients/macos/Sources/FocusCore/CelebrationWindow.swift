import AppKit
import SwiftUI

/// Tracks active fullscreen overlay windows so `PopoverCoordinator` never treats
/// them as an open menu-bar popover.
@MainActor
enum OverlayWindowRegistry {
    static func owns(_ candidate: NSWindow) -> Bool {
        CelebrationWindow.owns(candidate) || GetReadyWindow.owns(candidate)
    }
}

/// Fullscreen modal overlay above normal apps and across spaces for break and
/// session-end moments. Escape, the primary button, or clicking the dimmed scrim dismisses.
@MainActor
enum CelebrationWindow {
    private static var window: OverlayPanel?
    private static var currentId: UUID?
    private static var dismissHandler: (@MainActor () -> Void)?

    static func owns(_ candidate: NSWindow) -> Bool {
        window === candidate
    }

    static func show(_ celebration: Celebration, onDismiss: @escaping @MainActor () -> Void) {
        if currentId == celebration.id && window != nil {
            return
        }
        GetReadyWindow.close()
        close(invokeDismiss: false)
        PopoverCoordinator.shared.close()

        guard let screen = targetScreen() else { return }
        currentId = celebration.id
        dismissHandler = onDismiss

        let view = FullscreenOverlayContainer(onDismiss: { close() }) {
            CelebrationView(celebration: celebration) {
                close()
            }
        }
        let panel = makeFullscreenPanel(screen: screen, rootView: view) {
            close()
        }
        window = panel
        panel.makeKeyAndOrderFront(nil)
        NSApp.activate(ignoringOtherApps: true)
    }

    static func close(invokeDismiss: Bool = true) {
        let handler = dismissHandler
        dismissHandler = nil
        currentId = nil
        if let panel = window {
            window = nil
            panel.onEscape = nil
            panel.orderOut(nil)
            panel.contentViewController = nil
            panel.close()
        }
        if invokeDismiss {
            handler?()
        }
    }
}

/// Fullscreen modal overlay for the 5-second get-ready countdown before work begins.
/// The dimmed scrim and Escape dismiss the overlay without touching the timer;
/// only the explicit Cancel button resets back to idle.
@MainActor
enum GetReadyWindow {
    private static var window: OverlayPanel?
    private static var cancelHandler: (@MainActor () -> Void)?
    private static let state = GetReadyOverlayState()
    /// Dismissing the scrim hides this start sequence's overlay without
    /// cancelling the timer or re-opening on the next one-second refresh.
    private static var suppressedForStartSequence = false

    static func owns(_ candidate: NSWindow) -> Bool {
        window === candidate
    }

    static func show(seconds: Int, onCancel: @escaping @MainActor () -> Void) {
        guard !suppressedForStartSequence else { return }
        CelebrationWindow.close(invokeDismiss: true)
        PopoverCoordinator.shared.close()
        state.seconds = max(1, seconds)
        cancelHandler = onCancel

        if window != nil {
            return
        }
        guard let screen = targetScreen() else { return }

        let view = FullscreenOverlayContainer(onDismiss: { dismissWithoutCancelling() }) {
            GetReadyCardView(state: state) {
                cancel()
            }
        }
        let panel = makeFullscreenPanel(screen: screen, rootView: view) {
            dismissWithoutCancelling()
        }
        window = panel
        panel.makeKeyAndOrderFront(nil)
        NSApp.activate(ignoringOtherApps: true)
    }

    static func cancel() {
        let handler = cancelHandler
        close()
        handler?()
    }

    /// Hide the overlay but leave the get-ready countdown running.
    static func dismissWithoutCancelling() {
        suppressedForStartSequence = true
        close(resetSuppression: false)
    }

    static func close(resetSuppression: Bool = true) {
        if resetSuppression {
            suppressedForStartSequence = false
        }
        cancelHandler = nil
        if let panel = window {
            window = nil
            panel.onEscape = nil
            panel.orderOut(nil)
            panel.contentViewController = nil
            panel.close()
        }
    }
}

@MainActor
private final class GetReadyOverlayState: ObservableObject {
    @Published var seconds: Int = 5
}

@MainActor
private final class OverlayPanel: NSPanel {
    var onEscape: (@MainActor () -> Void)?

    override var canBecomeKey: Bool { true }
    override var canBecomeMain: Bool { false }

    override func cancelOperation(_ sender: Any?) {
        onEscape?()
    }

    override func keyDown(with event: NSEvent) {
        if event.keyCode == 53 {
            onEscape?()
            return
        }
        super.keyDown(with: event)
    }
}

@MainActor
private func targetScreen() -> NSScreen? {
    let mouse = NSEvent.mouseLocation
    return NSScreen.screens.first(where: { $0.frame.contains(mouse) })
        ?? NSScreen.main
        ?? NSScreen.screens.first
}

@MainActor
private func makeFullscreenPanel<V: View>(
    screen: NSScreen,
    rootView: V,
    onEscape: @escaping @MainActor () -> Void
) -> OverlayPanel {
    let hosting = NSHostingController(rootView: rootView)
    hosting.sizingOptions = []

    let panel = OverlayPanel(
        contentRect: screen.frame,
        styleMask: [.borderless, .fullSizeContentView],
        backing: .buffered,
        defer: false
    )
    panel.contentViewController = hosting
    panel.backgroundColor = .clear
    panel.isOpaque = false
    panel.hasShadow = false
    panel.isMovableByWindowBackground = false
    panel.isReleasedWhenClosed = false
    panel.hidesOnDeactivate = false
    panel.level = .floating
    panel.collectionBehavior = [.canJoinAllSpaces, .fullScreenAuxiliary]
    panel.onEscape = onEscape
    panel.setFrame(screen.frame, display: true)
    return panel
}

private struct FullscreenOverlayContainer<Content: View>: View {
    let onDismiss: () -> Void
    let content: () -> Content

    init(onDismiss: @escaping () -> Void, @ViewBuilder content: @escaping () -> Content) {
        self.onDismiss = onDismiss
        self.content = content
    }

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.colorSchemeContrast) private var contrast
    @State private var appeared = false

    var body: some View {
        ZStack {
            Color.black
                .opacity(appeared ? (contrast == .increased ? 0.62 : 0.44) : 0)
                .ignoresSafeArea()
                .contentShape(Rectangle())
                .onTapGesture(perform: onDismiss)

            content()
                .shadow(color: Color.black.opacity(0.24), radius: 22, y: 8)
                .opacity(appeared ? 1 : 0)
                .offset(y: appeared ? 0 : 6)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .onAppear {
            if reduceMotion {
                appeared = true
            } else {
                withAnimation(.easeOut(duration: 0.18)) { appeared = true }
            }
        }
        .onExitCommand(perform: onDismiss)
    }
}

private struct CelebrationView: View {
    let celebration: Celebration
    let dismiss: () -> Void

    @Environment(\.colorSchemeContrast) private var contrast

    private var accent: Color {
        switch celebration.kind {
        case .breakStarted: return FocusTheme.breakAccent
        case .breakEnded:   return FocusTheme.successAccent
        case .sessionEnded: return FocusTheme.pauseAccent
        }
    }

    private var softAccent: Color {
        switch celebration.kind {
        case .breakStarted: return FocusTheme.breakSoft
        case .breakEnded:   return FocusTheme.successSoft
        case .sessionEnded: return FocusTheme.pauseSoft
        }
    }

    private var icon: String {
        switch celebration.kind {
        case .breakStarted: return "leaf.fill"
        case .breakEnded:   return "sunrise.fill"
        case .sessionEnded: return "checkmark.seal.fill"
        }
    }

    private var eyebrow: String {
        switch celebration.kind {
        case .breakStarted: return "Break time"
        case .breakEnded:   return "Break complete"
        case .sessionEnded: return "Session complete"
        }
    }

    var body: some View {
        VStack(spacing: 0) {
            ZStack {
                Circle()
                    .fill(softAccent)
                    .frame(width: 52, height: 52)
                Image(systemName: icon)
                    .font(.system(size: 22, weight: .semibold))
                    .foregroundStyle(accent)
            }
            .padding(.bottom, 12)

            Text(eyebrow.uppercased())
                .font(.system(size: 10, weight: .semibold))
                .tracking(0.9)
                .foregroundStyle(accent)
                .padding(.bottom, 4)

            Text(celebration.title)
                .font(.system(size: 24, weight: .semibold))
                .foregroundStyle(FocusTheme.text)
                .padding(.bottom, 3)

            Text(celebration.subtitle)
                .font(.system(size: 12.5))
                .foregroundStyle(FocusTheme.textMuted)
                .multilineTextAlignment(.center)
                .padding(.bottom, 18)

            Rectangle()
                .fill(FocusTheme.outline)
                .frame(height: 1)
                .padding(.horizontal, 36)

            Text(celebration.quote)
                .font(.system(size: 16, weight: .medium))
                .foregroundStyle(FocusTheme.text)
                .multilineTextAlignment(.center)
                .lineSpacing(5)
                .fixedSize(horizontal: false, vertical: true)
                .padding(.horizontal, 34)
                .padding(.vertical, 20)
                .frame(maxWidth: .infinity, maxHeight: .infinity)

            Button(action: dismiss) {
                Text(celebration.kind == .breakStarted ? "Start break" : "Got it")
                    .frame(minWidth: 150)
            }
            .buttonStyle(CelebrationButtonStyle(accent: accent))
            .keyboardShortcut(.defaultAction)
        }
        .padding(.top, 24)
        .padding(.bottom, 22)
        .frame(width: 400, height: 332)
        .modifier(OverlayCardModifier(accent: accent))
    }
}

private struct GetReadyCardView: View {
    @ObservedObject var state: GetReadyOverlayState
    let cancel: () -> Void

    var body: some View {
        HStack(alignment: .top, spacing: 16) {
            GetReadyRing(seconds: state.seconds)
                .padding(.top, 4)

            VStack(alignment: .leading, spacing: 6) {
                Text("GET READY")
                    .font(.system(size: 10, weight: .semibold))
                    .tracking(0.9)
                    .foregroundStyle(FocusTheme.pauseAccent)

                Text("Start working in a moment.")
                    .font(.system(size: 17, weight: .semibold))
                    .foregroundStyle(FocusTheme.text)

                Text("The timer begins when the ring reaches zero.")
                    .font(.system(size: 12))
                    .foregroundStyle(FocusTheme.textMuted)
                    .fixedSize(horizontal: false, vertical: true)

                HStack(spacing: 10) {
                    Button("Cancel", action: cancel)
                        .buttonStyle(.bordered)
                        .keyboardShortcut(.cancelAction)

                    Text("Esc cancels")
                        .font(.system(size: 10.5))
                        .foregroundStyle(FocusTheme.textMuted)
                }
                .padding(.top, 8)
            }
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 26)
        .padding(.vertical, 24)
        .frame(width: 390)
        .modifier(OverlayCardModifier(accent: FocusTheme.pauseAccent))
    }
}

private struct OverlayCardModifier: ViewModifier {
    let accent: Color

    @Environment(\.colorSchemeContrast) private var contrast

    private var shape: RoundedRectangle {
        RoundedRectangle(cornerRadius: 16, style: .continuous)
    }

    func body(content: Content) -> some View {
        content
            .background {
                // Keep an opaque window-colored backing behind the material so the
                // dark fullscreen scrim does not bleed through in light mode, and
                // absorb card-body clicks so they do not dismiss via the scrim.
                Group {
                    if contrast == .increased {
                        shape.fill(Color(nsColor: .windowBackgroundColor))
                    } else {
                        ZStack {
                            shape.fill(Color(nsColor: .windowBackgroundColor).opacity(0.86))
                            shape.fill(.regularMaterial)
                        }
                    }
                }
                .contentShape(shape)
                .onTapGesture {}
            }
            .clipShape(shape)
            .overlay(
                shape.strokeBorder(
                    contrast == .increased ? FocusTheme.outlineStrong : FocusTheme.outline,
                    lineWidth: 1
                )
            )
            .overlay(
                shape.strokeBorder(accent.opacity(0.28), lineWidth: 1)
                    .padding(1)
            )
    }
}

private struct CelebrationButtonStyle: ButtonStyle {
    let accent: Color

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.system(size: 12.5, weight: .medium))
            .padding(.horizontal, 18)
            .padding(.vertical, 7)
            .background(
                RoundedRectangle(cornerRadius: 6, style: .continuous)
                    .fill(accent)
            )
            .foregroundStyle(FocusTheme.onAccent)
            .opacity(configuration.isPressed ? 0.82 : 1)
    }
}
