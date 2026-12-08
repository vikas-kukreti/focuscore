import AppKit
import SwiftUI

/// Primary FocusCore desktop window featuring a Zen-inspired collapsible sidebar
/// and a rounded, hairline-framed content canvas over the warm/near-black backdrop.
struct MainWindowView: View {
    @EnvironmentObject var service: FocusCoreService
    @EnvironmentObject var nav: AppNavigationState
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.colorSchemeContrast) private var contrast
    @Environment(\.openWindow) private var openWindow

    @State private var pendingDelete: TaskModel?
    @State private var toastMessage: String?
    @State private var toastSeq = 0

    var body: some View {
        ZStack(alignment: .bottom) {
            HStack(spacing: 0) {
                WindowSidebar()

                contentCanvas
                    .padding(.top, FocusTheme.canvasInset)
                    .padding(.trailing, FocusTheme.canvasInset)
                    .padding(.bottom, FocusTheme.canvasInset)
                    .padding(.leading, 8)
            }
            .ignoresSafeArea(.container, edges: .top)
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(FocusTheme.windowBackdrop.ignoresSafeArea())

            if let toastMessage {
                Text(toastMessage)
                    .font(.system(size: 12, weight: .medium))
                    .foregroundStyle(FocusTheme.text)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 8)
                    .focusCard(cornerRadius: 8)
                    .shadow(color: Color.black.opacity(0.14), radius: 8, y: 3)
                    .padding(.bottom, 22)
                    .transition(reduceMotion ? .opacity : .opacity.combined(with: .offset(y: 4)))
            }
        }
        .frame(minWidth: 900, maxWidth: .infinity, minHeight: 600, maxHeight: .infinity)
        .background(WindowAccessor { window in
            MainWindowCoordinator.shared.register(window: window)
        })
        .onAppear {
            MainWindowCoordinator.shared.register(openWindow: openWindow)
            Task {
                await service.refreshTasks()
                await service.refreshTimeEntries()
            }
        }
        .onExitCommand {
            handleEscape()
        }
        .alert(
            "Delete task?",
            isPresented: Binding(
                get: { pendingDelete != nil },
                set: { if !$0 { pendingDelete = nil } }
            )
        ) {
            Button("Cancel", role: .cancel) { pendingDelete = nil }
            Button("Delete", role: .destructive) {
                if let task = pendingDelete {
                    nav.clearSelectionIfDeleted(task.id)
                    Task { await service.deleteTask(task: task) }
                    showToast("Task deleted.")
                }
                pendingDelete = nil
            }
        } message: {
            Text(pendingDelete.map {
                "Delete “\($0.title)”? This cannot be undone."
            } ?? "")
        }
        .task(id: toastSeq) {
            guard toastMessage != nil else { return }
            try? await Swift.Task.sleep(nanoseconds: 2_400_000_000)
            if !Swift.Task.isCancelled {
                if reduceMotion {
                    toastMessage = nil
                } else {
                    withAnimation(.easeOut(duration: 0.14)) { toastMessage = nil }
                }
            }
        }
    }

    @ViewBuilder
    private var contentCanvas: some View {
        let canvasShape = RoundedRectangle(cornerRadius: FocusTheme.canvasRadius, style: .continuous)

        Group {
            switch nav.destination {
            case .today, .inbox, .completed:
                TaskListView(
                    onRequestDelete: { pendingDelete = $0 },
                    onToast: showToast
                )
            case .calendar:
                CalendarView(
                    onRequestDelete: { pendingDelete = $0 },
                    onToast: showToast
                )
            case .pomodoro:
                FocusView(onToast: showToast)
            case .settings:
                SettingsView()
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(canvasShape.fill(FocusTheme.contentCanvas))
        .clipShape(canvasShape)
        .overlay(
            canvasShape.strokeBorder(
                contrast == .increased ? FocusTheme.outlineStrong : FocusTheme.outline,
                lineWidth: 1
            )
        )
    }

    private func handleEscape() {
        if service.timerState.kind == .starting {
            service.resetTimer()
        } else if nav.isSearchFocused {
            if !nav.searchText.isEmpty {
                nav.searchText = ""
            } else if nav.inspectedTaskId != nil {
                nav.inspectedTaskId = nil
            }
        } else if nav.sheetTaskId != nil {
            nav.sheetTaskId = nil
        } else if nav.inspectedTaskId != nil {
            nav.inspectedTaskId = nil
        } else if !nav.searchText.isEmpty {
            nav.searchText = ""
        }
    }

    private func showToast(_ message: String) {
        toastSeq += 1
        if reduceMotion {
            toastMessage = message
        } else {
            withAnimation(.easeOut(duration: 0.18)) { toastMessage = message }
        }
    }
}
