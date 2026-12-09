import SwiftUI

/// Reusable hairline task row used in both the compact menu-bar extra
/// and the wider main window task list.
struct TaskRow: View {
    let task: TaskModel
    let subtaskCounts: (done: Int, total: Int)?
    var loggedMinutes: Int = 0
    let isActive: Bool
    let isSelected: Bool
    var isCompact: Bool = false
    var showOverdueDate: Bool = false
    let onSelect: () -> Void
    var onOpenDetail: (() -> Void)? = nil
    let onFocus: () -> Void
    let onToggle: () -> Void
    var onDelete: (() -> Void)? = nil

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var hovering = false

    private var isDone: Bool { task.status == "done" }
    private var showActions: Bool { hovering || isActive || isSelected }
    private var highlighted: Bool { isActive || isSelected }

    var body: some View {
        HStack(spacing: isCompact ? 4 : 8) {
            Button(action: onToggle) {
                FocusCheckbox(isDone: isDone)
                    .frame(width: 26, height: 26)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .help(isDone ? "Mark as not done" : "Mark as done")

            VStack(alignment: .leading, spacing: 2) {
                Text(task.title)
                    .font(.system(size: isCompact ? 13 : 13.5, weight: .medium))
                    .lineLimit(1)
                    .truncationMode(.middle)
                    .strikethrough(isDone)
                    .foregroundStyle(isDone ? FocusTheme.textMuted : FocusTheme.text)

                if !metaItems.isEmpty {
                    HStack(spacing: 8) {
                        ForEach(Array(metaItems.prefix(4))) { item in
                            HStack(spacing: 3) {
                                Image(systemName: item.icon)
                                    .font(.system(size: isCompact ? 9 : 9.5, weight: .medium))
                                Text(item.text)
                                    .font(.system(size: isCompact ? 10.5 : 11, weight: .regular))
                                    .monospacedDigit()
                                    .lineLimit(1)
                            }
                            .foregroundStyle(item.color)
                        }
                    }
                    .help(reminderHelpText(snoozeDate: TaskScheduleFormat.activeSnoozeDate(for: task)))
                }
            }
            Spacer(minLength: 6)

            if !isCompact && loggedMinutes > 0 {
                Text("\(loggedMinutes)m")
                    .font(.system(size: 10.5, weight: .medium, design: .monospaced))
                    .monospacedDigit()
                    .foregroundStyle(FocusTheme.textMuted)
                    .padding(.horizontal, 6)
                    .padding(.vertical, 2)
                    .background(
                        RoundedRectangle(cornerRadius: 4, style: .continuous)
                            .fill(FocusTheme.surfaceSubtle.opacity(0.7))
                    )
            }

            HStack(spacing: 6) {
                if let onOpenDetail {
                    Button(action: onOpenDetail) {
                        Image(systemName: "ellipsis")
                            .font(.system(size: 9.5, weight: .semibold))
                            .frame(width: 24, height: 24)
                            .background(
                                RoundedRectangle(cornerRadius: 7, style: .continuous)
                                    .fill(FocusTheme.surfaceSubtle)
                            )
                            .foregroundStyle(FocusTheme.textMuted)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("Edit task details")
                    .help("Edit title, notes, subtasks and Pomodoro length")
                }

                if !isDone {
                    Button(action: onFocus) {
                        Image(systemName: "play.fill")
                            .font(.system(size: 8.5, weight: .bold))
                            .frame(width: 24, height: 24)
                            .background(
                                RoundedRectangle(cornerRadius: 7, style: .continuous)
                                    .fill(FocusTheme.primaryContainer)
                            )
                            .foregroundStyle(FocusTheme.primary)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("Start focus on \(task.title)")
                    .help("Start a focus session on this task")
                }
            }
            .opacity(showActions ? 1 : 0)
            .allowsHitTesting(showActions)
            .animation(reduceMotion ? nil : .easeOut(duration: 0.14), value: hovering)
        }
        .padding(.leading, isCompact ? 9 : 14)
        .padding(.trailing, isCompact ? 10 : 14)
        .padding(.vertical, isCompact ? 5 : 9)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(isActive ? FocusTheme.primaryContainer : (isSelected ? FocusTheme.surfaceSubtle.opacity(0.65) : Color.clear))
        .overlay(alignment: .leading) {
            if highlighted {
                RoundedRectangle(cornerRadius: 1.5, style: .continuous)
                    .fill(FocusTheme.primary)
                    .frame(width: 3, height: 24)
                    .padding(.leading, 1)
            }
        }
        .contentShape(Rectangle())
        .onHover { hovering = $0 }
        .onTapGesture(count: 2) {
            if let onOpenDetail {
                onOpenDetail()
            } else {
                onSelect()
            }
        }
        .onTapGesture(perform: onSelect)
        .contextMenu {
            Button(action: onFocus) {
                Label("Start focus", systemImage: "play.fill")
            }
            .disabled(isDone)

            if let onOpenDetail {
                Button(action: onOpenDetail) {
                    Label("Edit details…", systemImage: "square.and.pencil")
                }
            }

            Button(action: onToggle) {
                Label(isDone ? "Mark as open" : "Mark as done", systemImage: isDone ? "arrow.uturn.backward" : "checkmark")
            }

            if let onDelete {
                Divider()
                Button(role: .destructive, action: onDelete) {
                    Label("Delete task", systemImage: "trash")
                }
            }
        }
    }

    private struct TaskMetaItem: Identifiable {
        let icon: String
        let text: String
        let color: Color

        var id: String { "\(icon)|\(text)" }
    }

    private var metaItems: [TaskMetaItem] {
        guard !isDone else { return [] }
        var items: [TaskMetaItem] = []

        if TaskScheduleFormat.isReminderActive(for: task) {
            let snoozeDate = TaskScheduleFormat.activeSnoozeDate(for: task)
            if let snoozeDate {
                items.append(TaskMetaItem(
                    icon: "bell.badge.fill",
                    text: TaskScheduleFormat.snoozeDisplayLabel(snoozeDate),
                    color: FocusTheme.pauseAccent
                ))
            } else {
                let time = TaskScheduleFormat.timeString(
                    minutes: task.reminderTimeMin ?? TaskScheduleFormat.defaultReminderTimeMin
                )
                items.append(TaskMetaItem(
                    icon: "bell.fill",
                    text: time,
                    color: FocusTheme.primary
                ))
            }
        }

        if showOverdueDate,
           let day = task.scheduledDate,
           FocusTaskQueries.isOverdue(task) {
            items.append(TaskMetaItem(
                icon: "exclamationmark.circle.fill",
                text: "Overdue \(day.formatted(.dateTime.month(.abbreviated).day()))",
                color: FocusTheme.errorAccent
            ))
        }

        if let timeMin = task.scheduledTimeMin, timeMin >= 0 {
            items.append(TaskMetaItem(
                icon: "clock",
                text: TaskScheduleFormat.timeString(minutes: timeMin),
                color: FocusTheme.textMuted
            ))
        }
        if let durationMin = task.durationMin, durationMin > 0 {
            items.append(TaskMetaItem(
                icon: "hourglass",
                text: "\(durationMin)m",
                color: FocusTheme.textMuted
            ))
        }
        let repeatLabel = RepeatChip.label(for: task)
        if !repeatLabel.isEmpty {
            items.append(TaskMetaItem(
                icon: "repeat",
                text: repeatLabel,
                color: FocusTheme.textMuted
            ))
        }
        if let subtaskCounts, subtaskCounts.total > 0 {
            items.append(TaskMetaItem(
                icon: "checklist",
                text: "\(subtaskCounts.done)/\(subtaskCounts.total)",
                color: FocusTheme.textMuted
            ))
        }
        if items.isEmpty, let day = task.scheduledDate {
            items.append(TaskMetaItem(
                icon: "calendar",
                text: day.formatted(date: .abbreviated, time: .omitted),
                color: FocusTheme.textMuted
            ))
        }
        if items.isEmpty, !task.notes.isEmpty {
            items.append(TaskMetaItem(
                icon: "text.alignleft",
                text: task.notes.replacingOccurrences(of: "\n", with: " "),
                color: FocusTheme.textMuted
            ))
        }
        return items
    }

    private func reminderHelpText(snoozeDate: Date?) -> String {
        if let snoozeDate {
            return "Snoozed until \(TaskScheduleFormat.snoozeDisplayLabel(snoozeDate))"
        }
        let timeStr = TaskScheduleFormat.timeString(
            minutes: task.reminderTimeMin ?? TaskScheduleFormat.defaultReminderTimeMin
        )
        let offsetStr = TaskScheduleFormat.reminderOffsetLabel(task.reminderOffsetMin)
        return "Reminder: \(offsetStr) at \(timeStr)"
    }
}

/// Shared card container rendering hairline `TaskRow` items with completion,
/// selection/inspector, focus, and delete callbacks.
struct TaskListCard: View {
    @EnvironmentObject var service: FocusCoreService
    @EnvironmentObject var nav: AppNavigationState

    let tasks: [TaskModel]
    let subtaskCounts: [UUID: (done: Int, total: Int)]
    let canShowTrailingInspector: Bool
    var showOverdueDate: Bool = false
    let onRequestDelete: (TaskModel) -> Void
    let onToast: (String) -> Void

    var body: some View {
        let shown = Array(tasks.enumerated())
        VStack(spacing: 0) {
            ForEach(shown, id: \.element.id) { index, task in
                TaskRow(
                    task: task,
                    subtaskCounts: subtaskCounts[task.id],
                    loggedMinutes: service.taskFocusedSeconds(task.id) / 60,
                    isActive: service.timerState.taskId == task.id,
                    isSelected: nav.selectedTaskId == task.id,
                    isCompact: false,
                    showOverdueDate: showOverdueDate,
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
}
