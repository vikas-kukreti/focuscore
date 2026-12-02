import AppKit
import SwiftUI

/// SwiftUI popover shown from the menu bar (and from the global hotkey via PopoverCoordinator).
///
/// Reads timer state from FocusCoreService (which polls the core every second) and uses a
/// `Timer.publish` tick for a smooth MM:SS countdown display, re-syncing with the service on
/// every state change.
struct MenuBarView: View {
    @EnvironmentObject var service: FocusCoreService
    @EnvironmentObject var coordinator: PopoverCoordinator

    @State private var quickAddTitle = ""
    @State private var tick = Timer.publish(every: 1, on: .main, in: .common).autoconnect()
    @State private var displaySeconds: Int = 0

    private var activeTask: TaskModel? {
        guard let id = service.timerState.taskId else { return nil }
        return service.tasks.first { $0.id == id }
    }

    private var isRunning: Bool { service.timerState.kind == .running }
    private var isPaused: Bool { service.timerState.kind == .paused }
    private var isIdle: Bool { service.timerState.kind == .idle }

    private var shownSeconds: Int {
        if isIdle && service.timerState.remainingSec == 0 { return 25 * 60 }
        return displaySeconds
    }

    private var progress: Double {
        let total = service.timerState.remainingSec + service.timerState.elapsedSec
        guard total > 0 else { return 0 }
        return min(max(Double(service.timerState.elapsedSec) / Double(total), 0), 1)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            header
            timerCard
            Divider()
            todaySection
            Divider()
            quickAddSection
            Divider()
            footer
        }
        .padding(16)
        .frame(width: 340)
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

    // MARK: Header

    private var header: some View {
        HStack(spacing: 8) {
            Image(systemName: "timer")
                .font(.system(size: 14, weight: .semibold))
                .foregroundColor(.accentColor)
            Text("FocusCore")
                .font(.headline)
            Spacer()
            HStack(spacing: 4) {
                Circle().fill(syncColor).frame(width: 6, height: 6)
                Text(syncLabel)
                    .font(.caption2)
                    .foregroundColor(.secondary)
            }
        }
    }

    // MARK: Timer

    private var timerCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .firstTextBaseline, spacing: 8) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(statusLabel)
                        .font(.caption2)
                        .fontWeight(.semibold)
                        .foregroundColor(.secondary)
                    Text(activeTask?.title ?? (isIdle ? "No active task" : "Focus session"))
                        .font(.subheadline)
                        .fontWeight(.semibold)
                        .lineLimit(1)
                        .truncationMode(.middle)
                }
                Spacer(minLength: 8)
                Text(formatted(seconds: shownSeconds))
                    .font(.system(size: 30, weight: .bold, design: .monospaced))
                    .foregroundColor(isIdle ? .secondary : .primary)
            }

            ProgressView(value: progress)
                .tint(.accentColor)

            HStack(spacing: 8) {
                if isIdle || isPaused {
                    Button {
                        if isPaused {
                            service.resumeTimer()
                        } else {
                            let target = activeTask ?? todayTasks.first { $0.status != "done" }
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
            }
            .controlSize(.small)
        }
        .padding(12)
        .background(
            RoundedRectangle(cornerRadius: 12, style: .continuous)
                .fill(Color.accentColor.opacity(0.08))
        )
    }

    private var statusLabel: String {
        if isRunning { return "FOCUSING" }
        if isPaused { return "PAUSED" }
        return "READY"
    }

    // MARK: Today

    private var todaySection: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text("Today")
                    .font(.subheadline)
                    .fontWeight(.semibold)
                Spacer()
                Text("\(todayTasks.count)")
                    .font(.caption)
                    .foregroundColor(.secondary)
            }
            if todayTasks.isEmpty {
                Text("No tasks yet. Quick-add one below.")
                    .font(.caption)
                    .foregroundColor(.secondary)
            } else {
                ScrollView {
                    VStack(spacing: 6) {
                        ForEach(todayTasks) { task in
                            TodayRow(task: task) {
                                service.startTimer(taskId: task.id, mode: .pomodoro)
                            }
                        }
                    }
                    .padding(.vertical, 1)
                }
                .frame(maxHeight: 220)
            }
        }
    }

    // MARK: Quick add

    private var quickAddSection: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 8) {
                TextField("Quick-add a task", text: $quickAddTitle)
                    .textFieldStyle(.roundedBorder)
                    .onSubmit { addTask() }
                Button("Add") { addTask() }
                    .disabled(quickAddTitle.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                    .controlSize(.small)
            }
            Text("Control+Shift+Space opens this from anywhere.")
                .font(.caption2)
                .foregroundColor(.secondary)
        }
    }

    private func addTask() {
        let title = quickAddTitle.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !title.isEmpty else { return }
        service.quickAdd(title: title)
        quickAddTitle = ""
    }

    // MARK: Footer

    private var footer: some View {
        HStack(spacing: 6) {
            if let error = service.errorMessage {
                Image(systemName: "exclamationmark.triangle.fill")
                    .foregroundColor(.orange)
                Text(error)
                    .font(.caption2)
                    .foregroundColor(.secondary)
                    .lineLimit(1)
            } else {
                Text("One thing at a time.")
                    .font(.caption2)
                    .foregroundColor(.secondary)
            }
            Spacer()
            Button("Quit") { NSApp.terminate(nil) }
                .controlSize(.small)
                .buttonStyle(.borderless)
        }
    }

    // MARK: Today's tasks (scheduled for today, not deleted)

    private var todayTasks: [TaskModel] {
        let cal = Calendar.current
        return service.tasks.filter {
            guard let date = $0.scheduledDate, $0.deletedAt == nil else { return false }
            return cal.isDateInToday(date)
        }.sorted { ($0.sortOrder, $0.title) < ($1.sortOrder, $1.title) }
    }

    // MARK: Sync status

    private var syncColor: Color {
        switch service.syncStatus {
        case .connected: return .green
        case .syncing:  return .yellow
        case .error:    return .red
        case .disconnected: return .gray
        }
    }

    private var syncLabel: String {
        switch service.syncStatus {
        case .connected: return "Synced"
        case .syncing:   return "Syncing…"
        case .error:     return "Sync error"
        case .disconnected: return "Disconnected"
        }
    }

    private func formatted(seconds: Int) -> String {
        let total = max(0, seconds)
        return String(format: "%02d:%02d", total / 60, total % 60)
    }
}

// MARK: - Today row

private struct TodayRow: View {
    let task: TaskModel
    let onFocus: () -> Void

    var body: some View {
        HStack(spacing: 8) {
            Image(systemName: task.status == "done" ? "checkmark.circle.fill" : "circle")
                .font(.system(size: 12))
                .foregroundColor(task.status == "done" ? .accentColor : .secondary)
            VStack(alignment: .leading, spacing: 1) {
                Text(task.title)
                    .font(.callout)
                    .lineLimit(1)
                    .truncationMode(.middle)
                if let startMin = task.timeboxStartMin {
                    Text(timeString(minutes: startMin)
                        + (task.timeboxDurationMin.map { " • \($0) min" } ?? ""))
                        .font(.caption2)
                        .foregroundColor(.secondary)
                }
            }
            Spacer()
            Button(action: onFocus) {
                Image(systemName: "play.fill")
                    .font(.system(size: 9, weight: .bold))
            }
            .buttonStyle(.borderless)
            .controlSize(.small)
            .help("Start a focus session on this task")
        }
        .contentShape(Rectangle())
    }

    private func timeString(minutes: Int) -> String {
        String(format: "%d:%02d", minutes / 60, minutes % 60)
    }
}
