import AppKit
import SwiftUI

/// SwiftUI popover shown from the menu bar (and from the global hotkey via PopoverCoordinator).
///
/// Reads timer state from FocusCoreService, shows a live countdown, the task list
/// and quick add. Tabbed Today/All keeps the list usable without hiding unscheduled
/// todos; sync state is shown honestly (local-only until a server is configured).
struct MenuBarView: View {
    @EnvironmentObject var service: FocusCoreService
    @EnvironmentObject var coordinator: PopoverCoordinator

    @State private var quickAddTitle = ""
    @State private var quickAddRepeat = "none"
    @State private var scope: TaskScope = .today
    @State private var showingSettings = false
    @State private var tick = Timer.publish(every: 1, on: .main, in: .common).autoconnect()
    @State private var displaySeconds: Int = 0

    private enum TaskScope: String, CaseIterable, Identifiable {
        case today = "Today"
        case all = "All"
        var id: String { rawValue }
    }

    private var activeTask: TaskModel? {
        guard let id = service.timerState.taskId else { return nil }
        return service.tasks.first { $0.id == id }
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
        let total = service.timerState.remainingSec + service.timerState.elapsedSec
        guard total > 0 else { return 0 }
        return min(max(Double(service.timerState.elapsedSec) / Double(total), 0), 1)
    }

