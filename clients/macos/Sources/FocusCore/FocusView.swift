import SwiftUI

/// Dedicated Pomodoro workspace. The layout intentionally mirrors the mobile
/// client: mode tabs, a centered ring, one compact control cluster, and the
/// choose-a-task list only when the timer is idle.
struct FocusView: View {
    @EnvironmentObject var service: FocusCoreService
    @EnvironmentObject var nav: AppNavigationState
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    let onToast: (String) -> Void

    private var openCandidates: [TaskModel] {
        FocusTaskQueries.todayOpenTasks(from: service)
            + FocusTaskQueries.inboxOpenTasks(from: service)
    }

    private var startTarget: TaskModel? {
        if let active = FocusTaskQueries.activeTask(in: service), active.status != "done" {
            return active
        }
        if let selectedId = nav.selectedTaskId,
           let selected = openCandidates.first(where: { $0.id == selectedId }) {
            return selected
        }
        return openCandidates.first
    }

    private var isIdle: Bool { service.timerState.kind == .idle }
    private var isStarting: Bool { service.timerState.kind == .starting }
    private var isRunning: Bool { service.timerState.kind == .running }
    private var isPaused: Bool { service.timerState.kind == .paused }
    private var isBreak: Bool { service.timerState.phase == "break" && !isIdle }

    private var mode: TimerMode {
        isIdle ? service.preferredMode : (service.timerState.mode ?? service.preferredMode)
    }

    private var shownSeconds: Int {
        if isStarting { return service.timerState.startingSec }
        if mode == .stopwatch { return isIdle ? 0 : service.timerState.elapsedSec }
        if isIdle {
            if let startTarget { return service.durationSec(for: startTarget.id) }
            return service.preferredDurationSec
        }
        return service.timerState.remainingSec
    }

    private var totalSeconds: Int {
        guard !isIdle else { return max(1, shownSeconds) }
        return max(1, service.timerState.remainingSec + service.timerState.elapsedSec)
    }

    private var progress: Double {
        guard !isIdle, mode == .pomodoro else { return 0 }
        return min(max(Double(service.timerState.elapsedSec) / Double(totalSeconds), 0), 1)
    }

    private var statusLabel: String {
        if isStarting { return "GET READY" }
        if isRunning && isBreak { return "BREAK" }
        if isRunning && mode == .stopwatch { return "STOPWATCH" }
        if isRunning { return "FOCUSING" }
        if isPaused { return isBreak ? "BREAK PAUSED" : "PAUSED" }
        return "READY"
    }

    private var accent: Color {
        if isStarting || isPaused { return FocusTheme.pauseAccent }
        if isBreak { return FocusTheme.breakAccent }
        if isIdle { return FocusTheme.textMuted }
        return FocusTheme.primary
    }

    private var todaySessionsCount: Int {
        let cal = Calendar.current
        return service.timeEntries.filter { cal.isDateInToday($0.endedAt) }.count
    }

    private var selectedTitle: String {
        if isBreak { return "Take a break" }
        if let active = FocusTaskQueries.activeTask(in: service) { return active.title }
        if let startTarget { return startTarget.title }
        return "Choose a task"
    }

    var body: some View {
        VStack(spacing: 0) {
            header
                .padding(.horizontal, 28)
                .padding(.top, 20)
                .padding(.bottom, 16)

            Rectangle()
                .fill(FocusTheme.outline)
                .frame(height: 1)

            ScrollView {
                VStack(spacing: 20) {
                    modeTabs
                    taskSelector
                    timerRing

                    if isIdle {
                        configChips
                        primaryControls
                    } else {
                        activeControls
                    }

                    summaryCard

                    if isIdle && !openCandidates.isEmpty {
                        upNextCard
                    }
                }
                .frame(maxWidth: 660)
                .padding(.horizontal, 28)
                .padding(.vertical, 28)
                .frame(maxWidth: .infinity)
            }
            .scrollIndicators(.never)
        }
    }

