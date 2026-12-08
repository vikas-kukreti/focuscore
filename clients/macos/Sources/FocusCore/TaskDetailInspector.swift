import SwiftUI

private struct IdentifiableTaskID: Identifiable {
    let id: UUID
}

/// Shared two-pane container pairing primary task content with either a 340 pt
/// trailing `TaskDetailPopoverView` inspector or a sheet on narrower windows.
struct TaskInspectorSplitView<Content: View>: View {
    @EnvironmentObject var service: FocusCoreService
    @EnvironmentObject var nav: AppNavigationState

    let onRequestDelete: (TaskModel) -> Void
    let onToast: (String) -> Void
    @ViewBuilder let content: (Bool) -> Content

    var body: some View {
        GeometryReader { geo in
            let canShowTrailingInspector = geo.size.width >= 720

            HStack(spacing: 0) {
                content(canShowTrailingInspector)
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
}

/// Task detail editor used as the trailing inspector inside the main window
/// or as a sheet when the window is narrow.
struct TaskDetailPopoverView: View {
    @EnvironmentObject var service: FocusCoreService

    let taskId: UUID
    var showsBackButton: Bool = false
    var closeOnStartFocus: Bool = false
    let onClose: () -> Void
    let onDelete: (TaskModel) -> Void
    let onToast: (String) -> Void

    @State private var title: String = ""
    @State private var notes: String = ""
    @State private var repeatRule: String = "none"
    @State private var durationSec: Int = 25 * 60
    @State private var newSubtaskTitle: String = ""

    private var task: TaskModel? {
        service.tasks.first { $0.id == taskId && $0.deletedAt == nil }
    }

    private var subtasks: [TaskModel] {
        service.tasks
            .filter { $0.deletedAt == nil && $0.parentId == taskId }
            .sorted { ($0.status == "done" ? 1 : 0, $0.sortOrder, $0.title) < ($1.status == "done" ? 1 : 0, $1.sortOrder, $1.title) }
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                headerBar

                if let task {
                    pomodoroCard(for: task)
                    repeatSection
                    titleAndNotesSection
                    subtasksSection

                    Button {
                        Task { await saveChanges(silent: false) }
                    } label: {
                        Text("Save changes")
                            .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.borderedProminent)
                } else {
                    Text("Task not found.")
                        .font(.system(size: 12.5))
                        .foregroundStyle(FocusTheme.textMuted)
                }
            }
            .padding(16)
        }
        .scrollIndicators(.never)
        .onAppear { syncFieldsFromTask() }
        .onChange(of: taskId) { _ in syncFieldsFromTask() }
    }

    private var headerBar: some View {
        HStack(spacing: 8) {
            if showsBackButton {
                Button {
                    onClose()
                } label: {
                    Label("Close", systemImage: "chevron.left")
                }
                .buttonStyle(.bordered)
            } else {
                Text("Task Details")
                    .font(.system(size: 12.5, weight: .semibold))
                    .foregroundStyle(FocusTheme.textMuted)
            }

            Spacer()

            if let task {
                Button(task.status == "done" ? "Reopen" : "Complete") {
                    let markDone = task.status != "done"
                    let repeating = markDone && task.repeatRule != "none"
                    Task {
                        let next = await service.setDone(task: task, done: markDone)
                        if repeating {
                            onToast(RepeatChip.advanceLabel(next))
                        } else {
                            onToast(markDone ? "Completed." : "Reopened.")
                        }
                    }
                }
                .buttonStyle(.bordered)

                Button {
                    onDelete(task)
                } label: {
                    Image(systemName: "trash")
                        .foregroundStyle(FocusTheme.errorAccent)
                }
                .buttonStyle(.bordered)
                .accessibilityLabel("Delete task")
                .help("Delete task")
            }

            if !showsBackButton {
                Button {
                    onClose()
                } label: {
                    Image(systemName: "xmark")
                        .font(.system(size: 10, weight: .semibold))
                        .foregroundStyle(FocusTheme.textMuted)
                        .frame(width: 22, height: 22)
                        .background(
                            RoundedRectangle(cornerRadius: 5, style: .continuous)
                                .fill(FocusTheme.surfaceSubtle)
                        )
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Close inspector")
                .help("Close inspector (Esc)")
            }
        }
        .controlSize(.small)
    }

    private func pomodoroCard(for task: TaskModel) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text("POMODORO")
                    .font(.system(size: 10, weight: .semibold))
                    .tracking(0.6)
                    .foregroundStyle(FocusTheme.textMuted)
                Spacer()
                let loggedMin = service.taskFocusedSeconds(task.id) / 60
                if loggedMin > 0 {
                    Text("\(loggedMin)m logged")
                        .font(.system(size: 10.5))
                        .foregroundStyle(FocusTheme.textMuted)
                        .monospacedDigit()
                }
            }

            Picker("Pomodoro length", selection: Binding(
                get: { durationSec },
                set: { sec in
                    durationSec = sec
                    service.setDurationSec(sec, for: task.id)
                }
            )) {
                ForEach([15, 25, 45, 60], id: \.self) { mins in
                    Text("\(mins)m").tag(mins * 60)
                }
            }
            .pickerStyle(.segmented)
            .labelsHidden()
            .controlSize(.small)

            Button {
                Task {
                    await saveChanges(silent: true)
                    service.startTimer(taskId: task.id, mode: .pomodoro, totalSeconds: durationSec)
                    if closeOnStartFocus {
                        onClose()
                    }
                }
            } label: {
                Text("Start \(durationSec / 60)m focus")
                    .frame(maxWidth: .infinity)
            }
            .buttonStyle(.borderedProminent)
            .disabled(task.status == "done")
        }
        .padding(12)
        .focusCard()
    }

    private var repeatSection: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text("Repeat")
                .font(.system(size: 11, weight: .semibold))
                .foregroundStyle(FocusTheme.textMuted)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 6) {
                    ForEach(RepeatChip.options, id: \.self) { rule in
                        Button {
                            repeatRule = rule
                        } label: {
                            Text(rule == "none" ? "No repeat" : RepeatChip.compactLabel(for: rule))
                                .font(.system(size: 10.5, weight: .medium))
                                .foregroundStyle(repeatRule == rule ? FocusTheme.onPrimaryContainer : FocusTheme.textMuted)
                                .padding(.horizontal, 8)
                                .padding(.vertical, 4)
                                .background(
                                    RoundedRectangle(cornerRadius: 6, style: .continuous)
                                        .fill(repeatRule == rule ? FocusTheme.primaryContainer : FocusTheme.surfaceSubtle)
                                )
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
        }
    }

    private var titleAndNotesSection: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text("Title")
                .font(.system(size: 11, weight: .semibold))
                .foregroundStyle(FocusTheme.textMuted)
            TextField("Task title", text: $title)
                .textFieldStyle(.roundedBorder)

            Text("Notes")
                .font(.system(size: 11, weight: .semibold))
                .foregroundStyle(FocusTheme.textMuted)
                .padding(.top, 2)
            TextEditor(text: $notes)
                .font(.system(size: 12.5))
                .scrollContentBackground(.hidden)
                .foregroundStyle(FocusTheme.text)
                .padding(6)
                .frame(minHeight: 88, maxHeight: 168)
                .background(
                    RoundedRectangle(cornerRadius: FocusTheme.fieldRadius, style: .continuous)
                        .fill(FocusTheme.textBackground)
                )
                .overlay(
                    RoundedRectangle(cornerRadius: FocusTheme.fieldRadius, style: .continuous)
                        .strokeBorder(FocusTheme.outline, lineWidth: 1)
                )
        }
    }

    private var subtasksSection: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack {
                Text("Subtasks")
                    .font(.system(size: 11, weight: .semibold))
                    .foregroundStyle(FocusTheme.textMuted)
                Spacer()
                if !subtasks.isEmpty {
                    Text("\(subtasks.filter { $0.status == "done" }.count)/\(subtasks.count)")
                        .font(.system(size: 10.5))
                        .foregroundStyle(FocusTheme.textMuted)
                }
            }

            VStack(spacing: 4) {
                ForEach(subtasks) { sub in
                    HStack(spacing: 6) {
                        Button {
                            Task { await service.setDone(task: sub, done: sub.status != "done") }
                        } label: {
                            FocusCheckbox(isDone: sub.status == "done")
                                .frame(width: 22, height: 22)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)

                        Text(sub.title)
                            .font(.system(size: 12.5))
                            .strikethrough(sub.status == "done")
                            .foregroundStyle(sub.status == "done" ? FocusTheme.textMuted : FocusTheme.text)
                            .lineLimit(1)
                            .frame(maxWidth: .infinity, alignment: .leading)

                        Button {
                            Task { await service.deleteTask(task: sub) }
                        } label: {
                            Image(systemName: "xmark")
                                .font(.system(size: 9, weight: .semibold))
                                .foregroundStyle(FocusTheme.textMuted)
                                .frame(width: 20, height: 20)
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("Remove subtask")
                    }
                }

                HStack(spacing: 6) {
                    TextField("Add a subtask", text: $newSubtaskTitle)
                        .textFieldStyle(.roundedBorder)
                        .onSubmit { addSubtask() }
                    Button("Add") { addSubtask() }
                        .buttonStyle(.bordered)
                        .controlSize(.small)
                        .disabled(newSubtaskTitle.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
            }
        }
    }

    private func syncFieldsFromTask() {
        guard let task else { return }
        title = task.title
        notes = task.notes
        repeatRule = task.repeatRule
        durationSec = service.durationSec(for: task.id)
    }

    private func addSubtask() {
        let trimmed = newSubtaskTitle.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        newSubtaskTitle = ""
        Task { await service.quickAddSubtask(parentId: taskId, title: trimmed) }
    }

    private func saveChanges(silent: Bool) async {
        let trimmed = title.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        await service.updateTaskFields(id: taskId, title: trimmed, notes: notes, repeatRule: repeatRule)
        service.setDurationSec(durationSec, for: taskId)
        if !silent { onToast("Saved changes.") }
    }
}
