import SwiftUI

enum TimerCardStyle {
    case compact
    case expanded
}

/// Shared Pomodoro / Stopwatch timer card used in both the compact menu bar extra
/// and the full Pomodoro view inside the main window.
struct TimerCardView: View {
    @EnvironmentObject var service: FocusCoreService
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var style: TimerCardStyle = .compact
    let startTarget: TaskModel?
    var onToast: ((String) -> Void)? = nil

    private var activeTask: TaskModel? {
        FocusTaskQueries.activeTask(in: service)
    }

    private var isRunning: Bool { service.timerState.kind == .running }
    private var isPaused: Bool { service.timerState.kind == .paused }
    private var isIdle: Bool { service.timerState.kind == .idle }
    private var isStarting: Bool { service.timerState.kind == .starting }
    private var isBreak: Bool { service.timerState.phase == "break" && !isIdle }
    private var isStopwatch: Bool {
        (isIdle ? service.preferredMode : (service.timerState.mode ?? service.preferredMode)) == .stopwatch
    }

    private var shownSeconds: Int {
        if isStarting { return service.timerState.startingSec }
        if isStopwatch { return isIdle ? 0 : service.timerState.elapsedSec }
        if isIdle {
            if let startTarget {
                return service.durationSec(for: startTarget.id)
            }
            return service.preferredDurationSec
        }
        return service.timerState.remainingSec
    }

    private var progress: Double {
        guard !isIdle, !isStopwatch else { return 0 }
        let total = service.timerState.remainingSec + service.timerState.elapsedSec
        guard total > 0 else { return 0 }
        return min(max(Double(service.timerState.elapsedSec) / Double(total), 0), 1)
    }

    private var statusLabel: String {
        if isStarting { return "GET READY" }
        if isRunning && isBreak { return "BREAK" }
        if isRunning && isStopwatch { return "STOPWATCH" }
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
        if isIdle, style == .expanded, let startTarget {
            return "Up next: \(startTarget.title)"
        }
        return isIdle ? "No active task" : "Focus session"
    }

    var body: some View {
        VStack(alignment: .leading, spacing: style == .expanded ? 14 : 8) {
            HStack(spacing: 6) {
                BreathingDot(color: statusColor, breathing: isRunning)
                Text(statusLabel)
                    .font(.system(size: style == .expanded ? 11 : 10, weight: .semibold))
                    .tracking(0.7)
                    .foregroundStyle(statusColor)
                Spacer(minLength: 6)
                breakChips
            }

            Text(activeTitle)
                .font(.system(size: style == .expanded ? 15 : 13, weight: .medium))
                .foregroundStyle((!isIdle || (style == .expanded && startTarget != nil)) && !isBreak ? FocusTheme.text : FocusTheme.textMuted)
                .lineLimit(1)
                .truncationMode(.middle)

            if isStarting {
                HStack(spacing: 12) {
                    GetReadyRing(seconds: shownSeconds)
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Start working in a moment.")
                            .font(.system(size: style == .expanded ? 14 : 13, weight: .medium))
                            .foregroundStyle(FocusTheme.text)
                        Text("The timer begins when the ring reaches zero.")
                            .font(.system(size: style == .expanded ? 12 : 10.5))
                            .foregroundStyle(FocusTheme.textMuted)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                    Spacer(minLength: 0)
                }
                .frame(minHeight: 46)
            } else {
                HStack(alignment: .firstTextBaseline, spacing: 12) {
                    Text(FocusTaskQueries.formattedClock(seconds: shownSeconds))
                        .font(.system(size: style == .expanded ? 54 : 36, weight: .bold, design: .monospaced))
                        .tracking(style == .expanded ? -1.2 : -0.8)
                        .monospacedDigit()
                        .foregroundStyle(isIdle ? FocusTheme.textMuted : FocusTheme.text)
                        .lineLimit(1)
                    Spacer(minLength: 6)
                    if isIdle {
                        sessionModeMenu
                    }
                }
            }

            controls

            GeometryReader { geo in
                ZStack(alignment: .leading) {
                    Capsule()
                        .fill(FocusTheme.surfaceSubtle)
                    Capsule()
                        .fill(progressColor)
                        .frame(width: max(0, geo.size.width * progress))
                        .animation(reduceMotion ? nil : .linear(duration: 0.25), value: progress)
                }
            }
            .frame(height: style == .expanded ? 4 : 3)
            .accessibilityHidden(true)
        }
        .padding(style == .expanded ? 20 : 12)
        .focusCard(cornerRadius: style == .expanded ? 12 : FocusTheme.cardRadius)
    }

