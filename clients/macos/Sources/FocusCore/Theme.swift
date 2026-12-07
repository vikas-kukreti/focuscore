import AppKit
import SwiftUI

/// Stone & Slate v2 tokens shared by the popover, settings sheet and
/// celebration panel. Colours are dynamic so the same values follow the
/// system appearance without a second palette file.
enum FocusTheme {
    // Surfaces
    static let bg = token(light: 0xF6F5F2, dark: 0x0C0D10)
    static let surface = token(light: 0xFFFFFF, dark: 0x15171C)
    static let surfaceSubtle = token(light: 0xECEAE4, dark: 0x1F222A)

    // Type
    static let text = token(light: 0x1C1D20, dark: 0xF4F5F7)
    static let textMuted = token(light: 0x6B6D76, dark: 0x989DA8)

    // Accent
    static let primary = token(light: 0x4A5D80, dark: 0x8B9FD9)
    static let primaryContainer = token(light: 0xE3E7F0, dark: 0x8B9FD9, darkAlpha: 0.16)
    static let onPrimary = token(light: 0xFFFFFF, dark: 0x0C0F17)
    static let onPrimaryContainer = token(light: 0x222E44, dark: 0xDCE4FA)

    // Lines
    static let outline = token(light: 0xE2E0DA, dark: 0xFFFFFF, darkAlpha: 0.085)
    static let outlineStrong = token(light: 0xA5A39C, dark: 0xFFFFFF, darkAlpha: 0.24)

    // Phase accents
    static let breakAccent = token(light: 0x3D7A68, dark: 0x5BB59C)
    static let breakSoft = token(light: 0xE3EFEA, dark: 0x5BB59C, darkAlpha: 0.14)
    static let pauseAccent = token(light: 0xB07D2B, dark: 0xE0A952)
    static let pauseSoft = token(light: 0xF4ECDD, dark: 0xE0A952, darkAlpha: 0.14)
    static let successAccent = token(light: 0x3B7A57, dark: 0x5CB88A)
    static let successSoft = token(light: 0xE3EFE7, dark: 0x5CB88A, darkAlpha: 0.14)
    static let errorAccent = token(light: 0xB54A44, dark: 0xE07878)
    static let errorSoft = token(light: 0xF5E4E3, dark: 0xE07878, darkAlpha: 0.14)

    /// Warm paper ring used inside the app mark in both appearances.
    static let markPaper = Color(red: 0xF6 / 255.0, green: 0xF5 / 255.0, blue: 0xF2 / 255.0)

    // Shape
    static let cardRadius: CGFloat = 10
    static let buttonRadius: CGFloat = 6
    static let fieldRadius: CGFloat = 6
    static let segmentRadius: CGFloat = 4
    static let checkboxRadius: CGFloat = 3
}

private func token(
    light: UInt32,
    dark: UInt32,
    lightAlpha: CGFloat = 1,
    darkAlpha: CGFloat = 1
) -> Color {
    Color(nsColor: NSColor(name: nil) { appearance in
        let isDark = appearance.bestMatch(from: [.darkAqua, .aqua]) == .darkAqua
        let hex = isDark ? dark : light
        return NSColor(
            srgbRed: CGFloat((hex >> 16) & 0xFF) / 255,
            green: CGFloat((hex >> 8) & 0xFF) / 255,
            blue: CGFloat(hex & 0xFF) / 255,
            alpha: isDark ? darkAlpha : lightAlpha
        )
    })
}

// MARK: - Controls

/// Slate rounded-square mark: an off-white three-quarter focus ring and a dot.
struct FocusMark: View {
    var size: CGFloat = 24

    var body: some View {
        ZStack {
            RoundedRectangle(cornerRadius: size * 0.28, style: .continuous)
                .fill(FocusTheme.primary)
            Circle()
                .trim(from: 0, to: 0.72)
                .stroke(
                    FocusTheme.markPaper,
                    style: StrokeStyle(lineWidth: max(1.5, size * 0.085), lineCap: .round)
                )
                .rotationEffect(.degrees(-90))
                .frame(width: size * 0.52, height: size * 0.52)
            Circle()
                .fill(FocusTheme.markPaper)
                .frame(width: size * 0.12, height: size * 0.12)
        }
        .frame(width: size, height: size)
        .accessibilityHidden(true)
    }
}

/// 2.6 s opacity pulse used while focusing or on a break.
struct BreathingDot: View {
    var color: Color
    var breathing: Bool

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var dimmed = false

    var body: some View {
        Circle()
            .fill(color)
            .frame(width: 7, height: 7)
            .opacity(breathing && !reduceMotion && dimmed ? 0.40 : 0.95)
            .animation(
                breathing && !reduceMotion
                    ? .easeInOut(duration: 1.3).repeatForever(autoreverses: true)
                    : nil,
                value: dimmed
            )
            .onAppear {
                if breathing && !reduceMotion { dimmed = true }
            }
            .onChange(of: breathing) { active in
                if active && !reduceMotion {
                    dimmed.toggle()
                } else {
                    dimmed = false
                }
            }
            .accessibilityHidden(true)
    }
}

