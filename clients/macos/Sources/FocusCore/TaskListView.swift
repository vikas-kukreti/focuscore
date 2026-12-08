import SwiftUI

private struct IdentifiableTaskID: Identifiable {
    let id: UUID
}

/// Primary task list surface for Today, All Tasks, and Completed, paired with
/// a trailing TaskDetailPopoverView inspector (or sheet on narrow windows).
struct TaskListView: View {
    @EnvironmentObject var service: FocusCoreService
    @EnvironmentObject var nav: AppNavigationState

    let onRequestDelete: (TaskModel) -> Void
    let onToast: (String) -> Void

    private var destination: SidebarDestination { nav.destination }

    private var tasks: [TaskModel] {
        FocusTaskQueries.tasks(for: destination, searchText: nav.searchText, in: service)
    }

    private var subtaskCounts: [UUID: (done: Int, total: Int)] {
        FocusTaskQueries.subtaskCounts(from: service)
    }

    private var trimmedSearch: String {
        nav.searchText.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    private var startTarget: TaskModel? {
        if let active = FocusTaskQueries.activeTask(in: service), active.status != "done" {
            return active
        }
        if let selectedId = nav.selectedTaskId,
           let selected = tasks.first(where: { $0.id == selectedId && $0.status != "done" }) {
            return selected
        }
        return FocusTaskQueries.todayOpenTasks(from: service).first
            ?? FocusTaskQueries.allOpenTasks(from: service).first
    }

    private var countLabel: String {
        let base = destination == .completed
            ? "\(tasks.count) completed"
            : "\(tasks.count) open"
        if trimmedSearch.isEmpty {
            return base
        }
        return "\(base) · matching “\(trimmedSearch)”"
    }

    var body: some View {
        GeometryReader { geo in
            let canShowTrailingInspector = geo.size.width >= 720

            HStack(spacing: 0) {
                listColumn(canShowTrailingInspector: canShowTrailingInspector)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)

                if canShowTrailingInspector, let inspectedId = nav.inspectedTaskId {
                    Rectangle()
                        .fill(FocusTheme.outline)
                        .frame(width: 1)

                    TaskDetailPopoverView(
                        taskId: inspectedId,
                        showsBackButton: false,
                        closeOnStartFocus: false,
                        onClose: { nav.inspectedTaskId = nil },
                        onDelete: onRequestDelete,
                        onToast: onToast
                    )
                    .frame(width: 340)
                    .frame(maxHeight: .infinity)
                }
            }
            .onChange(of: canShowTrailingInspector) { wide in
                if !wide, let inspectedId = nav.inspectedTaskId {
                    nav.inspectedTaskId = nil
                    nav.sheetTaskId = inspectedId
                } else if wide, let sheetId = nav.sheetTaskId {
                    nav.sheetTaskId = nil
                    nav.inspectedTaskId = sheetId
                }
            }
            .sheet(item: Binding<IdentifiableTaskID?>(
                get: {
                    guard !canShowTrailingInspector, let id = nav.sheetTaskId else { return nil }
                    return IdentifiableTaskID(id: id)
                },
                set: { next in
                    nav.sheetTaskId = next?.id
                }
            )) { item in
                TaskDetailPopoverView(
                    taskId: item.id,
                    showsBackButton: true,
                    closeOnStartFocus: true,
                    onClose: { nav.sheetTaskId = nil },
                    onDelete: { task in
                        nav.sheetTaskId = nil
                        onRequestDelete(task)
                    },
                    onToast: onToast
                )
                .environmentObject(service)
                .frame(minWidth: 380, idealWidth: 400, minHeight: 500, idealHeight: 560)
            }
        }
    }

    private func listColumn(canShowTrailingInspector: Bool) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            listHeader
                .padding(.horizontal, 22)
                .padding(.top, 18)
                .padding(.bottom, 14)

            Rectangle()
                .fill(FocusTheme.outline)
                .frame(height: 1)

