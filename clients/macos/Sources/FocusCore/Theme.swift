import AppKit
import SwiftUI

/// Native AppKit semantic colors and materials for the main desktop window,
/// sidebar, menu-bar popover, quick-add panel, and celebration overlay, keeping a
/// restrained status palette across light, dark, and Increase Contrast appearances.
enum FocusTheme {
    // Surfaces & lines. These mirror the Material 3 roles used by the mobile
    // client so every platform reads as the same product.
    static let windowBackdrop = token(light: 0xF6F5F2, dark: 0x000000)
    static let contentCanvas = token(light: 0xF6F5F2, dark: 0x0A0A0B)
    static let cardSurface = token(light: 0xFFFFFF, dark: 0x1A1A1C)
    static let cardSurfaceHigh = token(light: 0xFFFFFF, dark: 0x212124)
    static let sidebarTint = token(light: 0xFAF9F7, dark: 0x0E0E10, lightAlpha: 0.92, darkAlpha: 0.96)
    static let surface = Color(nsColor: .controlBackgroundColor)
    static let textBackground = Color(nsColor: .textBackgroundColor)
    static let surfaceSubtle = token(light: 0xECEAE4, dark: 0x26262A)

    // Type
    static let text = token(light: 0x1C1D20, dark: 0xF5F5F7)
    static let textMuted = token(light: 0x6B6D76, dark: 0x8E8E95)

    // Accent: one periwinkle across all platforms instead of a host-dependent hue.
    static let primary = token(light: 0x4A63B8, dark: 0x5674F4)
    static let primaryContainer = token(light: 0xE3E8F8, dark: 0x1E2642)
    static let onPrimary = token(light: 0xFFFFFF, dark: 0xFFFFFF)
    static let onPrimaryContainer = token(light: 0x1F2B52, dark: 0xDDE5FF)

    // Lines
    static let outline = token(light: 0xE2E0DA, dark: 0x26262A)
    static let outlineStrong = token(light: 0xA5A39C, dark: 0x48484F)

    // Phase & status accents
    static let breakAccent = token(light: 0x3D7A68, dark: 0x5BB59C)
    static let breakSoft = token(light: 0xE3EFEA, dark: 0x5BB59C, darkAlpha: 0.16)
    static let pauseAccent = token(light: 0xB07D2B, dark: 0xE0A952)
    static let pauseSoft = token(light: 0xF4ECDD, dark: 0xE0A952, darkAlpha: 0.16)
    static let successAccent = token(light: 0x3B7A57, dark: 0x5CB88A)
    static let successSoft = token(light: 0xE3EFE7, dark: 0x5CB88A, darkAlpha: 0.16)
    static let errorAccent = token(light: 0xB54A44, dark: 0xE07878)
    static let errorSoft = token(light: 0xF5E4E3, dark: 0xE07878, darkAlpha: 0.16)

    /// High-contrast foreground for filled status/celebration buttons.
    static let onAccent = token(light: 0xFFFFFF, dark: 0x0C0F17)

    /// Brand mark. Mirrors assets/icon.svg and the Android launcher icon.
    static let markTile = token(light: 0x5B5BD6, dark: 0x5B5BD6)
    static let markTileEnd = token(light: 0x403DB4, dark: 0x403DB4)
    static let markPaper = Color(red: 0xF6 / 255.0, green: 0xF5 / 255.0, blue: 0xF2 / 255.0)

    // Shape
    static let canvasRadius: CGFloat = 18
    static let canvasInset: CGFloat = 8
    static let cardRadius: CGFloat = 14
    static let buttonRadius: CGFloat = 9
    static let fieldRadius: CGFloat = 10
    static let segmentRadius: CGFloat = 8
    static let checkboxRadius: CGFloat = 5
}

private func token(
    light: UInt32,
    dark: UInt32,
    lightAlpha: CGFloat = 1,
    darkAlpha: CGFloat = 1
) -> Color {
    Color(nsColor: NSColor(name: nil) { appearance in
        let isDark = appearance.bestMatch(
            from: [.darkAqua, .accessibilityHighContrastDarkAqua, .aqua, .accessibilityHighContrastAqua]
        )
        let darkAppearance = isDark == .darkAqua || isDark == .accessibilityHighContrastDarkAqua
        let hex = darkAppearance ? dark : light
        return NSColor(
            srgbRed: CGFloat((hex >> 16) & 0xFF) / 255,
            green: CGFloat((hex >> 8) & 0xFF) / 255,
            blue: CGFloat(hex & 0xFF) / 255,
            alpha: darkAppearance ? darkAlpha : lightAlpha
        )
    })
}

// MARK: - Controls

/// Rounded-square brand mark shared with the app icon: a periwinkle tile with
/// a three-quarter paper ring and a centered focus dot.
struct FocusMark: View {
    var size: CGFloat = 24

    var body: some View {
        ZStack {
            RoundedRectangle(cornerRadius: size * 0.28, style: .continuous)
                .fill(
                    LinearGradient(
                        colors: [FocusTheme.markTile, FocusTheme.markTileEnd],
                        startPoint: .topLeading,
                        endPoint: .bottomTrailing
                    )
                )
            Circle()
                .trim(from: 0, to: 0.755)
                .stroke(
                    FocusTheme.markPaper,
                    style: StrokeStyle(lineWidth: max(1.5, size * 0.085), lineCap: .round)
                )
                .rotationEffect(.degrees(-90))
                .frame(width: size * 0.52, height: size * 0.52)
            Circle()
                .fill(FocusTheme.markPaper)
                .frame(width: size * 0.13, height: size * 0.13)
        }
        .frame(width: size, height: size)
        .shadow(color: Color.black.opacity(size > 30 ? 0.16 : 0.06), radius: size * 0.08, y: size * 0.03)
        .accessibilityHidden(true)
    }
}

/// Shared sizing for line icons so navigation, toolbar, and row glyphs all
/// carry the same optical weight.
struct FocusIcon: View {
    let name: String
    var size: CGFloat = 13
    var weight: Font.Weight = .medium

    var body: some View {
        Image(systemName: name)
            .font(.system(size: size, weight: weight))
            .symbolRenderingMode(.monochrome)
            .frame(width: size + 4, height: size + 4)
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
            .frame(width: 17, height: 17)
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

/// Solid card fill matching the mobile client's raised surfaces.
struct FocusCardModifier: ViewModifier {
    var cornerRadius: CGFloat = FocusTheme.cardRadius
    var elevated: Bool = false

    @Environment(\.colorSchemeContrast) private var contrast

    private var shape: RoundedRectangle {
        RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
    }

    func body(content: Content) -> some View {
        content
            .background {
                shape.fill(
                    contrast == .increased
                        ? FocusTheme.surface
                        : (elevated ? FocusTheme.cardSurfaceHigh : FocusTheme.cardSurface)
                )
            }
            .clipShape(shape)
            .overlay(
                shape.strokeBorder(
                    contrast == .increased ? FocusTheme.outlineStrong : FocusTheme.outline,
                    lineWidth: 1
                )
            )
    }
}

extension View {
    func focusCard(
        cornerRadius: CGFloat = FocusTheme.cardRadius,
        elevated: Bool = false
    ) -> some View {
        modifier(FocusCardModifier(cornerRadius: cornerRadius, elevated: elevated))
    }
}
