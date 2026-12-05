import AppKit
import SwiftUI

/// The 360 pt menu-bar popover.
///
/// v2 keeps one vertical rhythm on every platform: header, hero timer card,
/// inline quick add, `Today | All`, hairline task list, honest footer. The
/// popover is the whole product on macOS — no separate main window.
struct MenuBarView: View {
    @EnvironmentObject var service: FocusCoreService
    @EnvironmentObject var coordinator: PopoverCoordinator

    var focusQuickAddOnAppear: Bool = false

    @State private var quickAddTitle = ""
    @State private var quickAddRepeat = "none"
    @State private var scope: TaskScope = .today
    @State private var selectedTaskId: UUID?
    @State private var pendingDelete: TaskModel?
    @State private var showingSettings = false
    @State private var tick = Timer.publish(every: 1, on: .main, in: .common).autoconnect()
    @State private var displaySeconds: Int = 0
    @FocusState private var quickAddFocused: Bool

    private enum TaskScope: String, CaseIterable, Identifiable {
        case today = "Today"
        case all = "All"
        var id: String { rawValue }
    }

    private var activeTask: TaskModel? {
        guard let id = service.timerState.taskId else { return nil }
        return service.tasks.first { $0.id == id }
    }

    private var selectedTask: TaskModel? {
        guard let id = selectedTaskId else { return nil }
        return visibleTasks.first { $0.id == id && $0.status != "done" }
    }

    private var startTarget: TaskModel? {
        if let activeTask, activeTask.status != "done" { return activeTask }
        if let selectedTask { return selectedTask }
        return visibleTasks.first { $0.status != "done" }
    }

    private var isRunning: Bool { service.timerState.kind == .running }
    private var isPaused: Bool { service.timerState.kind == .paused }
    private var isIdle: Bool { service.timerState.kind == .idle }
    private var isStarting: Bool { service.timerState.kind == .starting }
    private var isBreak: Bool { service.timerState.phase == "break" && !isIdle }

    private var shownSeconds: Int {
        if isStarting { return service.timerState.startingSec }
        if isIdle && service.timerState.remainingSec == 0 { return 25 * 60 }
        return displaySeconds
    }

    private var progress: Double {
        guard !isIdle else { return 0 }
        let total = service.timerState.remainingSec + service.timerState.elapsedSec
        guard total > 0 else { return 0 }
        return min(max(Double(service.timerState.elapsedSec) / Double(total), 0), 1)
    }

    private var visibleTasks: [TaskModel] {
        let filtered: [TaskModel]
        switch scope {
        case .today:
            let cal = Calendar.current
            filtered = service.tasks.filter {
                guard $0.deletedAt == nil else { return false }
                guard let date = $0.scheduledDate else { return true }
                return cal.isDateInToday(date)
            }
        case .all:
            filtered = service.tasks.filter { $0.deletedAt == nil }
        }
        return filtered.sorted { lhs, rhs in
            let lhsDone = lhs.status == "done"
            let rhsDone = rhs.status == "done"
            if lhsDone != rhsDone { return !lhsDone }
            return (lhs.sortOrder, lhs.title) < (rhs.sortOrder, rhs.title)
        }
    }

    private var openCount: Int { visibleTasks.filter { $0.status != "done" }.count }

    var body: some View {
        VStack(spacing: 0) {
            header
            Rectangle()
                .fill(FocusTheme.outline)
                .frame(height: 1)

            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    timerCard
                    quickAddSection
                    taskSection
                }
                .padding(.horizontal, 14)
                .padding(.vertical, 14)
            }
            .scrollIndicators(.never)
            .frame(height: contentHeight)