    private var sessionModeMenu: some View {
        Menu {
            ForEach([15, 25, 45, 60], id: \.self) { mins in
                Button {
                    service.setPreferredSession(mode: .pomodoro, durationSec: mins * 60)
                } label: {
                    if service.preferredMode == .pomodoro && service.preferredDurationSec == mins * 60 {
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
                    Label("Stopwatch (open-ended)", systemImage: "checkmark")
                } else {
                    Text("Stopwatch (open-ended)")
                }
            }
        } label: {
            HStack(spacing: 4) {
                Text(service.preferredMode == .stopwatch
                     ? "Stopwatch"
                     : "\(shownSeconds / 60)m Pomodoro")
                    .font(.system(size: style == .expanded ? 11.5 : 10.5, weight: .medium))
                Image(systemName: "chevron.down")
                    .font(.system(size: 8.5, weight: .semibold))
            }
            .foregroundStyle(FocusTheme.textMuted)
            .padding(.horizontal, style == .expanded ? 10 : 7)
            .padding(.vertical, style == .expanded ? 5 : 3.5)
            .background(
                RoundedRectangle(cornerRadius: 6, style: .continuous)
                    .fill(FocusTheme.surfaceSubtle)
            )
        }
        .menuStyle(.borderlessButton)
        .menuIndicator(.hidden)
        .fixedSize()
        .accessibilityLabel("Session length and mode")
    }

    private var controls: some View {
        HStack(spacing: style == .expanded ? 8 : 6) {
            if isStarting {
                Button("Cancel") { service.resetTimer() }
                    .buttonStyle(.bordered)
            } else if isIdle || isPaused {
                Button {
                    if isPaused {
                        service.resumeTimer()
                    } else {
                        service.startTimer(taskId: startTarget?.id)
                    }
                } label: {
                    Label(isPaused ? "Resume" : "Start", systemImage: "play.fill")
                }
                .buttonStyle(.borderedProminent)
            }

            if isRunning {
                Button {
                    service.pauseTimer()
                } label: {
                    Label("Pause", systemImage: "pause.fill")
                }
                .buttonStyle(.bordered)
            }

            if isPaused {
                Button("Reset") {
                    service.resetTimer()
                    onToast?("Timer reset.")
                }
                .buttonStyle(.bordered)
            }

            if !isIdle && !isStarting {
                Button {
                    service.stopTimer()
                } label: {
                    Label("Stop", systemImage: "stop.fill")
                }
                .buttonStyle(.bordered)
            }

            Spacer(minLength: 0)
        }
        .controlSize(style == .expanded ? .large : .regular)
    }

    private var breakChips: some View {
        Picker("Break length", selection: Binding(
            get: { service.breakLengthSec },
            set: { service.setBreakLength($0) }
        )) {
            Text("Off").tag(0)
            Text("5m").tag(5 * 60)
            Text("10m").tag(10 * 60)
        }
        .pickerStyle(.segmented)
        .labelsHidden()
        .controlSize(.small)
        .fixedSize()
        .disabled(isRunning || isStarting)
        .accessibilityLabel("Break length")
        .help(service.breakLengthSec == 0 ? "No breaks" : "\(service.breakLengthSec / 60)-minute break")
    }
}

/// Compact timer status chip for the TaskListView header with direct play/pause control.
struct CompactTimerChip: View {
    @EnvironmentObject var service: FocusCoreService
    @Environment(\.colorSchemeContrast) private var contrast

    let startTarget: TaskModel?
    let onOpenFocus: () -> Void

