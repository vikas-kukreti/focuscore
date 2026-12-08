import AppKit
import SwiftUI

/// A floating panel above normal apps for break and session-end moments.
/// It intentionally does not steal focus forever: one click or Escape dismisses.
@MainActor
enum CelebrationWindow {
    private static var window: NSWindow?

    static func show(_ celebration: Celebration) {
        close()

        let view = CelebrationView(celebration: celebration) {
            close()
        }
        let hosting = NSHostingController(rootView: view)
        let panel = NSWindow(
            contentRect: NSRect(x: 0, y: 0, width: 400, height: 332),
            styleMask: [.borderless, .fullSizeContentView],
            backing: .buffered,
            defer: false
        )
        panel.contentViewController = hosting
        panel.backgroundColor = .clear
        panel.isOpaque = false
        panel.hasShadow = true
        panel.level = .floating
        panel.collectionBehavior = [.canJoinAllSpaces, .fullScreenAuxiliary]
        panel.isMovableByWindowBackground = true
        panel.center()
        panel.makeKeyAndOrderFront(nil)
        window = panel
        NSApp.activate(ignoringOtherApps: true)
    }

    static func close() {
        window?.orderOut(nil)
        window = nil
    }
}

private struct CelebrationView: View {
    let celebration: Celebration
    let dismiss: () -> Void

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.colorSchemeContrast) private var contrast
    @State private var appeared = false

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
        .background {
            if contrast == .increased {
                RoundedRectangle(cornerRadius: 16, style: .continuous)
                    .fill(Color(nsColor: .windowBackgroundColor))
            } else {
                RoundedRectangle(cornerRadius: 16, style: .continuous)
                    .fill(.regularMaterial)
            }
        }
        .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(contrast == .increased ? FocusTheme.outlineStrong : FocusTheme.outline, lineWidth: 1)
        )
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(accent.opacity(0.28), lineWidth: 1)
                .padding(1)
        )
        .opacity(appeared ? 1 : 0)
        .offset(y: appeared ? 0 : 4)
        .onAppear {
            if reduceMotion {
                appeared = true
            } else {
                withAnimation(.easeOut(duration: 0.18)) { appeared = true }
            }
        }
        .onExitCommand(perform: dismiss)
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
