import SwiftUI

/// Dedicated Pomodoro workspace showing an expanded timer card, session mode/break
/// controls, today's focused summary, and quick task switching when idle.
struct FocusView: View {
    @EnvironmentObject var service: FocusCoreService
    @EnvironmentObject var nav: AppNavigationState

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

    private var todaySessionsCount: Int {
        let cal = Calendar.current
        return service.timeEntries.filter { cal.isDateInToday($0.endedAt) }.count
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            header
                .padding(.horizontal, 22)
                .padding(.top, 18)
                .padding(.bottom, 14)

            Rectangle()
                .fill(FocusTheme.outline)
                .frame(height: 1)

            ScrollView {
                VStack(alignment: .leading, spacing: 18) {
                    TimerCardView(
                        style: .expanded,
                        startTarget: startTarget,
                        onToast: onToast
                    )

                    summaryCard

                    if service.timerState.kind == .idle && !openCandidates.isEmpty {
                        upNextCard
                    }
                }
                .frame(maxWidth: 600, alignment: .leading)
                .padding(24)
                .frame(maxWidth: .infinity, alignment: .center)
            }
            .scrollIndicators(.never)
        }
    }

    private var header: some View {
        HStack(alignment: .center) {
            VStack(alignment: .leading, spacing: 2) {
                Text("Pomodoro")
                    .font(.system(size: 18, weight: .semibold))
                    .foregroundStyle(FocusTheme.text)
                Text("One thing at a time.")
                    .font(.system(size: 11.5))
                    .foregroundStyle(FocusTheme.textMuted)
            }
            Spacer()
            Button("View Today") {
                nav.selectDestination(.today)
            }
            .buttonStyle(.bordered)
            .controlSize(.small)
        }
    }

    private var summaryCard: some View {
        let todaySummary = FocusTaskQueries.formattedDurationSummary(seconds: service.todayFocusedSeconds)
        return HStack(spacing: 16) {
            VStack(alignment: .leading, spacing: 2) {
                Text("TODAY'S FOCUS")
                    .font(.system(size: 10, weight: .semibold))
                    .tracking(0.7)
                    .foregroundStyle(FocusTheme.textMuted)
                Text(todaySummary)
                    .font(.system(size: 20, weight: .semibold, design: .monospaced))
                    .monospacedDigit()
                    .foregroundStyle(FocusTheme.text)
            }

            Rectangle()
                .fill(FocusTheme.outline)
                .frame(width: 1, height: 32)

            VStack(alignment: .leading, spacing: 2) {
                Text("SESSIONS LOGGED")
                    .font(.system(size: 10, weight: .semibold))
                    .tracking(0.7)
                    .foregroundStyle(FocusTheme.textMuted)
                Text("\(todaySessionsCount)")
                    .font(.system(size: 20, weight: .semibold, design: .monospaced))
                    .monospacedDigit()
                    .foregroundStyle(FocusTheme.text)
            }

            Spacer(minLength: 0)

            Text(service.breakLengthSec == 0
                 ? "No breaks"
                 : "\(service.breakLengthSec / 60)m breaks")
                .font(.system(size: 11, weight: .medium))
                .foregroundStyle(FocusTheme.textMuted)
                .padding(.horizontal, 9)
                .padding(.vertical, 5)
                .background(
                    RoundedRectangle(cornerRadius: 6, style: .continuous)
                        .fill(FocusTheme.surfaceSubtle.opacity(0.75))
                )
        }
        .padding(16)
        .focusCard()
    }

    private var upNextCard: some View {
        let preview = Array(openCandidates.prefix(4).enumerated())
        return VStack(alignment: .leading, spacing: 8) {
            Text("CHOOSE A TASK TO FOCUS ON")
                .font(.system(size: 10, weight: .semibold))
                .tracking(0.7)
                .foregroundStyle(FocusTheme.textMuted)

            VStack(spacing: 0) {
                ForEach(preview, id: \.element.id) { index, task in
                    let isSelected = startTarget?.id == task.id
                    HStack(spacing: 10) {
                        Image(systemName: isSelected ? "largecircle.fill.circle" : "circle")
                            .font(.system(size: 12.5))
                            .foregroundStyle(isSelected ? FocusTheme.primary : FocusTheme.textMuted)

                        Text(task.title)
                            .font(.system(size: 13, weight: isSelected ? .semibold : .medium))
                            .foregroundStyle(FocusTheme.text)
                            .lineLimit(1)
                            .truncationMode(.middle)

                        Spacer(minLength: 8)

                        let taskDurationMin = max(1, service.durationSec(for: task.id) / 60)
                        let candidateDetail = task.scheduledTimeMin.map {
                            "\(TaskScheduleFormat.timeString(minutes: $0)) · \(taskDurationMin)m"
                        } ?? "\(taskDurationMin)m"
                        Text(candidateDetail)
                            .font(.system(size: 11, weight: .medium, design: .monospaced))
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
                    .padding(.horizontal, 12)
                    .padding(.vertical, 8)
                    .contentShape(Rectangle())
                    .onTapGesture {
                        nav.selectedTaskId = task.id
                    }

                    if index < preview.count - 1 {
                        Rectangle()
                            .fill(FocusTheme.outline)
                            .frame(height: 1)
                            .padding(.leading, 12)
                    }
                }
            }
            .focusCard()
        }
    }
}
