import AppKit
import SwiftUI

/// A large floating window above normal apps for break and session-end moments.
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
            contentRect: NSRect(x: 0, y: 0, width: 560, height: 380),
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

    private var accent: Color {
        switch celebration.kind {
        case .breakStarted: return .teal
        case .breakEnded:   return .green
        case .sessionEnded: return .orange
        }
    }

    private var icon: String {
        switch celebration.kind {
        case .breakStarted: return "leaf.fill"
        case .breakEnded:   return "sunrise.fill"
        case .sessionEnded: return "checkmark.seal.fill"
        }
    }

    var body: some View {
        VStack(spacing: 18) {
            Image(systemName: icon)
                .font(.system(size: 46, weight: .semibold))
                .foregroundStyle(accent)

            VStack(spacing: 6) {
                Text(celebration.title)
                    .font(.system(size: 26, weight: .bold, design: .rounded))
                Text(celebration.subtitle)
                    .font(.callout)
                    .foregroundStyle(.secondary)
            }

            Text(celebration.quote)
                .font(.system(size: 18, weight: .medium, design: .rounded))
                .multilineTextAlignment(.center)
                .lineSpacing(4)
                .padding(.horizontal, 24)
                .frame(maxWidth: .infinity)

            Button(action: dismiss) {
                Text(celebration.kind == .breakStarted ? "Start break" : "Got it")
                    .frame(minWidth: 140)
            }
            .buttonStyle(.borderedProminent)
            .tint(accent)
            .controlSize(.large)
            .keyboardShortcut(.defaultAction)
        }
        .padding(34)
        .frame(width: 560, height: 380)
        .background(
            RoundedRectangle(cornerRadius: 28, style: .continuous)
                .fill(.regularMaterial)
        )
        .overlay(
            RoundedRectangle(cornerRadius: 28, style: .continuous)
                .strokeBorder(accent.opacity(0.35), lineWidth: 1)
        )
        .padding(1)
        .onExitCommand(perform: dismiss)
    }
}