/// Calm radial sweep from 5 → 1 with a tabular numeral in the centre.
struct GetReadyRing: View {
    var seconds: Int

    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    private var clamped: Int { min(5, max(1, seconds)) }
    private var progress: Double { Double(5 - clamped) / 4 }

    var body: some View {
        ZStack {
            Circle()
                .stroke(FocusTheme.surfaceSubtle, lineWidth: 3.5)
            Circle()
                .trim(from: 0, to: max(0.02, progress))
                .stroke(
                    FocusTheme.pauseAccent,
                    style: StrokeStyle(lineWidth: 3.5, lineCap: .round)
                )
                .rotationEffect(.degrees(-90))
                .animation(reduceMotion ? nil : .linear(duration: 0.9), value: progress)
            Text("\(clamped)")
                .font(.system(size: 13, weight: .semibold, design: .monospaced))
                .foregroundStyle(FocusTheme.text)
                .monospacedDigit()
        }
        .frame(width: 46, height: 46)
        .accessibilityLabel("Starting in \(clamped) seconds")
    }
}

private struct CheckmarkShape: Shape {
    func path(in rect: CGRect) -> Path {
        var path = Path()
        path.move(to: CGPoint(x: rect.minX + rect.width * 0.20, y: rect.minY + rect.height * 0.54))
        path.addLine(to: CGPoint(x: rect.minX + rect.width * 0.43, y: rect.minY + rect.height * 0.76))
        path.addLine(to: CGPoint(x: rect.minX + rect.width * 0.80, y: rect.minY + rect.height * 0.26))
        return path
    }
}

/// Rounded-square checkbox, 3 pt radius, with animated checkmark stroke draw.
struct FocusCheckbox: View {
    var isDone: Bool

    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        RoundedRectangle(cornerRadius: FocusTheme.checkboxRadius, style: .continuous)
            .fill(isDone ? FocusTheme.primary : Color.clear)
            .frame(width: 15, height: 15)
            .overlay(
                RoundedRectangle(cornerRadius: FocusTheme.checkboxRadius, style: .continuous)
                    .strokeBorder(
                        isDone ? FocusTheme.primary : FocusTheme.outlineStrong,
                        lineWidth: 1.2
                    )
            )
            .overlay {
                CheckmarkShape()
                    .trim(from: 0, to: isDone ? 1 : 0)
                    .stroke(
                        FocusTheme.onPrimary,
                        style: StrokeStyle(lineWidth: 1.7, lineCap: .round, lineJoin: .round)
                    )
            }
            .animation(reduceMotion ? nil : .easeOut(duration: 0.2), value: isDone)
            .accessibilityLabel(isDone ? "Mark as not done" : "Mark as done")
    }
}

struct FocusPrimaryButtonStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        FocusButtonChrome(configuration: configuration, prominent: true)
    }
}

struct FocusSecondaryButtonStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        FocusButtonChrome(configuration: configuration, prominent: false)
    }
}

private struct FocusButtonChrome: View {
    let configuration: ButtonStyleConfiguration
    let prominent: Bool

    @Environment(\.isEnabled) private var isEnabled
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var hovering = false

    var body: some View {
        configuration.label
            .font(.system(size: 12, weight: .medium))
            .padding(.horizontal, 10)
            .padding(.vertical, 5)
            .background(
                RoundedRectangle(cornerRadius: FocusTheme.buttonRadius, style: .continuous)
                    .fill(background)
                    .brightness(hovering && isEnabled ? (prominent ? -0.04 : -0.02) : 0)
            )
            .overlay(
                RoundedRectangle(cornerRadius: FocusTheme.buttonRadius, style: .continuous)
                    .strokeBorder(
                        prominent ? Color.clear : FocusTheme.outline,
                        lineWidth: 1
                    )
            )
            .foregroundStyle(prominent ? FocusTheme.onPrimary : FocusTheme.text)
            .opacity(isEnabled ? 1 : 0.38)
            .opacity(configuration.isPressed ? 0.82 : 1)
            .onHover { hovering = $0 }
            .animation(reduceMotion ? nil : .easeOut(duration: 0.12), value: hovering)
    }

    private var background: Color {
        if prominent {
            return FocusTheme.primary
        }
        return FocusTheme.surfaceSubtle
    }
}

struct FocusFieldBackground: ViewModifier {
    func body(content: Content) -> some View {
        content
            .textFieldStyle(.plain)
            .font(.system(size: 12.5))
            .padding(.horizontal, 8)
            .padding(.vertical, 7)
            .background(
                RoundedRectangle(cornerRadius: FocusTheme.fieldRadius, style: .continuous)
                    .fill(FocusTheme.surface)
            )
            .overlay(
                RoundedRectangle(cornerRadius: FocusTheme.fieldRadius, style: .continuous)
                    .strokeBorder(FocusTheme.outline, lineWidth: 1)
            )
    }
}

extension View {
    func focusField() -> some View {
        modifier(FocusFieldBackground())
    }
}