    private var isRunning: Bool { service.timerState.kind == .running }
    private var isPaused: Bool { service.timerState.kind == .paused }
    private var isIdle: Bool { service.timerState.kind == .idle }
    private var isStarting: Bool { service.timerState.kind == .starting }
    private var isBreak: Bool { service.timerState.phase == "break" && !isIdle }
    private var isStopwatch: Bool {
        (isIdle ? service.preferredMode : (service.timerState.mode ?? service.preferredMode)) == .stopwatch
    }

    private var shownSeconds: Int {
        if isStarting { return service.timerState.startingSec }
        if isStopwatch { return isIdle ? 0 : service.timerState.elapsedSec }
        if isIdle {
            if let startTarget {
                return service.durationSec(for: startTarget.id)
            }
            return service.preferredDurationSec
        }
        return service.timerState.remainingSec
    }

    private var dotColor: Color {
        if isStarting || isPaused { return FocusTheme.pauseAccent }
        if isRunning && isBreak { return FocusTheme.breakAccent }
        if isRunning { return FocusTheme.primary }
        return FocusTheme.textMuted
    }

    var body: some View {
        HStack(spacing: 6) {
            Button(action: onOpenFocus) {
                HStack(spacing: 6) {
                    BreathingDot(color: dotColor, breathing: isRunning)
                    if isStarting {
                        Text("Starting in \(shownSeconds)s")
                            .font(.system(size: 11.5, weight: .semibold, design: .monospaced))
                            .monospacedDigit()
                            .foregroundStyle(FocusTheme.text)
                    } else if isIdle {
                        Text(FocusTaskQueries.formattedClock(seconds: shownSeconds))
                            .font(.system(size: 11.5, weight: .medium, design: .monospaced))
                            .monospacedDigit()
                            .foregroundStyle(FocusTheme.textMuted)
                    } else {
                        Text(FocusTaskQueries.formattedClock(seconds: shownSeconds))
                            .font(.system(size: 11.5, weight: .semibold, design: .monospaced))
                            .monospacedDigit()
                            .foregroundStyle(FocusTheme.text)
                        if let task = FocusTaskQueries.activeTask(in: service), !isBreak {
                            Text(task.title)
                                .font(.system(size: 11))
                                .foregroundStyle(FocusTheme.textMuted)
                                .lineLimit(1)
                                .frame(maxWidth: 120, alignment: .leading)
                        } else if isBreak {
                            Text("Break")
                                .font(.system(size: 11))
                                .foregroundStyle(FocusTheme.breakAccent)
                        }
                    }
                }
            }
            .buttonStyle(.plain)
            .help("Open Pomodoro view (⌘4)")
            .accessibilityLabel("Timer status. Open Pomodoro view.")

            Button {
                if isRunning {
                    service.pauseTimer()
                } else if isPaused {
                    service.resumeTimer()
                } else if isStarting {
                    service.resetTimer()
                } else {
                    service.startTimer(taskId: startTarget?.id)
                }
            } label: {
                Image(systemName: isRunning ? "pause.fill" : (isStarting ? "xmark" : "play.fill"))
                    .font(.system(size: 9.5, weight: .bold))
                    .foregroundStyle(isRunning ? FocusTheme.text : FocusTheme.primary)
                    .frame(width: 22, height: 22)
                    .background(
                        RoundedRectangle(cornerRadius: 5, style: .continuous)
                            .fill(isRunning ? FocusTheme.surfaceSubtle : FocusTheme.primaryContainer)
                    )
            }
            .buttonStyle(.plain)
            .accessibilityLabel(isRunning ? "Pause timer" : (isPaused ? "Resume timer" : (isStarting ? "Cancel timer" : "Start focus")))
            .help(isRunning ? "Pause (Space)" : (isPaused ? "Resume (Space)" : (isStarting ? "Cancel" : "Start focus")))
        }
        .padding(.leading, 9)
        .padding(.trailing, 4)
        .padding(.vertical, 4)
        .background(
            RoundedRectangle(cornerRadius: 8, style: .continuous)
                .fill(FocusTheme.surfaceSubtle.opacity(0.65))
        )
        .overlay(
            RoundedRectangle(cornerRadius: 8, style: .continuous)
                .strokeBorder(contrast == .increased ? FocusTheme.outlineStrong : FocusTheme.outline, lineWidth: 1)
        )
    }
}