    private var visibleTasks: [TaskModel] {
        let todayTasks: [TaskModel]
        switch scope {
        case .today:
            let cal = Calendar.current
            todayTasks = service.tasks.filter {
                guard let date = $0.scheduledDate, $0.deletedAt == nil else { return false }
                return cal.isDateInToday(date)
            }
        case .all:
            todayTasks = service.tasks.filter { $0.deletedAt == nil }
        }
        return todayTasks.sorted { lhs, rhs in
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
            Divider()
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    timerCard
                    tasksSection
                    quickAddSection
                }
                .padding(16)
            }
            .scrollIndicators(.never)
            .frame(height: contentHeight)
            Divider()
            footer
        }
        .frame(width: 360)
        .background(Color(nsColor: .windowBackgroundColor))
        .sheet(isPresented: $showingSettings) {
            SyncSettingsView()
                .environmentObject(service)
        }
        .onAppear {
            displaySeconds = service.timerState.remainingSec
            Task { await service.refreshTasks() }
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

    /// Keep the popover compact: grow with the list up to a cap, then scroll the
    /// single outer scroll view (nested scroll views collapse in popovers).
    private var contentHeight: CGFloat {
        if visibleTasks.count > 5 { return 560 }
        let rows = visibleTasks.count
        let listHeight = visibleTasks.isEmpty ? 92 : CGFloat(rows) * 58 + 12
        return 236 + listHeight // timer card + labels + quick add + paddings
    }

    // MARK: Header

    private var header: some View {
        HStack(spacing: 10) {
            Image(systemName: "timer.circle.fill")
                .font(.system(size: 22, weight: .semibold))
                .foregroundStyle(Color.accentColor)
            VStack(alignment: .leading, spacing: 0) {
                Text("FocusCore")
                    .font(.headline)
                Text("One thing at a time.")
                    .font(.caption2)
                    .foregroundStyle(.secondary)
            }
            Spacer(minLength: 6)
            syncChip
            Button {
                showingSettings = true
            } label: {
                Image(systemName: "gearshape")
                    .font(.system(size: 13, weight: .medium))
            }
            .buttonStyle(.plain)
            .foregroundStyle(.secondary)
            .help("Sync settings")
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 12)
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
                    .font(.caption2)
                    .foregroundStyle(.secondary)
            }
            .padding(.horizontal, 8)
            .padding(.vertical, 4)
            .background(
                Capsule().fill(Color.primary.opacity(0.06))
            )
        }
        .buttonStyle(.plain)
        .help(syncHelp)
    }

    // MARK: Timer

    private var timerCard: some View {
        VStack(spacing: 10) {
            HStack(alignment: .firstTextBaseline, spacing: 10) {
                VStack(alignment: .leading, spacing: 3) {
                    Text(statusLabel)
                        .font(.system(size: 10, weight: .bold))
                        .tracking(0.8)
                        .foregroundStyle(statusColor)
                    Text(activeTask?.title ?? (isIdle ? "No active task" : isBreak ? "Break" : "Focus session"))
                        .font(.subheadline)
                        .fontWeight(.semibold)
                        .lineLimit(1)
                        .truncationMode(.middle)
                }
                Spacer(minLength: 6)
                Text(isStarting ? "\(shownSeconds)" : formatted(seconds: shownSeconds))
                    .font(.system(size: 32, weight: .bold, design: .monospaced))
                    .foregroundStyle(isIdle ? .secondary : .primary)
            }

            ProgressView(value: progress)
                .tint(isBreak ? .teal : .accentColor)

            HStack(spacing: 6) {
                Text("Break")
                    .font(.caption2)
                    .foregroundStyle(.secondary)
                ForEach([0, 5 * 60, 10 * 60], id: \.self) { seconds in
                    Button(seconds == 0 ? "None" : "\(seconds / 60)m") {
                        service.setBreakLength(seconds)
                    }
                    .buttonStyle(.bordered)
                    .controlSize(.mini)
                    .tint(service.breakLengthSec == seconds ? .accentColor : .secondary)
                }
                Spacer()
                if isStarting {
                    Text("Starting in \(shownSeconds)…")
                        .font(.caption2)
                        .foregroundStyle(.orange)
                }
            }

            HStack(spacing: 8) {
                if isIdle || isPaused {
                    Button {
                        if isPaused {
                            service.resumeTimer()
                        } else {
                            let target = activeTask ?? visibleTasks.first { $0.status != "done" }
                            service.startTimer(taskId: target?.id, mode: .pomodoro)
                        }
                    } label: {
                        Label(isPaused ? "Resume" : "Start", systemImage: "play.fill")
                    }
                    .buttonStyle(.borderedProminent)
                }
                Button {
                    service.pauseTimer()
                } label: {
                    Label("Pause", systemImage: "pause.fill")
                }
                .disabled(!isRunning)

                Button {
                    service.stopTimer()
                } label: {
                    Label("Stop", systemImage: "stop.fill")
                }
                .disabled(isIdle)
                Spacer()
            }
            .controlSize(.small)
        }
        .padding(14)
        .background(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .fill(Color.accentColor.opacity(0.08))
        )
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .strokeBorder(Color.accentColor.opacity(0.12))
        )
    }

    private var statusLabel: String {
        if isStarting { return "GET READY" }
        if isRunning && isBreak { return "BREAK" }
        if isRunning { return "FOCUSING" }
        if isPaused { return isBreak ? "BREAK PAUSED" : "PAUSED" }
        return "READY"
    }

    private var statusColor: Color {
        if isStarting { return .orange }
        if isRunning && isBreak { return .teal }
        if isRunning { return .accentColor }
        if isPaused { return .orange }
        return .secondary
    }

    // MARK: Tasks

    private var tasksSection: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Picker("", selection: $scope) {
                    ForEach(TaskScope.allCases) { item in
                        Text(item.rawValue).tag(item)
                    }
                }
                .pickerStyle(.segmented)
                .labelsHidden()
                .frame(width: 158)

                Spacer()
                Text("\(openCount) open")
                    .font(.caption2)
                    .foregroundStyle(.secondary)
            }

            if visibleTasks.isEmpty {
                emptyState
            } else {
                VStack(spacing: 4) {
                    ForEach(visibleTasks.prefix(20)) { task in
                        TaskRow(task: task) {
                            service.startTimer(taskId: task.id, mode: .pomodoro)
                        } onToggle: {
                            let done = task.status != "done"
                            Task { await service.setDone(task: task, done: done) }
                        } onDelete: {
                            Task { await service.deleteTask(task: task) }
                        }
                    }
                }
            }
        }
    }

    private var emptyState: some View {
        VStack(spacing: 6) {
            Image(systemName: scope == .today ? "sun.max" : "tray")
                .font(.system(size: 18, weight: .regular))
                .foregroundStyle(.tertiary)
            Text(scope == .today
                 ? "Nothing scheduled for today."
                 : "No tasks yet.")
                .font(.caption)
                .foregroundStyle(.secondary)
            if scope == .today && !service.tasks.isEmpty {
                Text("Switch to All to see your full list.")
                    .font(.caption2)
                    .foregroundStyle(.tertiary)
            }
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 22)
        .background(
            RoundedRectangle(cornerRadius: 12, style: .continuous)
                .fill(Color.primary.opacity(0.03))
        )
    }

    // MARK: Quick add

    private var quickAddSection: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 8) {
                TextField("Quick-add a task", text: $quickAddTitle)
                    .textFieldStyle(.roundedBorder)
                    .onSubmit { addTask() }
                RepeatMenu(selected: $quickAddRepeat)
                Button {
                    addTask()
                } label: {
                    Image(systemName: "plus")
                        .font(.system(size: 11, weight: .bold))
                }
                .buttonStyle(.borderedProminent)
                .disabled(quickAddTitle.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                .controlSize(.small)
            }
            Text("Control+Shift+Space opens this from anywhere.")
                .font(.caption2)
                .foregroundStyle(.tertiary)
        }
    }

    private func addTask() {
        let title = quickAddTitle.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !title.isEmpty else { return }
        service.quickAdd(title: title, repeatRule: quickAddRepeat)
        quickAddTitle = ""
        quickAddRepeat = "none"
    }

    // MARK: Footer

    private var footer: some View {
        HStack(spacing: 6) {
            if let error = service.errorMessage {
                Image(systemName: "exclamationmark.triangle.fill")
                    .foregroundStyle(.orange)
                Text(error)
                    .font(.caption2)
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
            } else {
                Text("Stored locally on this Mac.")
                    .font(.caption2)
                    .foregroundStyle(.tertiary)
            }
            Spacer()
            Button("Quit") { NSApp.terminate(nil) }
                .controlSize(.small)
                .buttonStyle(.borderless)
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 9)
    }

    // MARK: Sync status

    private var syncColor: Color {
        switch service.syncStatus {
        case .connected:    return .green
        case .syncing:      return .yellow
        case .error:        return .red
        case .disconnected: return .gray
        case .localOnly:    return .gray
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
    let onFocus: () -> Void
    let onToggle: () -> Void
    let onDelete: () -> Void

    private var isDone: Bool { task.status == "done" }

    var body: some View {
        HStack(spacing: 10) {
            Button(action: onToggle) {
                Image(systemName: isDone ? "checkmark.circle.fill" : "circle")
                    .font(.system(size: 15))
                    .foregroundStyle(isDone ? Color.accentColor : .secondary)
            }
            .buttonStyle(.plain)
            .help(isDone ? "Mark as not done" : "Mark as done")

            VStack(alignment: .leading, spacing: 1) {
                Text(task.title)
                    .font(.callout)
                    .lineLimit(1)
                    .truncationMode(.middle)
                    .strikethrough(isDone)
                    .foregroundStyle(isDone ? .secondary : .primary)
                if let detail = detailText {
                    Text(detail)
                        .font(.caption2)
                        .foregroundStyle(.tertiary)
                        .lineLimit(1)
                }
            }
            Spacer(minLength: 6)

            Button(action: onFocus) {
                Image(systemName: "play.fill")
                    .font(.system(size: 9, weight: .bold))
                    .frame(width: 24, height: 24)
                    .background(
                        Circle().fill(Color.accentColor.opacity(isDone ? 0.04 : 0.12))
                    )
                    .foregroundStyle(isDone ? Color.secondary : Color.accentColor)
            }
            .buttonStyle(.plain)
            .disabled(isDone)
            .help("Start a focus session on this task")
        }
        .padding(.vertical, 6)
        .padding(.horizontal, 8)
        .background(
            RoundedRectangle(cornerRadius: 9, style: .continuous)
                .fill(Color.primary.opacity(0.025))
        )
        .contentShape(Rectangle())
        .contextMenu {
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

/// Compact menu-style repeat picker shared by the quick-add row (and available
/// for future task detail edits).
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
            Image(systemName: "repeat")
                .font(.system(size: 12, weight: .medium))
                .foregroundStyle(selected == "none" ? Color.secondary : Color.accentColor)
        }
        .menuStyle(.borderlessButton)
        .menuIndicator(.hidden)
        .fixedSize()
        .help(selected == "none" ? "Repeat: none" : "Repeat: " + String(Self.label(for: selected).dropFirst(2)))
    }
}