            Rectangle()
                .fill(FocusTheme.outline)
                .frame(height: 1)
            footer
        }
        .frame(width: 360)
        .background(FocusTheme.bg)
        .onExitCommand {
            if isStarting { service.stopTimer() }
        }
        .sheet(isPresented: $showingSettings) {
            SyncSettingsView()
                .environmentObject(service)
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
                    Task { await service.deleteTask(task: task) }
                }
                pendingDelete = nil
            }
        } message: {
            Text(pendingDelete.map {
                "Delete “\($0.title)”? This cannot be undone."
            } ?? "")
        }
        .onAppear {
            displaySeconds = service.timerState.remainingSec
            Task { await service.refreshTasks() }
            if focusQuickAddOnAppear {
                quickAddFocused = true
            }
        }
        .onReceive(tick) { _ in
            if isRunning {
                displaySeconds = max(0, displaySeconds - 1)
            } else {
                displaySeconds = service.timerState.remainingSec
            }
        }
        .onChange(of: service.timerState.remainingSec) { newValue in
            displaySeconds = newValue
        }
    }

    /// Grow with the list up to a cap, then let the single outer scroll view
    /// handle the overflow. Nested scroll views collapse inside popovers.
    private var contentHeight: CGFloat {
        let rows = visibleTasks.count
        let listHeight = visibleTasks.isEmpty ? 86 : CGFloat(min(rows, 5)) * 47
        return min(550, 300 + listHeight)
    }

    // MARK: Header

    private var header: some View {
        HStack(spacing: 9) {
            FocusMark(size: 24)
            VStack(alignment: .leading, spacing: 0) {
                Text("FocusCore")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(FocusTheme.text)
                Text(Date.now.formatted(
                    .dateTime.weekday(.abbreviated).month(.abbreviated).day()
                ))
                    .font(.system(size: 10.5))
                    .foregroundStyle(FocusTheme.textMuted)
            }
            Spacer(minLength: 6)
            syncChip
            Button {
                showingSettings = true
            } label: {
                Image(systemName: "gearshape")
                    .font(.system(size: 12.5, weight: .medium))
                    .foregroundStyle(FocusTheme.textMuted)
                    .frame(width: 26, height: 26)
                    .background(
                        RoundedRectangle(cornerRadius: FocusTheme.buttonRadius, style: .continuous)
                            .fill(FocusTheme.surfaceSubtle)
                    )
            }
            .buttonStyle(.plain)
            .help("Sync settings")
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 10)
    }

    private var syncChip: some View {
        Button {
            showingSettings = true
        } label: {
            HStack(spacing: 4) {
                Circle()
                    .fill(syncColor)
                    .frame(width: 6, height: 6)
                Text(syncLabel)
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
        }
        .buttonStyle(.plain)
        .help(syncHelp)
    }

    // MARK: Timer card

    private var timerCard: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 6) {
                BreathingDot(color: statusColor, breathing: isRunning)
                Text(statusLabel)
                    .font(.system(size: 10, weight: .semibold))
                    .tracking(0.7)
                    .foregroundStyle(statusColor)
                Spacer(minLength: 6)
                breakChips
            }

            Text(activeTitle)
                .font(.system(size: 13, weight: .medium))
                .foregroundStyle(FocusTheme.textMuted)
                .lineLimit(1)
                .truncationMode(.middle)

            if isStarting {
                HStack(spacing: 11) {
                    GetReadyRing(seconds: shownSeconds)
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Start working in a moment.")
                            .font(.system(size: 13, weight: .medium))
                            .foregroundStyle(FocusTheme.text)
                        Text("The timer begins when the ring reaches zero.")
                            .font(.system(size: 10.5))
                            .foregroundStyle(FocusTheme.textMuted)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                    Spacer(minLength: 0)
                }
                .frame(minHeight: 46)
            } else {
                Text(isStarting ? "\(shownSeconds)" : formatted(seconds: shownSeconds))
                    .font(.system(size: 36, weight: .bold, design: .monospaced))
                    .tracking(-0.8)
                    .monospacedDigit()
                    .foregroundStyle(isIdle ? FocusTheme.textMuted : FocusTheme.text)
                    .lineLimit(1)
            }

            controls

            GeometryReader { geo in
                ZStack(alignment: .leading) {
                    Capsule()
                        .fill(FocusTheme.surfaceSubtle)
                    Capsule()
                        .fill(progressColor)
                        .frame(width: max(0, geo.size.width * progress))
                }
            }
            .frame(height: 3)
            .accessibilityHidden(true)
        }
        .padding(12)
        .background(
            RoundedRectangle(cornerRadius: FocusTheme.cardRadius, style: .continuous)
                .fill(FocusTheme.surface)
        )
        .overlay(
            RoundedRectangle(cornerRadius: FocusTheme.cardRadius, style: .continuous)
                .strokeBorder(FocusTheme.outline, lineWidth: 1)
        )
    }

    private var controls: some View {
        HStack(spacing: 6) {
            if isStarting {
                Button("Cancel") { service.stopTimer() }
                    .buttonStyle(FocusSecondaryButtonStyle())
            } else if isIdle || isPaused {
                Button {
                    if isPaused {
                        service.resumeTimer()
                    } else {
                        service.startTimer(taskId: startTarget?.id, mode: .pomodoro)
                    }
                } label: {
                    Label(isPaused ? "Resume" : "Start", systemImage: "play.fill")
                }
                .buttonStyle(FocusPrimaryButtonStyle())
            }

            Button {
                service.pauseTimer()
            } label: {
                Label("Pause", systemImage: "pause.fill")
            }
            .buttonStyle(FocusSecondaryButtonStyle())
            .disabled(!isRunning)

            Button {
                service.stopTimer()
            } label: {
                Label("Stop", systemImage: "stop.fill")
            }
            .buttonStyle(FocusSecondaryButtonStyle())
            .disabled(isIdle)

            Spacer(minLength: 0)
        }
    }

    private var breakChips: some View {
        HStack(spacing: 2) {
            ForEach([0, 5 * 60, 10 * 60], id: \.self) { seconds in
                Button {
                    service.setBreakLength(seconds)
                } label: {
                    Text(seconds == 0 ? "Off" : "\(seconds / 60)m")
                        .font(.system(size: 10, weight: .medium))
                        .foregroundStyle(
                            service.breakLengthSec == seconds
                                ? FocusTheme.onPrimaryContainer
                                : FocusTheme.textMuted
                        )
                        .padding(.horizontal, 6)
                        .padding(.vertical, 2.5)
                        .background(
                            RoundedRectangle(cornerRadius: 5, style: .continuous)
                                .fill(
                                    service.breakLengthSec == seconds
                                        ? FocusTheme.primaryContainer
                                        : Color.clear
                                )
                        )
                }
                .buttonStyle(.plain)
                .disabled(isRunning || isStarting)
                .help(seconds == 0 ? "No breaks" : "\(seconds / 60)-minute break")
            }
        }
        .padding(2)
        .background(
            RoundedRectangle(cornerRadius: FocusTheme.buttonRadius, style: .continuous)
                .fill(FocusTheme.surfaceSubtle)
        )
        .opacity(isRunning || isStarting ? 0.6 : 1)
    }

    private var statusLabel: String {
        if isStarting { return "GET READY" }
        if isRunning && isBreak { return "BREAK" }
        if isRunning { return "FOCUSING" }
        if isPaused { return isBreak ? "BREAK PAUSED" : "PAUSED" }
        return "READY"
    }

    private var statusColor: Color {
        if isStarting { return FocusTheme.pauseAccent }
        if isRunning && isBreak { return FocusTheme.breakAccent }
        if isRunning { return FocusTheme.primary }
        if isPaused { return FocusTheme.pauseAccent }
        return FocusTheme.textMuted
    }

    private var progressColor: Color {
        if isStarting { return FocusTheme.pauseAccent }
        if isBreak { return FocusTheme.breakAccent }
        return FocusTheme.primary
    }

    private var activeTitle: String {
        if isBreak { return "Take a break" }
        if let activeTask { return activeTask.title }
        return isIdle ? "No active task" : "Focus session"
    }

    // MARK: Quick add

    private var quickAddSection: some View {
        HStack(spacing: 6) {
            Image(systemName: "plus")
                .font(.system(size: 10, weight: .semibold))
                .foregroundStyle(FocusTheme.primary)
            TextField("What do you want to focus on?", text: $quickAddTitle)
                .textFieldStyle(.plain)
                .font(.system(size: 12.5))
                .foregroundStyle(FocusTheme.text)
                .focused($quickAddFocused)
                .onSubmit { addTask() }
                .frame(maxWidth: .infinity, alignment: .leading)
            RepeatMenu(selected: $quickAddRepeat)
        }
        .padding(.leading, 9)
        .padding(.trailing, 5)
        .padding(.vertical, 5)
        .background(
            RoundedRectangle(cornerRadius: 8, style: .continuous)
                .fill(FocusTheme.surface)
        )
        .overlay(
            RoundedRectangle(cornerRadius: 8, style: .continuous)
                .strokeBorder(FocusTheme.outline, lineWidth: 1)
        )
    }

    private func addTask() {
        let title = quickAddTitle.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !title.isEmpty else { return }
        service.quickAdd(title: title, repeatRule: quickAddRepeat)
        quickAddTitle = ""
        quickAddRepeat = "none"
    }

    // MARK: Tasks

    private var taskSection: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                scopeControl
                Spacer()
                Text("\(openCount) open")
                    .font(.system(size: 10))
                    .foregroundStyle(FocusTheme.textMuted)
            }

            if visibleTasks.isEmpty {
                emptyState
            } else {
                taskList
            }
        }
    }

    private var scopeControl: some View {
        HStack(spacing: 2) {
            ForEach(TaskScope.allCases) { item in
                Button {
                    scope = item
                } label: {
                    Text(item.rawValue)
                        .font(.system(size: 11, weight: .medium))
                        .foregroundStyle(
                            scope == item ? FocusTheme.text : FocusTheme.textMuted
                        )
                        .padding(.horizontal, 10)
                        .padding(.vertical, 3.5)
                        .background(
                            RoundedRectangle(cornerRadius: FocusTheme.segmentRadius, style: .continuous)
                                .fill(scope == item ? FocusTheme.surface : Color.clear)
                        )
                }
                .buttonStyle(.plain)
            }
        }
        .padding(2)
        .background(
            RoundedRectangle(cornerRadius: FocusTheme.buttonRadius, style: .continuous)
                .fill(FocusTheme.surfaceSubtle)
        )
    }

    private var taskList: some View {
        let shown = Array(visibleTasks.enumerated())
        return VStack(spacing: 0) {
            ForEach(shown, id: \.element.id) { index, task in
                TaskRow(
                    task: task,
                    isActive: service.timerState.taskId == task.id,
                    isSelected: selectedTaskId == task.id,
                    onSelect: {
                        selectedTaskId = task.id
                    },
                    onFocus: {
                        selectedTaskId = task.id
                        service.startTimer(taskId: task.id, mode: .pomodoro)
                    },
                    onToggle: {
                        let done = task.status != "done"
                        Task { await service.setDone(task: task, done: done) }
                    },
                    onDelete: {
                        pendingDelete = task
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
        .background(
            RoundedRectangle(cornerRadius: FocusTheme.cardRadius, style: .continuous)
                .fill(FocusTheme.surface)
        )
        .clipShape(RoundedRectangle(cornerRadius: FocusTheme.cardRadius, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: FocusTheme.cardRadius, style: .continuous)
                .strokeBorder(FocusTheme.outline, lineWidth: 1)
        )
    }

    private var emptyState: some View {
        VStack(spacing: 5) {
            Image(systemName: scope == .today ? "sun.max" : "tray")
                .font(.system(size: 17, weight: .regular))
                .foregroundStyle(FocusTheme.textMuted.opacity(0.7))
            Text(scope == .today ? "Nothing scheduled for today." : "No tasks yet.")
                .font(.system(size: 12, weight: .medium))
                .foregroundStyle(FocusTheme.textMuted)
            Text(scope == .today && !service.tasks.isEmpty
                 ? "Switch to All to see your full list."
                 : "Type above to add a task.")
                .font(.system(size: 10.5))
                .foregroundStyle(FocusTheme.textMuted.opacity(0.8))
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 22)
        .background(
            RoundedRectangle(cornerRadius: FocusTheme.cardRadius, style: .continuous)
                .fill(FocusTheme.surface)
        )
        .overlay(
            RoundedRectangle(cornerRadius: FocusTheme.cardRadius, style: .continuous)
                .strokeBorder(FocusTheme.outline, lineWidth: 1)
        )
    }

    // MARK: Footer

    private var footer: some View {
        HStack(spacing: 6) {
            Circle()
                .fill(footerDot)
                .frame(width: 6, height: 6)
            Text(footerText)
                .font(.system(size: 10))
                .foregroundStyle(FocusTheme.textMuted)
                .lineLimit(1)
                .truncationMode(.tail)
            Spacer(minLength: 6)
            Button("Quit") { NSApp.terminate(nil) }
                .buttonStyle(.plain)
                .font(.system(size: 10, weight: .medium))
                .foregroundStyle(FocusTheme.textMuted)
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 8)
    }

    private var footerDot: Color {
        if service.errorMessage != nil { return FocusTheme.errorAccent }
        switch service.syncStatus {
        case .connected:    return FocusTheme.successAccent
        case .syncing:      return FocusTheme.pauseAccent
        case .error:        return FocusTheme.errorAccent
        case .disconnected: return FocusTheme.pauseAccent
        case .localOnly:    return FocusTheme.textMuted
        }
    }

    private var footerText: String {
        if let error = service.errorMessage { return error }
        switch service.syncStatus {
        case .connected:
            if let last = service.lastSyncAt {
                let relative = RelativeDateTimeFormatter()
                relative.unitsStyle = .short
                return "Synced " + relative.localizedString(for: last, relativeTo: Date())
            }
            return "Synced just now."
        case .syncing:
            return "Syncing…"
        case .error:
            return "Sync error · tasks stay local."
        case .disconnected:
            return "Sync configured · not synced yet."
        case .localOnly:
            return "Stored locally on this Mac."
        }
    }

    // MARK: Sync status

    private var syncColor: Color {
        switch service.syncStatus {
        case .connected:    return FocusTheme.successAccent
        case .syncing:      return FocusTheme.pauseAccent
        case .error:        return FocusTheme.errorAccent
        case .disconnected: return FocusTheme.textMuted
        case .localOnly:    return FocusTheme.textMuted
        }
    }

    private var syncLabel: String {
        switch service.syncStatus {
        case .connected:    return "Synced"
        case .syncing:      return "Syncing…"
        case .error:        return "Sync error"
        case .disconnected: return "Not synced"
        case .localOnly:    return "Local only"
        }
    }

    private var syncHelp: String {
        if let last = service.lastSyncAt {
            let relative = RelativeDateTimeFormatter()
            relative.unitsStyle = .short
            return "Last synced \(relative.localizedString(for: last, relativeTo: Date()))"
        }
        return service.isSyncConfigured
            ? "Configured but not synced yet. Click to sync."
            : "No server configured. Tasks stay on this Mac. Click to set up sync."
    }

    private func formatted(seconds: Int) -> String {
        let total = max(0, seconds)
        return String(format: "%02d:%02d", total / 60, total % 60)
    }
}

// MARK: - Task row

private struct TaskRow: View {
    let task: TaskModel
    let isActive: Bool
    let isSelected: Bool
    let onSelect: () -> Void
    let onFocus: () -> Void
    let onToggle: () -> Void
    let onDelete: () -> Void

    @State private var hovering = false

    private var isDone: Bool { task.status == "done" }
    private var showPlay: Bool { (hovering || isActive || isSelected) && !isDone }
    private var highlighted: Bool { isActive || isSelected }

    var body: some View {
        HStack(spacing: 8) {
            Button(action: onToggle) {
                FocusCheckbox(isDone: isDone)
            }
            .buttonStyle(.plain)
            .help(isDone ? "Mark as not done" : "Mark as done")

            VStack(alignment: .leading, spacing: 1) {
                Text(task.title)
                    .font(.system(size: 13, weight: .medium))
                    .lineLimit(1)
                    .truncationMode(.middle)
                    .strikethrough(isDone)
                    .foregroundStyle(isDone ? FocusTheme.textMuted : FocusTheme.text)
                if let detail = detailText {
                    Text(detail)
                        .font(.system(size: 10.5))
                        .foregroundStyle(FocusTheme.textMuted)
                        .lineLimit(1)
                }
            }
            Spacer(minLength: 4)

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
            .opacity(showPlay ? 1 : 0)
            .allowsHitTesting(showPlay)
            .animation(.easeOut(duration: 0.14), value: hovering)
            .help("Start a focus session on this task")
        }
        .padding(.leading, 14)
        .padding(.trailing, 10)
        .padding(.vertical, 7)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(highlighted ? FocusTheme.primaryContainer.opacity(isActive ? 0.7 : 0.35) : Color.clear)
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
        .onTapGesture(perform: onSelect)
        .contextMenu {
            Button(action: onFocus) {
                Label("Start focus", systemImage: "play.fill")
            }
            .disabled(isDone)
            Button(role: .destructive, action: onDelete) {
                Label("Delete task", systemImage: "trash")
            }
        }
    }

    private var detailText: String? {
        var parts: [String] = []
        let repeatLabel = RepeatMenu.label(for: task.repeatRule)
        if !repeatLabel.isEmpty { parts.append(repeatLabel) }
        if let startMin = task.timeboxStartMin {
            parts.append(String(format: "%d:%02d", startMin / 60, startMin % 60)
                + (task.timeboxDurationMin.map { " · \($0) min" } ?? ""))
        }
        if !task.notes.isEmpty { parts.append(task.notes) }
        if parts.isEmpty, let day = task.scheduledDate {
            parts.append(day.formatted(date: .abbreviated, time: .omitted))
        }
        return parts.isEmpty ? nil : parts.joined(separator: " · ")
    }
}

// MARK: - Recurrence picker

/// Compact repeat chip used by inline quick add. The first option reads
/// "Once" so capture stays short; the menu spells everything out.
private struct RepeatMenu: View {
    @Binding var selected: String

    static let options = ["none", "daily", "weekdays", "weekly", "monthly"]

    static func label(for rule: String) -> String {
        switch rule {
        case "daily": return "\u{21BB} Daily"
        case "weekdays": return "\u{21BB} Weekdays"
        case "weekly": return "\u{21BB} Weekly"
        case "monthly": return "\u{21BB} Monthly"
        default: return ""
        }
    }

    static func compactLabel(for rule: String) -> String {
        rule == "none" ? "Once" : String(label(for: rule).dropFirst(2))
    }

    var body: some View {
        Menu {
            ForEach(Self.options, id: \.self) { rule in
                Button {
                    selected = rule
                } label: {
                    if selected == rule {
                        Label(rule == "none" ? "No repeat" : String(Self.label(for: rule).dropFirst(2)),
                              systemImage: "checkmark")
                    } else {
                        Text(rule == "none" ? "No repeat" : String(Self.label(for: rule).dropFirst(2)))
                    }
                }
            }
        } label: {
            HStack(spacing: 3) {
                Image(systemName: "repeat")
                    .font(.system(size: 9, weight: .medium))
                Text(Self.compactLabel(for: selected))
                    .font(.system(size: 10, weight: .medium))
            }
            .foregroundStyle(selected == "none" ? FocusTheme.textMuted : FocusTheme.primary)
            .padding(.horizontal, 6)
            .padding(.vertical, 3)
            .background(
                RoundedRectangle(cornerRadius: 5, style: .continuous)
                    .fill(FocusTheme.surfaceSubtle)
            )
        }
        .menuStyle(.borderlessButton)
        .menuIndicator(.hidden)
        .fixedSize()
    }
}
