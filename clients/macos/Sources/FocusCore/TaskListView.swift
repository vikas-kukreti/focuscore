import SwiftUI

/// Primary task list surface for Today, Inbox, and secondary Completed view,
/// paired with the shared trailing detail inspector / narrow-window sheet.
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
            ?? FocusTaskQueries.inboxOpenTasks(from: service).first
            ?? FocusTaskQueries.allOpenTasks(from: service).first
    }

    private var countLabel: String {
        let base: String
        switch destination {
        case .today:
            let overdueCount = tasks.filter { FocusTaskQueries.isOverdue($0) }.count
            if overdueCount > 0 && trimmedSearch.isEmpty {
                base = "\(tasks.count) open · \(overdueCount) overdue"
            } else {
                base = "\(tasks.count) open"
            }
        case .inbox:
            base = "\(tasks.count) unscheduled"
        case .completed:
            base = "\(tasks.count) completed"
        case .calendar, .pomodoro, .settings:
            base = "\(tasks.count)"
        }
        if trimmedSearch.isEmpty {
            return base
        }
        return "\(base) · matching “\(trimmedSearch)”"
    }

    var body: some View {
        TaskInspectorSplitView(onRequestDelete: onRequestDelete, onToast: onToast) { canShowTrailingInspector in
            listColumn(canShowTrailingInspector: canShowTrailingInspector)
        }
        .onAppear {
            if nav.pendingQuickAddFocus && (destination == .today || destination == .inbox) {
                nav.pendingQuickAddFocus = false
                Swift.Task { @MainActor in
                    nav.focusQuickAddToken &+= 1
                }
            }
        }
    }

    private func listColumn(canShowTrailingInspector: Bool) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            listHeader
                .padding(.horizontal, 28)
                .padding(.top, 20)
                .padding(.bottom, 16)

            Rectangle()
                .fill(FocusTheme.outline)
                .frame(height: 1)

            ScrollViewReader { proxy in
                ScrollView {
                    VStack(alignment: .leading, spacing: 16) {
                        if destination == .today || destination == .inbox {
                            QuickAddBar(
                                placeholder: destination == .inbox
                                    ? "Add a task to Inbox…"
                                    : "What do you want to focus on?",
                                scheduleTarget: destination == .inbox ? .inbox : .today,
                                showsScheduleChips: true,
                                focusTrigger: nav.focusQuickAddToken,
                                onFocusedChange: { nav.isQuickAddFocused = $0 },
                                onTaskAdded: { createdId in
                                    nav.selectedTaskId = createdId
                                }
                            )
                            .id("quick-add-top")
                        }

                        if tasks.isEmpty {
                            emptyState(canShowTrailingInspector: canShowTrailingInspector)
                        } else {
                            TaskListCard(
                                tasks: tasks,
                                subtaskCounts: subtaskCounts,
                                canShowTrailingInspector: canShowTrailingInspector,
                                showOverdueDate: destination == .today,
                                onRequestDelete: onRequestDelete,
                                onToast: onToast
                            )
                        }
                    }
                    .frame(maxWidth: 840)
                    .padding(.horizontal, 28)
                    .padding(.vertical, 20)
                    .frame(maxWidth: .infinity)
                }
                .scrollIndicators(.never)
                .onChange(of: nav.focusQuickAddToken) { _ in
                    nav.pendingQuickAddFocus = false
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
                        .font(.system(size: 23, weight: .bold))
                        .foregroundStyle(FocusTheme.text)

                    if destination == .today {
                        Text(Date.now.formatted(.dateTime.weekday(.abbreviated).month(.abbreviated).day()))
                            .font(.system(size: 11.5, weight: .medium))
                            .foregroundStyle(FocusTheme.primary)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 3)
                            .background(
                                Capsule().fill(FocusTheme.primaryContainer)
                            )
                    } else if destination == .inbox {
                        Text("Unscheduled")
                            .font(.system(size: 11.5, weight: .medium))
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
                nav.selectDestination(.pomodoro)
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

    @ViewBuilder
    private func emptyState(canShowTrailingInspector: Bool) -> some View {
        if !trimmedSearch.isEmpty {
            let todayMatches = FocusTaskQueries.tasks(for: .today, searchText: trimmedSearch, in: service)
            let inboxMatches = FocusTaskQueries.tasks(for: .inbox, searchText: trimmedSearch, in: service)
            let completedMatches = FocusTaskQueries.tasks(for: .completed, searchText: trimmedSearch, in: service)
            let allOpenMatches = FocusTaskQueries.matchingAllOpenTasks(searchText: trimmedSearch, in: service)
            let futureMatches = allOpenMatches.filter {
                !FocusTaskQueries.isInToday($0) && !FocusTaskQueries.isInInbox($0)
            }

            VStack(alignment: .leading, spacing: 14) {
                VStack(spacing: 10) {
                    Image(systemName: "magnifyingglass")
                        .font(.system(size: 19, weight: .medium))
                        .foregroundStyle(FocusTheme.primary)
                        .frame(width: 46, height: 46)
                        .background(Circle().fill(FocusTheme.primaryContainer))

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

                        if destination != .today && !todayMatches.isEmpty {
                            Button("Check Today (\(todayMatches.count))") {
                                nav.selectDestination(.today)
                            }
                            .buttonStyle(.borderedProminent)
                            .controlSize(.small)
                        }

                        if destination != .inbox && !inboxMatches.isEmpty {
                            Button("Check Inbox (\(inboxMatches.count))") {
                                nav.selectDestination(.inbox)
                            }
                            .buttonStyle(.borderedProminent)
                            .controlSize(.small)
                        }

                        if let firstFutureDate = futureMatches.first?.scheduledDate {
                            Button("View in Calendar (\(futureMatches.count))") {
                                nav.openCalendar(on: firstFutureDate)
                            }
                            .buttonStyle(.bordered)
                            .controlSize(.small)
                        }

                        if destination != .completed && !completedMatches.isEmpty {
                            Button("Check Completed (\(completedMatches.count))") {
                                nav.selectDestination(.completed)
                            }
                            .buttonStyle(.bordered)
                            .controlSize(.small)
                        }
                    }
                    .padding(.top, 4)
                }
                .frame(maxWidth: .infinity)
                .padding(.vertical, 28)
                .padding(.horizontal, 24)
                .focusCard()

                if !allOpenMatches.isEmpty {
                    VStack(alignment: .leading, spacing: 6) {
                        Text("OTHER MATCHING TASKS")
                            .font(.system(size: 10, weight: .semibold))
                            .tracking(0.6)
                            .foregroundStyle(FocusTheme.textMuted)

                        TaskListCard(
                            tasks: allOpenMatches,
                            subtaskCounts: subtaskCounts,
                            canShowTrailingInspector: canShowTrailingInspector,
                            showOverdueDate: true,
                            onRequestDelete: onRequestDelete,
                            onToast: onToast
                        )
                    }
                }
            }
        } else {
            VStack(spacing: 10) {
                Image(systemName: destination.symbol)
                    .font(.system(size: 19, weight: .medium))
                    .foregroundStyle(FocusTheme.primary)
                    .frame(width: 46, height: 46)
                    .background(Circle().fill(FocusTheme.primaryContainer))

                switch destination {
                case .today:
                    let inboxCount = FocusTaskQueries.inboxOpenTasks(from: service).count
                    Text("No tasks scheduled today")
                        .font(.system(size: 13.5, weight: .semibold))
                        .foregroundStyle(FocusTheme.text)
                    Text(inboxCount > 0
                         ? "No tasks scheduled today — check Inbox or add one above."
                         : "Type above to add a task for today.")
                        .font(.system(size: 12))
                        .foregroundStyle(FocusTheme.textMuted)
                    if inboxCount > 0 {
                        Button("Check Inbox (\(inboxCount))") {
                            nav.selectDestination(.inbox)
                        }
                        .buttonStyle(.bordered)
                        .controlSize(.small)
                        .padding(.top, 4)
                    }
                case .inbox:
                    let todayCount = FocusTaskQueries.todayOpenTasks(from: service).count
                    Text("Inbox is clear")
                        .font(.system(size: 13.5, weight: .semibold))
                        .foregroundStyle(FocusTheme.text)
                    Text(todayCount > 0
                         ? "You have \(todayCount) open task\(todayCount == 1 ? "" : "s") in Today — or capture something unscheduled above."
                         : "Capture unscheduled tasks here before picking a day.")
                        .font(.system(size: 12))
                        .foregroundStyle(FocusTheme.textMuted)
                    if todayCount > 0 {
                        Button("Check Today (\(todayCount))") {
                            nav.selectDestination(.today)
                        }
                        .buttonStyle(.bordered)
                        .controlSize(.small)
                        .padding(.top, 4)
                    }
                case .completed:
                    Text("No completed tasks yet")
                        .font(.system(size: 13.5, weight: .semibold))
                        .foregroundStyle(FocusTheme.text)
                    Text("Finished one-off tasks appear here.")
                        .font(.system(size: 12))
                        .foregroundStyle(FocusTheme.textMuted)
                case .calendar, .pomodoro, .settings:
                    EmptyView()
                }
            }
            .frame(maxWidth: .infinity)
            .padding(.vertical, 30)
            .padding(.horizontal, 24)
            .focusCard()
        }
    }
}
