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
    @State private var newSubtaskTitle: String = ""

    @State private var showingDatePopover = false
    @State private var draftDate: Date = Date()

    @State private var showingTimePopover = false
    @State private var draftTime: Date = TaskScheduleFormat.dateFromMinutes(9 * 60)

    @State private var showingDurationPopover = false
    @State private var customDurationText: String = ""

    @State private var showingReminderPopover = false
    @State private var draftReminderEnabled: Bool = false
    @State private var draftReminderOffset: Int = 0
    @State private var draftReminderTime: Date = TaskScheduleFormat.dateFromMinutes(TaskScheduleFormat.defaultReminderTimeMin)

    @State private var showingCustomRepeatSheet = false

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
                    scheduleCard(for: task)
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
        .sheet(isPresented: $showingCustomRepeatSheet) {
            if let task {
                CustomRepeatSheet(
                    initialInterval: task.repeatInterval,
                    initialUnit: task.repeatUnit,
                    initialWeekdays: task.repeatWeekdays,
                    onSave: { interval, unit, weekdays in
                        Task {
                            await service.setTaskRepeat(
                                taskId: task.id,
                                repeatRule: "custom",
                                repeatInterval: interval,
                                repeatUnit: unit,
                                repeatWeekdays: weekdays
                            )
                            onToast("Repeat updated.")
                        }
                    }
                )
            }
        }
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
        let effectiveDurationSec = service.durationSec(for: task.id)
        return VStack(alignment: .leading, spacing: 8) {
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
                get: { effectiveDurationSec },
                set: { sec in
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
                    service.startTimer(taskId: task.id, mode: .pomodoro, totalSeconds: effectiveDurationSec)
                    if closeOnStartFocus {
                        onClose()
                    }
                }
            } label: {
                Text("Start \(effectiveDurationSec / 60)m focus")
                    .frame(maxWidth: .infinity)
            }
            .buttonStyle(.borderedProminent)
            .disabled(task.status == "done")
        }
        .padding(12)
        .focusCard()
    }

    private func scheduleCard(for task: TaskModel) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("SCHEDULE")
                .font(.system(size: 10, weight: .semibold))
                .tracking(0.6)
                .foregroundStyle(FocusTheme.textMuted)

            if let snoozeDate = TaskScheduleFormat.activeSnoozeDate(for: task) {
                HStack(spacing: 8) {
                    Image(systemName: "bell.slash.fill")
                        .font(.system(size: 11))
                        .foregroundStyle(FocusTheme.pauseAccent)
                    Text("Snoozed until \(TaskScheduleFormat.snoozeDisplayLabel(snoozeDate))")
                        .font(.system(size: 11.5, weight: .medium))
                        .foregroundStyle(FocusTheme.text)
                        .lineLimit(1)
                    Spacer(minLength: 4)
                    Button("Clear") {
                        Task {
                            await service.snoozeTask(taskId: task.id, until: nil)
                            onToast("Snooze cleared.")
                        }
                    }
                    .buttonStyle(.bordered)
                    .controlSize(.mini)
                }
                .padding(.horizontal, 9)
                .padding(.vertical, 6)
                .background(
                    RoundedRectangle(cornerRadius: 6, style: .continuous)
                        .fill(FocusTheme.pauseSoft)
                )
            }

            scheduleDateRow(for: task)
            scheduleTimeRow(for: task)
            scheduleDurationRow(for: task)
            scheduleReminderRow(for: task)
            scheduleRepeatRow(for: task)
        }
        .padding(12)
        .focusCard()
    }

    private func scheduleRowContainer<Content: View>(
        icon: String,
        label: String,
        @ViewBuilder trailing: () -> Content
    ) -> some View {
        HStack(spacing: 8) {
            HStack(spacing: 5) {
                Image(systemName: icon)
                    .font(.system(size: 11))
                    .foregroundStyle(FocusTheme.textMuted)
                    .frame(width: 14)
                Text(label)
                    .font(.system(size: 11.5, weight: .medium))
                    .foregroundStyle(FocusTheme.textMuted)
            }
            Spacer(minLength: 6)
            trailing()
        }
    }

    private func schedulePillButton(
        title: String,
        isActive: Bool,
        monospaced: Bool = false,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            Text(title)
                .font(.system(size: 11, weight: .medium, design: monospaced ? .monospaced : .default))
                .foregroundStyle(isActive ? FocusTheme.onPrimaryContainer : FocusTheme.textMuted)
                .padding(.horizontal, 8)
                .padding(.vertical, 4)
                .background(
                    RoundedRectangle(cornerRadius: 6, style: .continuous)
                        .fill(isActive ? FocusTheme.primaryContainer : FocusTheme.surfaceSubtle)
                )
        }
        .buttonStyle(.plain)
    }

    private func clearChipButton(help: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: "xmark")
                .font(.system(size: 9, weight: .semibold))
                .foregroundStyle(FocusTheme.textMuted)
                .frame(width: 20, height: 20)
                .background(
                    RoundedRectangle(cornerRadius: 5, style: .continuous)
                        .fill(FocusTheme.surfaceSubtle)
                )
        }
        .buttonStyle(.plain)
        .help(help)
        .accessibilityLabel(help)
    }

    private func scheduleDateRow(for task: TaskModel) -> some View {
        let label: String
        if let date = task.scheduledDate {
            if Calendar.current.isDateInToday(date) {
                label = "Today"
            } else if Calendar.current.isDateInTomorrow(date) {
                label = "Tomorrow"
            } else if Calendar.current.isDate(date, equalTo: Date(), toGranularity: .year) {
                label = date.formatted(.dateTime.month(.abbreviated).day())
            } else {
                label = date.formatted(.dateTime.month(.abbreviated).day().year())
            }
        } else {
            label = "Add date"
        }

        return scheduleRowContainer(icon: "calendar", label: "Date") {
            HStack(spacing: 4) {
                schedulePillButton(title: label, isActive: task.scheduledDate != nil) {
                    draftDate = task.scheduledDate ?? Date()
                    showingDatePopover = true
                }
                .popover(isPresented: $showingDatePopover, arrowEdge: .leading) {
                    VStack(alignment: .leading, spacing: 10) {
                        HStack(spacing: 6) {
                            Button("Today") {
                                showingDatePopover = false
                                Task {
                                    await service.setTaskSchedule(
                                        taskId: task.id,
                                        scheduledDate: Date(),
                                        scheduledTimeMin: task.scheduledTimeMin,
                                        durationMin: task.durationMin
                                    )
                                }
                            }
                            Button("Tomorrow") {
                                showingDatePopover = false
                                let tomorrow = Calendar.current.date(byAdding: .day, value: 1, to: Date()) ?? Date()
                                Task {
                                    await service.setTaskSchedule(
                                        taskId: task.id,
                                        scheduledDate: tomorrow,
                                        scheduledTimeMin: task.scheduledTimeMin,
                                        durationMin: task.durationMin
                                    )
                                }
                            }
                            Button("Next Week") {
                                showingDatePopover = false
                                let nextWeek = Calendar.current.date(byAdding: .day, value: 7, to: Date()) ?? Date()
                                Task {
                                    await service.setTaskSchedule(
                                        taskId: task.id,
                                        scheduledDate: nextWeek,
                                        scheduledTimeMin: task.scheduledTimeMin,
                                        durationMin: task.durationMin
                                    )
                                }
                            }
                        }
                        .buttonStyle(.bordered)
                        .controlSize(.small)

                        DatePicker(
                            "Scheduled date",
                            selection: $draftDate,
                            displayedComponents: .date
                        )
                        .datePickerStyle(.graphical)
                        .labelsHidden()

                        HStack {
                            if task.scheduledDate != nil {
                                Button("Clear") {
                                    showingDatePopover = false
                                    Task {
                                        await service.setTaskSchedule(
                                            taskId: task.id,
                                            scheduledDate: nil,
                                            scheduledTimeMin: task.scheduledTimeMin,
                                            durationMin: task.durationMin
                                        )
                                    }
                                }
                                .buttonStyle(.bordered)
                            }
                            Spacer()
                            Button("Apply") {
                                showingDatePopover = false
                                let chosen = draftDate
                                Task {
                                    await service.setTaskSchedule(
                                        taskId: task.id,
                                        scheduledDate: chosen,
                                        scheduledTimeMin: task.scheduledTimeMin,
                                        durationMin: task.durationMin
                                    )
                                }
                            }
                            .buttonStyle(.borderedProminent)
                        }
                        .controlSize(.small)
                    }
                    .padding(12)
                    .frame(width: 280)
                }

                if task.scheduledDate != nil {
                    clearChipButton(help: "Clear date") {
                        Task {
                            await service.setTaskSchedule(
                                taskId: task.id,
                                scheduledDate: nil,
                                scheduledTimeMin: task.scheduledTimeMin,
                                durationMin: task.durationMin
                            )
                        }
                    }
                }
            }
        }
    }

    private func scheduleTimeRow(for task: TaskModel) -> some View {
        let label = task.scheduledTimeMin.map { TaskScheduleFormat.timeString(minutes: $0) } ?? "Add time"
        return scheduleRowContainer(icon: "clock", label: "Time") {
            HStack(spacing: 4) {
                schedulePillButton(
                    title: label,
                    isActive: task.scheduledTimeMin != nil,
                    monospaced: task.scheduledTimeMin != nil
                ) {
                    draftTime = TaskScheduleFormat.dateFromMinutes(task.scheduledTimeMin ?? 9 * 60)
                    showingTimePopover = true
                }
                .popover(isPresented: $showingTimePopover, arrowEdge: .leading) {
                    VStack(alignment: .leading, spacing: 10) {
                        HStack(spacing: 6) {
                            ForEach([9, 12, 14, 17], id: \.self) { hour in
                                let mins = hour * 60
                                Button(TaskScheduleFormat.timeString(minutes: mins)) {
                                    showingTimePopover = false
                                    Task {
                                        await service.setTaskSchedule(
                                            taskId: task.id,
                                            scheduledDate: task.scheduledDate,
                                            scheduledTimeMin: mins,
                                            durationMin: task.durationMin
                                        )
                                    }
                                }
                            }
                        }
                        .buttonStyle(.bordered)
                        .controlSize(.small)

                        HStack {
                            Text("Start time")
                                .font(.system(size: 11.5))
                                .foregroundStyle(FocusTheme.textMuted)
                            Spacer()
                            DatePicker(
                                "Start time",
                                selection: $draftTime,
                                displayedComponents: .hourAndMinute
                            )
                            .labelsHidden()
                        }

                        HStack {
                            if task.scheduledTimeMin != nil {
                                Button("Clear") {
                                    showingTimePopover = false
                                    Task {
                                        await service.setTaskSchedule(
                                            taskId: task.id,
                                            scheduledDate: task.scheduledDate,
                                            scheduledTimeMin: nil,
                                            durationMin: task.durationMin
                                        )
                                    }
                                }
                                .buttonStyle(.bordered)
                            }
                            Spacer()
                            Button("Apply") {
                                showingTimePopover = false
                                let mins = TaskScheduleFormat.minutesFromDate(draftTime)
                                Task {
                                    await service.setTaskSchedule(
                                        taskId: task.id,
                                        scheduledDate: task.scheduledDate,
                                        scheduledTimeMin: mins,
                                        durationMin: task.durationMin
                                    )
                                }
                            }
                            .buttonStyle(.borderedProminent)
                        }
                        .controlSize(.small)
                    }
                    .padding(12)
                    .frame(width: 240)
                }

                if task.scheduledTimeMin != nil {
                    clearChipButton(help: "Clear time") {
                        Task {
                            await service.setTaskSchedule(
                                taskId: task.id,
                                scheduledDate: task.scheduledDate,
                                scheduledTimeMin: nil,
                                durationMin: task.durationMin
                            )
                        }
                    }
                }
            }
        }
    }

    private func scheduleDurationRow(for task: TaskModel) -> some View {
        let label = task.durationMin.map { TaskScheduleFormat.durationString(minutes: $0) } ?? "Add duration"
        return scheduleRowContainer(icon: "hourglass", label: "Duration") {
            HStack(spacing: 4) {
                schedulePillButton(
                    title: label,
                    isActive: task.durationMin != nil,
                    monospaced: task.durationMin != nil
                ) {
                    customDurationText = task.durationMin.map(String.init) ?? ""
                    showingDurationPopover = true
                }
                .popover(isPresented: $showingDurationPopover, arrowEdge: .leading) {
                    VStack(alignment: .leading, spacing: 10) {
                        Text("Planned duration")
                            .font(.system(size: 11.5, weight: .semibold))
                            .foregroundStyle(FocusTheme.text)

                        LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 6), count: 3), spacing: 6) {
                            ForEach(TaskScheduleFormat.durationPresets, id: \.self) { mins in
                                Button {
                                    showingDurationPopover = false
                                    Task {
                                        await service.setTaskSchedule(
                                            taskId: task.id,
                                            scheduledDate: task.scheduledDate,
                                            scheduledTimeMin: task.scheduledTimeMin,
                                            durationMin: mins
                                        )
                                    }
                                } label: {
                                    Text("\(mins)m")
                                        .frame(maxWidth: .infinity)
                                }
                                .buttonStyle(.bordered)
                                .tint(task.durationMin == mins ? FocusTheme.primary : nil)
                                .controlSize(.small)
                            }
                        }

                        HStack(spacing: 6) {
                            TextField("Custom min", text: $customDurationText)
                                .textFieldStyle(.roundedBorder)
                                .frame(width: 96)
                            Button("Set") {
                                guard let parsed = Int(customDurationText.trimmingCharacters(in: .whitespacesAndNewlines)),
                                      parsed > 0 else { return }
                                let clamped = max(1, min(1440, parsed))
                                showingDurationPopover = false
                                Task {
                                    await service.setTaskSchedule(
                                        taskId: task.id,
                                        scheduledDate: task.scheduledDate,
                                        scheduledTimeMin: task.scheduledTimeMin,
                                        durationMin: clamped
                                    )
                                }
                            }
                            .buttonStyle(.borderedProminent)
                            .controlSize(.small)
                            .disabled(Int(customDurationText.trimmingCharacters(in: .whitespacesAndNewlines)).map { $0 <= 0 } ?? true)

                            Spacer()

                            if task.durationMin != nil {
                                Button("Clear") {
                                    showingDurationPopover = false
                                    Task {
                                        await service.setTaskSchedule(
                                            taskId: task.id,
                                            scheduledDate: task.scheduledDate,
                                            scheduledTimeMin: task.scheduledTimeMin,
                                            durationMin: nil
                                        )
                                    }
                                }
                                .buttonStyle(.bordered)
                                .controlSize(.small)
                            }
                        }
                    }
                    .padding(12)
                    .frame(width: 240)
                }

                if task.durationMin != nil {
                    clearChipButton(help: "Clear duration") {
                        Task {
                            await service.setTaskSchedule(
                                taskId: task.id,
                                scheduledDate: task.scheduledDate,
                                scheduledTimeMin: task.scheduledTimeMin,
                                durationMin: nil
                            )
                        }
                    }
                }
            }
        }
    }

    private func scheduleReminderRow(for task: TaskModel) -> some View {
        let isActive = TaskScheduleFormat.isReminderActive(for: task)
        return scheduleRowContainer(icon: isActive ? "bell.fill" : "bell", label: "Reminder") {
            if task.scheduledDate == nil {
                HStack(spacing: 4) {
                    Text("Add a date first.")
                        .font(.system(size: 11))
                        .foregroundStyle(FocusTheme.textMuted)
                    if task.reminderEnabled && task.reminderTimeMin != nil {
                        clearChipButton(help: "Clear reminder") {
                            Task {
                                await service.setTaskReminder(
                                    taskId: task.id,
                                    enabled: false,
                                    reminderTimeMin: nil,
                                    reminderOffsetMin: 0
                                )
                            }
                        }
                    }
                }
            } else {
                let label: String = isActive
                    ? "\(TaskScheduleFormat.reminderOffsetShortLabel(task.reminderOffsetMin)) · \(TaskScheduleFormat.timeString(minutes: task.reminderTimeMin ?? TaskScheduleFormat.defaultReminderTimeMin))"
                    : "None"

                HStack(spacing: 4) {
                    schedulePillButton(title: label, isActive: isActive) {
                        draftReminderEnabled = isActive
                        draftReminderOffset = task.reminderOffsetMin
                        draftReminderTime = TaskScheduleFormat.dateFromMinutes(
                            task.reminderTimeMin ?? TaskScheduleFormat.defaultReminderTimeMin
                        )
                        showingReminderPopover = true
                    }
                    .popover(isPresented: $showingReminderPopover, arrowEdge: .leading) {
                        VStack(alignment: .leading, spacing: 8) {
                            Text("Reminder")
                                .font(.system(size: 11.5, weight: .semibold))
                                .foregroundStyle(FocusTheme.text)

                            VStack(spacing: 3) {
                                Button {
                                    draftReminderEnabled = false
                                    showingReminderPopover = false
                                    Task {
                                        await service.setTaskReminder(
                                            taskId: task.id,
                                            enabled: false,
                                            reminderTimeMin: nil,
                                            reminderOffsetMin: 0
                                        )
                                    }
                                } label: {
                                    HStack {
                                        Text("None")
                                        Spacer()
                                        if !draftReminderEnabled {
                                            Image(systemName: "checkmark")
                                                .font(.system(size: 10, weight: .semibold))
                                        }
                                    }
                                    .padding(.horizontal, 8)
                                    .padding(.vertical, 5)
                                    .background(
                                        RoundedRectangle(cornerRadius: 5, style: .continuous)
                                            .fill(!draftReminderEnabled ? FocusTheme.primaryContainer : Color.clear)
                                    )
                                }
                                .buttonStyle(.plain)

                                ForEach(TaskScheduleFormat.reminderOffsetOptions, id: \.minutes) { option in
                                    let selected = draftReminderEnabled && draftReminderOffset == option.minutes
                                    Button {
                                        draftReminderEnabled = true
                                        draftReminderOffset = option.minutes
                                    } label: {
                                        HStack {
                                            Text(option.label)
                                            Spacer()
                                            if selected {
                                                Image(systemName: "checkmark")
                                                    .font(.system(size: 10, weight: .semibold))
                                            }
                                        }
                                        .padding(.horizontal, 8)
                                        .padding(.vertical, 5)
                                        .background(
                                            RoundedRectangle(cornerRadius: 5, style: .continuous)
                                                .fill(selected ? FocusTheme.primaryContainer : Color.clear)
                                        )
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                            .font(.system(size: 11.5))

                            Divider()

                            HStack {
                                Text("Time")
                                    .font(.system(size: 11.5))
                                    .foregroundStyle(FocusTheme.textMuted)
                                Spacer()
                                DatePicker(
                                    "Reminder time",
                                    selection: $draftReminderTime,
                                    displayedComponents: .hourAndMinute
                                )
                                .labelsHidden()
                            }

                            HStack {
                                if isActive {
                                    Button("Clear") {
                                        showingReminderPopover = false
                                        Task {
                                            await service.setTaskReminder(
                                                taskId: task.id,
                                                enabled: false,
                                                reminderTimeMin: nil,
                                                reminderOffsetMin: 0
                                            )
                                        }
                                    }
                                    .buttonStyle(.bordered)
                                }
                                Spacer()
                                Button("Save") {
                                    showingReminderPopover = false
                                    let timeMin = TaskScheduleFormat.minutesFromDate(draftReminderTime)
                                    let offsetMin = draftReminderEnabled ? draftReminderOffset : 0
                                    Task {
                                        await service.setTaskReminder(
                                            taskId: task.id,
                                            enabled: true,
                                            reminderTimeMin: timeMin,
                                            reminderOffsetMin: offsetMin
                                        )
                                    }
                                }
                                .buttonStyle(.borderedProminent)
                            }
                            .controlSize(.small)
                        }
                        .padding(12)
                        .frame(width: 220)
                    }

                    if isActive {
                        clearChipButton(help: "Clear reminder") {
                            Task {
                                await service.setTaskReminder(
                                    taskId: task.id,
                                    enabled: false,
                                    reminderTimeMin: nil,
                                    reminderOffsetMin: 0
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    private func scheduleRepeatRow(for task: TaskModel) -> some View {
        let isRepeating = task.repeatRule != "none"
        let standardOptions: [(rule: String, label: String)] = [
            ("none", "None"),
            ("daily", "Daily"),
            ("weekly", "Weekly"),
            ("monthly", "Monthly"),
            ("yearly", "Yearly"),
            ("weekdays", "Every Weekday")
        ]

        return scheduleRowContainer(icon: "repeat", label: "Repeat") {
            HStack(spacing: 4) {
                Menu {
                    ForEach(standardOptions, id: \.rule) { item in
                        Button {
                            Task {
                                await service.setTaskRepeat(
                                    taskId: task.id,
                                    repeatRule: item.rule,
                                    repeatInterval: task.repeatInterval,
                                    repeatUnit: task.repeatUnit,
                                    repeatWeekdays: task.repeatWeekdays
                                )
                            }
                        } label: {
                            if task.repeatRule == item.rule {
                                Label(item.label, systemImage: "checkmark")
                            } else {
                                Text(item.label)
                            }
                        }
                    }
                    Divider()
                    Button {
                        showingCustomRepeatSheet = true
                    } label: {
                        if task.repeatRule == "custom" {
                            Label("Custom…", systemImage: "checkmark")
                        } else {
                            Text("Custom…")
                        }
                    }
                } label: {
                    HStack(spacing: 4) {
                        Text(RepeatChip.inspectorLabel(for: task))
                            .font(.system(size: 11, weight: .medium))
                            .lineLimit(1)
                        Image(systemName: "chevron.down")
                            .font(.system(size: 8, weight: .semibold))
                    }
                    .foregroundStyle(isRepeating ? FocusTheme.onPrimaryContainer : FocusTheme.textMuted)
                    .padding(.horizontal, 8)
                    .padding(.vertical, 4)
                    .background(
                        RoundedRectangle(cornerRadius: 6, style: .continuous)
                            .fill(isRepeating ? FocusTheme.primaryContainer : FocusTheme.surfaceSubtle)
                    )
                }
                .menuStyle(.borderlessButton)
                .menuIndicator(.hidden)
                .fixedSize()

                if task.repeatRule == "custom" {
                    Button {
                        showingCustomRepeatSheet = true
                    } label: {
                        Image(systemName: "slider.horizontal.3")
                            .font(.system(size: 9.5, weight: .semibold))
                            .foregroundStyle(FocusTheme.textMuted)
                            .frame(width: 20, height: 20)
                            .background(
                                RoundedRectangle(cornerRadius: 5, style: .continuous)
                                    .fill(FocusTheme.surfaceSubtle)
                            )
                    }
                    .buttonStyle(.plain)
                    .help("Edit custom repeat")
                    .accessibilityLabel("Edit custom repeat")
                }

                if isRepeating {
                    clearChipButton(help: "Clear repeat") {
                        Task {
                            await service.setTaskRepeat(
                                taskId: task.id,
                                repeatRule: "none",
                                repeatInterval: task.repeatInterval,
                                repeatUnit: task.repeatUnit,
                                repeatWeekdays: task.repeatWeekdays
                            )
                        }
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
    }

    private func addSubtask() {
        let trimmed = newSubtaskTitle.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        newSubtaskTitle = ""
        Task { await service.quickAddSubtask(parentId: taskId, title: trimmed) }
    }

    private func saveChanges(silent: Bool) async {
        let trimmed = title.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty, let task else { return }
        await service.updateTaskFields(id: taskId, title: trimmed, notes: notes, repeatRule: task.repeatRule)
        if !silent { onToast("Saved changes.") }
    }
}

/// Custom recurrence sheet allowing interval 1–99, unit Day/Week/Month/Year,
/// and Mon–Sun weekday chips for weekly rules.
private struct CustomRepeatSheet: View {
    @Environment(\.dismiss) private var dismiss

    let onSave: (Int, String, String) -> Void

    @State private var interval: Int
    @State private var unit: String
    @State private var selectedWeekdays: Set<Int>

    init(
        initialInterval: Int,
        initialUnit: String,
        initialWeekdays: String,
        onSave: @escaping (Int, String, String) -> Void
    ) {
        let clamped = max(1, min(99, initialInterval))
        let validUnit = ["day", "week", "month", "year"].contains(initialUnit) ? initialUnit : "day"
        _interval = State(initialValue: clamped)
        _unit = State(initialValue: validUnit)
        _selectedWeekdays = State(initialValue: TaskScheduleFormat.parseWeekdays(initialWeekdays))
        self.onSave = onSave
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            Text("Custom Repeat")
                .font(.system(size: 15, weight: .semibold))
                .foregroundStyle(FocusTheme.text)

            HStack {
                Text("Every")
                    .font(.system(size: 12.5, weight: .medium))
                    .foregroundStyle(FocusTheme.text)
                Spacer()
                Stepper(value: $interval, in: 1...99) {
                    Text("\(interval)")
                        .font(.system(size: 12.5, weight: .semibold, design: .monospaced))
                        .monospacedDigit()
                        .frame(minWidth: 28, alignment: .trailing)
                }
            }

            Picker("Unit", selection: $unit) {
                Text("Day").tag("day")
                Text("Week").tag("week")
                Text("Month").tag("month")
                Text("Year").tag("year")
            }
            .pickerStyle(.segmented)
            .labelsHidden()

            if unit == "week" {
                VStack(alignment: .leading, spacing: 6) {
                    Text("On days")
                        .font(.system(size: 11, weight: .semibold))
                        .foregroundStyle(FocusTheme.textMuted)
                    HStack(spacing: 4) {
                        ForEach(TaskScheduleFormat.isoWeekdays, id: \.id) { day in
                            let isSelected = selectedWeekdays.contains(day.id)
                            Button {
                                if isSelected {
                                    selectedWeekdays.remove(day.id)
                                } else {
                                    selectedWeekdays.insert(day.id)
                                }
                            } label: {
                                Text(day.short)
                                    .font(.system(size: 10.5, weight: .medium))
                                    .foregroundStyle(isSelected ? FocusTheme.onPrimaryContainer : FocusTheme.textMuted)
                                    .frame(maxWidth: .infinity)
                                    .padding(.vertical, 5)
                                    .background(
                                        RoundedRectangle(cornerRadius: 6, style: .continuous)
                                            .fill(isSelected ? FocusTheme.primaryContainer : FocusTheme.surfaceSubtle)
                                    )
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    Text("Leave empty to repeat on the same weekday.")
                        .font(.system(size: 10.5))
                        .foregroundStyle(FocusTheme.textMuted)
                }
            }

            Text(
                RepeatChip.customSummary(
                    interval: interval,
                    unit: unit,
                    weekdays: unit == "week" ? TaskScheduleFormat.serializeWeekdays(selectedWeekdays) : ""
                )
            )
            .font(.system(size: 11.5))
            .foregroundStyle(FocusTheme.textMuted)

            HStack {
                Button("Cancel") { dismiss() }
                    .buttonStyle(.bordered)
                    .keyboardShortcut(.cancelAction)
                Spacer()
                Button("Save") {
                    let weekdays = unit == "week" ? TaskScheduleFormat.serializeWeekdays(selectedWeekdays) : ""
                    onSave(max(1, min(99, interval)), unit, weekdays)
                    dismiss()
                }
                .buttonStyle(.borderedProminent)
                .keyboardShortcut(.defaultAction)
            }
        }
        .padding(18)
        .frame(width: 340)
    }
}