    private var header: some View {
        HStack(alignment: .center) {
            VStack(alignment: .leading, spacing: 2) {
                Text("Pomodoro")
                    .font(.system(size: 23, weight: .bold))
                    .foregroundStyle(FocusTheme.text)
                Text("One thing at a time.")
                    .font(.system(size: 11.5))
                    .foregroundStyle(FocusTheme.textMuted)
            }
            Spacer()
            Button {
                nav.selectDestination(.today)
            } label: {
                Label("View Today", systemImage: "sun.max")
            }
            .buttonStyle(.bordered)
            .controlSize(.small)
        }
    }

    private var modeTabs: some View {
        HStack(spacing: 24) {
            ForEach(TimerMode.allCases, id: \.self) { candidate in
                let selected = mode == candidate
                Button {
                    guard isIdle else { return }
                    service.setPreferredSession(mode: candidate, durationSec: service.preferredDurationSec)
                } label: {
                    VStack(spacing: 5) {
                        Text(candidate.rawValue)
                            .font(.system(size: 19, weight: selected ? .bold : .semibold))
                            .foregroundStyle(selected ? FocusTheme.text : FocusTheme.textMuted)
                        RoundedRectangle(cornerRadius: 2)
                            .fill(selected ? FocusTheme.primary : Color.clear)
                            .frame(width: 38, height: 3)
                    }
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .disabled(!isIdle)
                .opacity(isIdle ? 1 : 0.55)
            }
            Spacer()
        }
    }

    @ViewBuilder
    private var taskSelector: some View {
        if isIdle {
            Menu {
                ForEach(openCandidates) { task in
                    Button {
                        nav.selectedTaskId = task.id
                    } label: {
                        if startTarget?.id == task.id {
                            Label(task.title, systemImage: "checkmark")
                        } else {
                            Text(task.title)
                        }
                    }
                }
                if openCandidates.isEmpty {
                    Text("No open tasks")
                }
            } label: {
                HStack(spacing: 7) {
                    FocusIcon(name: "scope", size: 12)
                    Text(selectedTitle)
                        .font(.system(size: 14, weight: .medium))
                        .lineLimit(1)
                    FocusIcon(name: "chevron.down", size: 8.5, weight: .semibold)
                }
                .foregroundStyle(startTarget == nil ? FocusTheme.textMuted : FocusTheme.text)
                .padding(.horizontal, 14)
                .frame(height: 36)
                .background(Capsule().fill(FocusTheme.cardSurface))
                .overlay(Capsule().strokeBorder(FocusTheme.outline, lineWidth: 1))
            }
            .menuStyle(.borderlessButton)
            .menuIndicator(.hidden)
            .fixedSize()
            .accessibilityLabel("Choose task to focus on")
        } else {
            HStack(spacing: 7) {
                FocusIcon(name: isBreak ? "cup.and.saucer" : "scope", size: 12)
                Text(selectedTitle)
                    .font(.system(size: 14, weight: .medium))
                    .lineLimit(1)
                    .truncationMode(.middle)
            }
            .foregroundStyle(isBreak ? FocusTheme.breakAccent : FocusTheme.text)
            .padding(.horizontal, 14)
            .frame(height: 36)
            .background(Capsule().fill(FocusTheme.cardSurface))
            .overlay(Capsule().strokeBorder(FocusTheme.outline, lineWidth: 1))
        }
    }

    private var timerRing: some View {
        ZStack {
            Circle()
                .stroke(FocusTheme.outline, lineWidth: 4)
            Circle()
                .trim(from: 0, to: progress)
                .stroke(
                    accent,
                    style: StrokeStyle(lineWidth: 4.5, lineCap: .round)
                )
                .rotationEffect(.degrees(-90))
                .animation(reduceMotion ? nil : .linear(duration: 0.25), value: progress)

            VStack(spacing: 7) {
                HStack(spacing: 6) {
                    BreathingDot(color: accent, breathing: isRunning)
                    Text(statusLabel)
                        .font(.system(size: 10.5, weight: .semibold))
                        .tracking(0.9)
                        .foregroundStyle(accent)
                }

                Text(FocusTaskQueries.formattedClock(seconds: shownSeconds))
                    .font(.system(size: 56, weight: .regular, design: .monospaced))
                    .tracking(-1)
                    .monospacedDigit()
                    .foregroundStyle(isIdle ? FocusTheme.textMuted : FocusTheme.text)

                if isStarting {
                    Text("Start working in a moment.")
                        .font(.system(size: 11.5))
                        .foregroundStyle(FocusTheme.textMuted)
                }
            }
        }
        .frame(width: 270, height: 270)
        .padding(.vertical, 6)
        .accessibilityElement(children: .combine)
        .accessibilityLabel("\(statusLabel), \(FocusTaskQueries.formattedClock(seconds: shownSeconds))")
    }

    private var configChips: some View {
        HStack(spacing: 8) {
            Menu {
                ForEach([15, 25, 45, 60], id: \.self) { mins in
                    Button {
                        service.setPreferredSession(mode: .pomodoro, durationSec: mins * 60)
                    } label: {
                        if service.preferredMode == .pomodoro &&
                            service.preferredDurationSec == mins * 60 {
                            Label("\(mins)m Pomodoro", systemImage: "checkmark")
                        } else {
                            Text("\(mins)m Pomodoro")
                        }
                    }
                }
                Divider()
                Button {
                    service.setPreferredSession(mode: .stopwatch, durationSec: service.preferredDurationSec)
                } label: {
                    if service.preferredMode == .stopwatch {
                        Label("Stopwatch", systemImage: "checkmark")
                    } else {
                        Text("Stopwatch")
                    }
                }
            } label: {
                chipLabel(
                    icon: "timer",
                    text: mode == .stopwatch ? "Stopwatch" : "\(shownSeconds / 60)m session"
                )
            }
            .menuStyle(.borderlessButton)
            .menuIndicator(.hidden)
            .fixedSize()

            Menu {
                ForEach([0, 5 * 60, 10 * 60], id: \.self) { seconds in
                    Button {
                        service.setBreakLength(seconds)
                    } label: {
                        if service.breakLengthSec == seconds {
                            Label(breakLabel(seconds), systemImage: "checkmark")
                        } else {
                            Text(breakLabel(seconds))
                        }
                    }
                }
            } label: {
                chipLabel(
                    icon: "cup.and.saucer",
                    text: service.breakLengthSec == 0 ? "No breaks" : "\(service.breakLengthSec / 60)m break"
                )
            }
            .menuStyle(.borderlessButton)
            .menuIndicator(.hidden)
            .fixedSize()

            Spacer(minLength: 0)
        }
    }

    private var primaryControls: some View {
        HStack(spacing: 10) {
            Button {
                service.startTimer(taskId: startTarget?.id)
            } label: {
                Label("Start", systemImage: "play.fill")
                    .font(.system(size: 13, weight: .semibold))
                    .frame(minWidth: 150, minHeight: 38)
            }
            .buttonStyle(.borderedProminent)
            .controlSize(.large)
        }
    }

    @ViewBuilder
    private var activeControls: some View {
        HStack(spacing: 10) {
            if isStarting {
                Button {
                    service.resetTimer()
                    onToast("Timer cancelled.")
                } label: {
                    Label("Cancel", systemImage: "xmark")
                        .frame(minWidth: 120, minHeight: 38)
                }
                .buttonStyle(.bordered)
                .controlSize(.large)
            } else if isRunning {
                Button {
                    service.pauseTimer()
                } label: {
                    Label("Pause", systemImage: "pause.fill")
                        .frame(minWidth: 120, minHeight: 38)
                }
                .buttonStyle(.borderedProminent)
                .controlSize(.large)

                Button {
                    service.stopTimer()
                    onToast("Timer stopped.")
                } label: {
                    Label("Stop", systemImage: "stop.fill")
                        .frame(minWidth: 100, minHeight: 38)
                }
                .buttonStyle(.bordered)
                .controlSize(.large)
            } else if isPaused {
                Button {
                    service.resumeTimer()
                } label: {
                    Label("Resume", systemImage: "play.fill")
                        .frame(minWidth: 120, minHeight: 38)
                }
                .buttonStyle(.borderedProminent)
                .controlSize(.large)

                Button {
                    service.resetTimer()
                    onToast("Timer reset.")
                } label: {
                    Label("Reset", systemImage: "arrow.counterclockwise")
                        .frame(minWidth: 100, minHeight: 38)
                }
                .buttonStyle(.bordered)
                .controlSize(.large)
            }
        }
    }

    private var summaryCard: some View {
        HStack(spacing: 18) {
            VStack(alignment: .leading, spacing: 2) {
                Text("TODAY")
                    .font(.system(size: 9.5, weight: .semibold))
                    .tracking(0.8)
                    .foregroundStyle(FocusTheme.textMuted)
                Text(FocusTaskQueries.formattedDurationSummary(seconds: service.todayFocusedSeconds))
                    .font(.system(size: 20, weight: .semibold, design: .monospaced))
                    .monospacedDigit()
                    .foregroundStyle(FocusTheme.text)
            }

            Rectangle()
                .fill(FocusTheme.outline)
                .frame(width: 1, height: 34)

            VStack(alignment: .leading, spacing: 2) {
                Text("SESSIONS")
                    .font(.system(size: 9.5, weight: .semibold))
                    .tracking(0.8)
                    .foregroundStyle(FocusTheme.textMuted)
                Text("\(todaySessionsCount)")
                    .font(.system(size: 20, weight: .semibold, design: .monospaced))
                    .monospacedDigit()
                    .foregroundStyle(FocusTheme.text)
            }

            Spacer(minLength: 0)

            chipLabel(
                icon: "cup.and.saucer",
                text: service.breakLengthSec == 0 ? "No breaks" : "\(service.breakLengthSec / 60)m breaks"
            )
        }
        .padding(.horizontal, 18)
        .padding(.vertical, 14)
        .focusCard()
    }

    private var upNextCard: some View {
        let preview = Array(openCandidates.prefix(4).enumerated())
        return VStack(alignment: .leading, spacing: 8) {
            Text("CHOOSE A TASK TO FOCUS ON")
                .font(.system(size: 9.5, weight: .semibold))
                .tracking(0.8)
                .foregroundStyle(FocusTheme.textMuted)
                .padding(.horizontal, 2)

            VStack(spacing: 0) {
                ForEach(preview, id: \.element.id) { index, task in
                    let selected = startTarget?.id == task.id
                    HStack(spacing: 10) {
                        Image(systemName: selected ? "largecircle.fill.circle" : "circle")
                            .font(.system(size: 12.5))
                            .foregroundStyle(selected ? FocusTheme.primary : FocusTheme.textMuted)

                        Text(task.title)
                            .font(.system(size: 13, weight: selected ? .semibold : .medium))
                            .foregroundStyle(FocusTheme.text)
                            .lineLimit(1)
                            .truncationMode(.middle)

                        Spacer(minLength: 8)

                        let taskMinutes = max(1, service.durationSec(for: task.id) / 60)
                        Text(task.scheduledTimeMin.map {
                            "\(TaskScheduleFormat.timeString(minutes: $0)) · \(taskMinutes)m"
                        } ?? "\(taskMinutes)m")
                            .font(.system(size: 10.5, weight: .medium, design: .monospaced))
                            .monospacedDigit()
                            .foregroundStyle(FocusTheme.textMuted)

                        Button {
                            nav.selectedTaskId = task.id
                            service.startTimer(taskId: task.id)
                        } label: {
                            Label("Start", systemImage: "play.fill")
                        }
                        .buttonStyle(.bordered)
                        .controlSize(.small)
                    }
                    .padding(.horizontal, 14)
                    .padding(.vertical, 9)
                    .contentShape(Rectangle())
                    .onTapGesture {
                        nav.selectedTaskId = task.id
                    }

                    if index < preview.count - 1 {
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

    private func chipLabel(icon: String, text: String) -> some View {
        HStack(spacing: 5) {
            FocusIcon(name: icon, size: 10.5)
            Text(text)
                .font(.system(size: 10.5, weight: .medium))
                .monospacedDigit()
        }
        .foregroundStyle(FocusTheme.textMuted)
        .frame(height: 26)
        .padding(.horizontal, 9)
        .background(Capsule().fill(FocusTheme.cardSurface))
        .overlay(Capsule().strokeBorder(FocusTheme.outline, lineWidth: 1))
    }

    private func breakLabel(_ seconds: Int) -> String {
        seconds == 0 ? "No breaks" : "\(seconds / 60)m break"
    }
}
