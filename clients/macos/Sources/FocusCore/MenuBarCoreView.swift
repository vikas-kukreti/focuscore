import AppKit
import SwiftUI

/// Compact 360 pt menu-bar extra popover hosting only core, glanceable features:
/// live timer controls, active + up to 3 Today tasks, one-line quick add,
/// Open FocusCore, sync status, and Quit.
struct MenuBarCoreView: View {
    @EnvironmentObject var service: FocusCoreService
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.colorSchemeContrast) private var contrast
    @Environment(\.dismiss) private var dismissMenuBar
    @Environment(\.openWindow) private var openWindow

    @State private var selectedTaskId: UUID?
    @State private var toastMessage: String?
    @State private var toastSeq = 0

    private var activeTask: TaskModel? {
        FocusTaskQueries.activeTask(in: service)
    }

    private var subtaskCounts: [UUID: (done: Int, total: Int)] {
        FocusTaskQueries.subtaskCounts(from: service)
    }

    private var todayOpen: [TaskModel] {
        FocusTaskQueries.todayOpenTasks(from: service)
    }

    private var inboxOpen: [TaskModel] {
        FocusTaskQueries.inboxOpenTasks(from: service)
    }

    private var isShowingFallbackInbox: Bool {
        todayOpen.isEmpty && !inboxOpen.isEmpty
    }

    /// Active task (if any) followed by up to 3 open tasks from Today (or Inbox as fallback).
    private var glanceableTasks: [TaskModel] {
        var result: [TaskModel] = []
        if let activeTask {
            result.append(activeTask)
        }
        let pool = todayOpen.isEmpty ? inboxOpen : todayOpen
        var addedOthers = 0
        for task in pool {
            if task.id == activeTask?.id { continue }
            result.append(task)
            addedOthers += 1
            if addedOthers >= 3 { break }
        }
        return result
    }

    private var startTarget: TaskModel? {
        if let activeTask, activeTask.status != "done" { return activeTask }
        if let selectedTaskId,
           let selected = glanceableTasks.first(where: { $0.id == selectedTaskId && $0.status != "done" }) {
            return selected
        }
        return glanceableTasks.first { $0.status != "done" }
    }

    private var sectionLabel: String {
        if activeTask != nil && !todayOpen.isEmpty { return "ACTIVE & TODAY" }
        if activeTask != nil && isShowingFallbackInbox { return "ACTIVE & INBOX" }
        if activeTask != nil { return "ACTIVE TASK" }
        if isShowingFallbackInbox { return "INBOX" }
        return "TODAY"
    }

    var body: some View {
        ZStack(alignment: .bottom) {
            VStack(spacing: 0) {
                header
                Rectangle()
                    .fill(FocusTheme.outline)
                    .frame(height: 1)

                VStack(alignment: .leading, spacing: 12) {
                    TimerCardView(
                        style: .compact,
                        startTarget: startTarget,
                        onToast: showToast
                    )

                    quickAddSection
                    glanceableTaskSection
                }
                .padding(.horizontal, 14)
                .padding(.vertical, 12)

                Rectangle()
                    .fill(FocusTheme.outline)
                    .frame(height: 1)
                footer
            }
            .frame(width: 360)

            if let toastMessage {
                Text(toastMessage)
                    .font(.system(size: 11.5, weight: .medium))
                    .foregroundStyle(FocusTheme.text)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 7)
                    .focusCard(cornerRadius: 8)
                    .shadow(color: Color.black.opacity(0.14), radius: 6, y: 2)
                    .padding(.bottom, 54)
                    .transition(reduceMotion ? .opacity : .opacity.combined(with: .offset(y: 4)))
            }
        }
        .onExitCommand {
            if service.timerState.kind == .starting {
                service.resetTimer()
            } else {
                dismissMenuBar()
            }
        }
        .onAppear {
            PopoverCoordinator.shared.close()
            MainWindowCoordinator.shared.register(openWindow: openWindow)
            Task {
                await service.refreshTasks()
                await service.refreshTimeEntries()
            }
        }
        .onChange(of: service.timerState.kind) { kind in
            if kind == .starting {
                dismissMenuBar()
            }
        }
        .onChange(of: service.celebration?.id) { id in
            if id != nil {
                dismissMenuBar()
            }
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

    // MARK: - Header

    private var header: some View {
        let focusedMin = service.todayFocusedSeconds / 60
        let dateText = Date.now.formatted(.dateTime.weekday(.abbreviated).month(.abbreviated).day())

        return HStack(spacing: 9) {
            FocusMark(size: 24)

            VStack(alignment: .leading, spacing: 0) {
                Text("FocusCore")
                    .font(.system(size: 14.5, weight: .semibold))
                    .foregroundStyle(FocusTheme.text)
                Text(focusedMin > 0 ? "\(dateText) · \(focusedMin)m focused" : dateText)
                    .font(.system(size: 10.5))
                    .foregroundStyle(FocusTheme.textMuted)
                    .monospacedDigit()
            }

            Spacer(minLength: 6)

            syncDotChip

            Button {
                openMainWindow()
            } label: {
                Image(systemName: "macwindow")
                    .font(.system(size: 12, weight: .medium))
                    .foregroundStyle(FocusTheme.textMuted)
                    .frame(width: 28, height: 28)
                    .background(
                        RoundedRectangle(cornerRadius: FocusTheme.buttonRadius, style: .continuous)
                            .fill(FocusTheme.surfaceSubtle)
                    )
                    .overlay(
                        RoundedRectangle(cornerRadius: FocusTheme.buttonRadius, style: .continuous)
                            .strokeBorder(contrast == .increased ? FocusTheme.outlineStrong : Color.clear, lineWidth: 1)
                    )
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Open FocusCore")
            .help("Open FocusCore window")
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 10)
    }

    private var syncDotChip: some View {
        let label = FocusSyncPresentation.shortLabel(for: service)
        return Button {
            openMainWindow(destination: .settings)
        } label: {
            HStack(spacing: 4) {
                Circle()
                    .fill(FocusSyncPresentation.color(for: service))
                    .frame(width: 6, height: 6)
                Text(label)
                    .font(.system(size: 10, weight: .medium))
                    .foregroundStyle(FocusTheme.textMuted)
                    .lineLimit(1)
            }
            .padding(.horizontal, 7)
            .padding(.vertical, 4)
            .background(
                RoundedRectangle(cornerRadius: FocusTheme.buttonRadius, style: .continuous)
                    .fill(FocusTheme.surfaceSubtle)
            )
            .overlay(
                RoundedRectangle(cornerRadius: FocusTheme.buttonRadius, style: .continuous)
                    .strokeBorder(contrast == .increased ? FocusTheme.outlineStrong : Color.clear, lineWidth: 1)
            )
        }
        .buttonStyle(.plain)
        .accessibilityLabel("Sync status: \(label)")
        .help(FocusSyncPresentation.helpText(for: service))
    }

    // MARK: - Quick add

    private var quickAddSection: some View {
        QuickAddBar(
            scheduleTarget: .today,
            onTaskAdded: { createdId in
                selectedTaskId = createdId
            }
        )
    }

    // MARK: - Glanceable tasks

    private var glanceableTaskSection: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack {
                Text(sectionLabel)
                    .font(.system(size: 10, weight: .semibold))
                    .tracking(0.6)
                    .foregroundStyle(FocusTheme.textMuted)
                Spacer()
                if !todayOpen.isEmpty {
                    Text("\(todayOpen.count) open today")
                        .font(.system(size: 10))
                        .foregroundStyle(FocusTheme.textMuted)
                        .monospacedDigit()
                }
            }

            if glanceableTasks.isEmpty {
                HStack(spacing: 8) {
                    Image(systemName: "sun.max")
                        .font(.system(size: 13))
                        .foregroundStyle(FocusTheme.textMuted.opacity(0.75))
                    Text("No open tasks — type above to add one.")
                        .font(.system(size: 11.5))
                        .foregroundStyle(FocusTheme.textMuted)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal, 12)
                .padding(.vertical, 12)
                .focusCard()
            } else {
                let shown = Array(glanceableTasks.enumerated())
                VStack(spacing: 0) {
                    ForEach(shown, id: \.element.id) { index, task in
                        TaskRow(
                            task: task,
                            subtaskCounts: subtaskCounts[task.id],
                            isActive: service.timerState.taskId == task.id,
                            isSelected: selectedTaskId == task.id,
                            isCompact: true,
                            onSelect: {
                                selectedTaskId = task.id
                            },
                            onOpenDetail: nil,
                            onFocus: {
                                selectedTaskId = task.id
                                service.startTimer(taskId: task.id)
                            },
                            onToggle: {
                                let done = task.status != "done"
                                let repeating = done && task.repeatRule != "none"
                                Task {
                                    let nextDate = await service.setDone(task: task, done: done)
                                    if repeating {
                                        showToast(RepeatChip.advanceLabel(nextDate))
                                    }
                                }
                            },
                            onDelete: nil
                        )
                        if index < shown.count - 1 {
                            Rectangle()
                                .fill(FocusTheme.outline)
                                .frame(height: 1)
                                .padding(.leading, 14)
                        }
                    }
                }
                .focusCard()
            }
        }
    }

    // MARK: - Footer

    private var footer: some View {
        VStack(spacing: 8) {
            Button {
                openMainWindow()
            } label: {
                Label("Open FocusCore", systemImage: "macwindow")
                    .frame(maxWidth: .infinity)
            }
            .buttonStyle(.borderedProminent)
            .controlSize(.regular)

            HStack(spacing: 6) {
                Button {
                    openMainWindow(destination: .settings)
                } label: {
                    HStack(spacing: 5) {
                        Circle()
                            .fill(FocusSyncPresentation.color(for: service))
                            .frame(width: 6, height: 6)
                        Text(FocusSyncPresentation.detailedLabel(for: service))
                            .font(.system(size: 10))
                            .foregroundStyle(FocusTheme.textMuted)
                            .lineLimit(1)
                            .truncationMode(.tail)
                    }
                }
                .buttonStyle(.plain)

                Spacer(minLength: 6)

                Button("Quit") { NSApp.terminate(nil) }
                    .buttonStyle(.plain)
                    .font(.system(size: 10.5, weight: .medium))
                    .foregroundStyle(FocusTheme.textMuted)
            }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 10)
    }

    // MARK: - Helpers

    private func openMainWindow(destination: SidebarDestination? = nil) {
        if let destination {
            AppNavigationState.shared.selectDestination(destination)
        }
        MainWindowCoordinator.shared.openMainWindow(using: openWindow)
        dismissMenuBar()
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
