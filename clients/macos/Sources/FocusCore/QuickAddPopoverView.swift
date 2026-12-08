import AppKit
import SwiftUI

/// Compact global quick-add panel invoked via Control+Shift+Space.
/// Adds tasks to Today without activating or pulling forward the main window.
struct QuickAddPopoverView: View {
    @EnvironmentObject var service: FocusCoreService
    @EnvironmentObject var coordinator: PopoverCoordinator
    @Environment(\.colorSchemeContrast) private var contrast

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 8) {
                FocusMark(size: 20)
                Text("Quick Add")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(FocusTheme.text)
                Text("Today")
                    .font(.system(size: 10, weight: .medium))
                    .foregroundStyle(FocusTheme.onPrimaryContainer)
                    .padding(.horizontal, 6)
                    .padding(.vertical, 2)
                    .background(
                        RoundedRectangle(cornerRadius: 4, style: .continuous)
                            .fill(FocusTheme.primaryContainer)
                    )

                Spacer()

                Button("Open FocusCore") {
                    coordinator.close()
                    MainWindowCoordinator.shared.openMainWindow()
                }
                .buttonStyle(.plain)
                .font(.system(size: 10.5, weight: .medium))
                .foregroundStyle(FocusTheme.primary)
            }

            QuickAddBar(
                placeholder: "Add a task for Today…",
                scheduleTarget: .today,
                focusTrigger: coordinator.focusQuickAddToken,
                focusOnAppear: true,
                clearOnEscape: false,
                onTaskAdded: { createdId in
                    AppNavigationState.shared.selectedTaskId = createdId
                    coordinator.close()
                }
            )

            HStack {
                Text("Enter to add · Click repeat chip to cycle")
                    .font(.system(size: 10))
                    .foregroundStyle(FocusTheme.textMuted)
                Spacer()
                Text("Esc to close")
                    .font(.system(size: 10))
                    .foregroundStyle(FocusTheme.textMuted)
            }
        }
        .padding(14)
        .frame(width: 372)
        .background {
            let shape = RoundedRectangle(cornerRadius: 12, style: .continuous)
            if contrast == .increased {
                shape.fill(Color(nsColor: .windowBackgroundColor))
            } else {
                shape.fill(.regularMaterial)
            }
        }
        .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 12, style: .continuous)
                .strokeBorder(contrast == .increased ? FocusTheme.outlineStrong : FocusTheme.outline, lineWidth: 1)
        )
        .onExitCommand {
            coordinator.close()
        }
    }
}
