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
                if let detail = detailText {
                    Text(detail)
                        .font(.system(size: isCompact ? 10.5 : 11))
                        .foregroundStyle(FocusTheme.textMuted)
                        .lineLimit(1)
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

            HStack(spacing: 4) {
                if let onOpenDetail {
                    Button(action: onOpenDetail) {
                        Image(systemName: "ellipsis")
                            .font(.system(size: 9.5, weight: .semibold))
                            .frame(width: 22, height: 22)
                            .background(
                                RoundedRectangle(cornerRadius: 5, style: .continuous)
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
                            .frame(width: 22, height: 22)
                            .background(
                                RoundedRectangle(cornerRadius: 5, style: .continuous)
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
        .padding(.leading, isCompact ? 9 : 12)
        .padding(.trailing, isCompact ? 10 : 12)
        .padding(.vertical, isCompact ? 5 : 7)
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

    private var detailText: String? {
        var parts: [String] = []
        let repeatLabel = RepeatChip.label(for: task.repeatRule)
        if !repeatLabel.isEmpty { parts.append(repeatLabel) }
        if let subtaskCounts, subtaskCounts.total > 0 {
            parts.append("\(subtaskCounts.done)/\(subtaskCounts.total)")
        }
        if !task.notes.isEmpty {
            parts.append(task.notes.replacingOccurrences(of: "\n", with: " "))
        }
        if parts.isEmpty, let day = task.scheduledDate {
            parts.append(day.formatted(date: .abbreviated, time: .omitted))
        }
        return parts.isEmpty ? nil : parts.joined(separator: " · ")
    }
}