            ScrollViewReader { proxy in
                ScrollView {
                    VStack(alignment: .leading, spacing: 14) {
                        if destination != .completed {
                            QuickAddBar(
                                scheduledToday: destination == .today,
                                focusTrigger: nav.focusQuickAddToken,
                                onFocusedChange: { nav.isQuickAddFocused = $0 },
                                onTaskAdded: { createdId in
                                    nav.selectedTaskId = createdId
                                }
                            )
                            .id("quick-add-top")
                        }

                        if tasks.isEmpty {
                            emptyState
                        } else {
                            taskListCard(canShowTrailingInspector: canShowTrailingInspector)
                        }
                    }
                    .padding(22)
                }
                .scrollIndicators(.never)
                .onChange(of: nav.focusQuickAddToken) { _ in
                    proxy.scrollTo("quick-add-top", anchor: .top)
                }
            }
        }
    }

    private var listHeader: some View {
        HStack(alignment: .center, spacing: 12) {
            VStack(alignment: .leading, spacing: 2) {
                HStack(spacing: 8) {
                    Text(destination.title)
                        .font(.system(size: 18, weight: .semibold))
                        .foregroundStyle(FocusTheme.text)

                    if destination == .today {
                        Text(Date.now.formatted(.dateTime.weekday(.abbreviated).month(.abbreviated).day()))
                            .font(.system(size: 12))
                            .foregroundStyle(FocusTheme.textMuted)
                    }
                }

                HStack(spacing: 8) {
                    Text(countLabel)
                        .font(.system(size: 11.5))
                        .foregroundStyle(FocusTheme.textMuted)
                        .monospacedDigit()

                    if !trimmedSearch.isEmpty {
                        Button("Clear search") {
                            nav.searchText = ""
                        }
                        .buttonStyle(.plain)
                        .font(.system(size: 11, weight: .medium))
                        .foregroundStyle(FocusTheme.primary)
                    }
                }
            }

            Spacer(minLength: 10)

            CompactTimerChip(startTarget: startTarget) {
                nav.selectDestination(.focus)
            }

            Button {
                nav.triggerNewTask()
            } label: {
                Label("New Task", systemImage: "plus")
            }
            .buttonStyle(.borderedProminent)
            .controlSize(.regular)
            .help("Focus quick add (⌘N)")
        }
    }

    private func taskListCard(canShowTrailingInspector: Bool) -> some View {
        let shown = Array(tasks.enumerated())
        return VStack(spacing: 0) {
            ForEach(shown, id: \.element.id) { index, task in
                TaskRow(
                    task: task,
                    subtaskCounts: subtaskCounts[task.id],
                    loggedMinutes: service.taskFocusedSeconds(task.id) / 60,
                    isActive: service.timerState.taskId == task.id,
                    isSelected: nav.selectedTaskId == task.id,
                    isCompact: false,
                    onSelect: {
                        if canShowTrailingInspector {
                            nav.openTask(task.id, inlineInspector: true)
                        } else {
                            nav.selectedTaskId = task.id
                        }
                    },
                    onOpenDetail: {
                        nav.openTask(task.id, inlineInspector: canShowTrailingInspector)
                    },
                    onFocus: {
                        nav.selectedTaskId = task.id
                        service.startTimer(taskId: task.id)
                    },
                    onToggle: {
                        let done = task.status != "done"
                        let repeating = done && task.repeatRule != "none"
                        Task {
                            let nextDate = await service.setDone(task: task, done: done)
                            if repeating {
                                onToast(RepeatChip.advanceLabel(nextDate))
                            }
                        }
                    },
                    onDelete: {
                        onRequestDelete(task)
                    }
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

    private var emptyState: some View {
        let allMatches = trimmedSearch.isEmpty
            ? []
            : FocusTaskQueries.tasks(for: .all, searchText: trimmedSearch, in: service)

        return VStack(spacing: 8) {
            Image(systemName: trimmedSearch.isEmpty ? destination.symbol : "magnifyingglass")
                .font(.system(size: 22, weight: .regular))
                .foregroundStyle(FocusTheme.textMuted.opacity(0.75))

            if !trimmedSearch.isEmpty {
                Text("No matching tasks")
                    .font(.system(size: 13.5, weight: .semibold))
                    .foregroundStyle(FocusTheme.text)
                Text("No tasks match “\(trimmedSearch)” in \(destination.title).")
                    .font(.system(size: 12))
                    .foregroundStyle(FocusTheme.textMuted)
                HStack(spacing: 8) {
                    Button("Clear search") {
                        nav.searchText = ""
                    }
                    .buttonStyle(.bordered)
                    .controlSize(.small)

                    if destination != .all && !allMatches.isEmpty {
                        Button("Search All Tasks (\(allMatches.count))") {
                            nav.selectDestination(.all)
                        }
                        .buttonStyle(.borderedProminent)
                        .controlSize(.small)
                    }
                }
                .padding(.top, 4)
            } else {
                switch destination {
                case .today:
                    let hasBacklog = !FocusTaskQueries.allOpenTasks(from: service).isEmpty
                    Text("Nothing scheduled")
                        .font(.system(size: 13.5, weight: .semibold))
                        .foregroundStyle(FocusTheme.text)
                    Text(hasBacklog
                         ? "Switch to All Tasks to see your full list."
                         : "Type above to add a task.")
                        .font(.system(size: 12))
                        .foregroundStyle(FocusTheme.textMuted)
                case .all:
                    Text("No open tasks")
                        .font(.system(size: 13.5, weight: .semibold))
                        .foregroundStyle(FocusTheme.text)
                    Text("Type above to add a task.")
                        .font(.system(size: 12))
                        .foregroundStyle(FocusTheme.textMuted)
                case .completed:
                    Text("No completed tasks yet")
                        .font(.system(size: 13.5, weight: .semibold))
                        .foregroundStyle(FocusTheme.text)
                    Text("Finished one-off tasks appear here.")
                        .font(.system(size: 12))
                        .foregroundStyle(FocusTheme.textMuted)
                case .focus, .settings:
                    EmptyView()
                }
            }
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 36)
        .padding(.horizontal, 20)
        .focusCard()
    }
}
