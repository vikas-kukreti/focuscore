import AppKit
import SwiftUI

/// The 360 pt menu-bar popover.
///
/// v2 keeps one vertical rhythm on every platform: header, hero timer card,
/// inline quick add, `Today | All`, hairline task list, honest footer.
/// Task Detail and Timebox push cleanly inside the same 360 pt frame.
struct MenuBarView: View {
    @EnvironmentObject var service: FocusCoreService
    @EnvironmentObject var coordinator: PopoverCoordinator
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var focusQuickAddOnAppear: Bool = false

    @State private var route: PopoverRoute = .main
    @State private var quickAddTitle = ""
    @State private var quickAddRepeat = "none"
    @State private var scope: TaskScope = .today
    @State private var selectedTaskId: UUID?
    @State private var pendingDelete: TaskModel?
    @State private var showingSettings = false
    @State private var toastMessage: String?
    @State private var toastSeq = 0
    @FocusState private var quickAddFocused: Bool

    private enum PopoverRoute: Equatable {
        case main
        case detail(UUID)
        case timebox
    }

    private enum TaskScope: String, CaseIterable, Identifiable {
        case today = "Today"
        case all = "All"
        var id: String { rawValue }
    }

    private var activeTask: TaskModel? {
        guard let id = service.timerState.taskId else { return nil }
        return service.tasks.first { $0.id == id }
    }

    private var topLevelTasks: [TaskModel] {
        service.tasks.filter { $0.deletedAt == nil && $0.parentId == nil }
    }

    private var subtaskCounts: [UUID: (done: Int, total: Int)] {
        var counts: [UUID: (Int, Int)] = [:]
        for task in service.tasks where task.deletedAt == nil {
            guard let parentId = task.parentId else { continue }
            let cur = counts[parentId] ?? (0, 0)
            counts[parentId] = (cur.0 + (task.status == "done" ? 1 : 0), cur.1 + 1)
        }
        return counts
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
    private var isStopwatch: Bool {
        (isIdle ? service.preferredMode : (service.timerState.mode ?? service.preferredMode)) == .stopwatch
    }

    private var shownSeconds: Int {
        if isStarting { return service.timerState.startingSec }
        if isStopwatch { return isIdle ? 0 : service.timerState.elapsedSec }
        if isIdle { return service.preferredDurationSec }
        return service.timerState.remainingSec
    }

    private var progress: Double {
        guard !isIdle, !isStopwatch else { return 0 }
        let total = service.timerState.remainingSec + service.timerState.elapsedSec
        guard total > 0 else { return 0 }
        return min(max(Double(service.timerState.elapsedSec) / Double(total), 0), 1)
    }

    private var visibleTasks: [TaskModel] {
        let filtered: [TaskModel]
        switch scope {
        case .today:
            let cal = Calendar.current
            filtered = topLevelTasks.filter {
                guard let date = $0.scheduledDate else { return true }
                return cal.isDateInToday(date)
            }
        case .all:
            filtered = topLevelTasks
        }
        return filtered.sorted { lhs, rhs in
            let lhsDone = lhs.status == "done"
            let rhsDone = rhs.status == "done"
            if lhsDone != rhsDone { return !lhsDone }
            return (lhs.sortOrder, lhs.title.lowercased()) < (rhs.sortOrder, rhs.title.lowercased())
        }
    }

    private var openCount: Int { visibleTasks.filter { $0.status != "done" }.count }

    var body: some View {
        ZStack(alignment: .bottom) {
            VStack(spacing: 0) {
                header
                Rectangle()
                    .fill(FocusTheme.outline)
                    .frame(height: 1)

                switch route {
                case .main:
                    mainContent
                case .detail(let taskId):
                    TaskDetailPopoverView(
                        taskId: taskId,
                        onBack: { navigate(to: .main) },
                        onDelete: { task in pendingDelete = task },
                        onToast: showToast,
                        onOpenTimebox: { navigate(to: .timebox) }
                    )
                    .environmentObject(service)
                    .frame(height: 492)
                case .timebox:
                    TimeboxPopoverView(
                        onBack: { navigate(to: .main) },
                        onToast: showToast
                    )
                    .environmentObject(service)
                    .frame(height: 492)
                }

                Rectangle()
                    .fill(FocusTheme.outline)
                    .frame(height: 1)
                footer
            }
            .frame(width: 360)
            .background(FocusTheme.bg)

            if let toastMessage {
                Text(toastMessage)
                    .font(.system(size: 11.5, weight: .medium))
                    .foregroundStyle(FocusTheme.text)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 7)
                    .background(
                        RoundedRectangle(cornerRadius: 8, style: .continuous)
                            .fill(FocusTheme.surface)
                            .shadow(color: Color.black.opacity(0.18), radius: 6, y: 2)
                    )
                    .overlay(
                        RoundedRectangle(cornerRadius: 8, style: .continuous)
                            .strokeBorder(FocusTheme.outline, lineWidth: 1)
                    )
                    .padding(.bottom, 40)
                    .transition(reduceMotion ? .opacity : .opacity.combined(with: .offset(y: 4)))
            }
        }
        .onExitCommand {
            if isStarting {
                service.resetTimer()
            } else if route != .main {
                navigate(to: .main)
            }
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
                    if case .detail(let detailId) = route, detailId == task.id {
                        navigate(to: .main)
                    }
                    Task { await service.deleteTask(task: task) }
                    showToast("Task deleted.")
                }
                pendingDelete = nil
            }
        } message: {
            Text(pendingDelete.map {
                "Delete “\($0.title)”? This cannot be undone."
            } ?? "")
        }
        .onAppear {
            Task {
                await service.refreshTasks()
                await service.refreshTimeEntries()
            }
            if focusQuickAddOnAppear {
                quickAddFocused = true
            }
        }
        .task(id: toastSeq) {
            guard toastMessage != nil else { return }
            try? await Swift.Task.sleep(nanoseconds: 2_400_000_000)
            if !Swift.Task.isCancelled {
                if reduceMotion {
                    toastMessage = nil
                } else {
                    withAnimation(.easeOut(duration: 0.14)) { toastMessage = nil }
                }
            }
        }
    }

    private var mainContent: some View {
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
    }

    private func navigate(to next: PopoverRoute) {
        if reduceMotion {
            route = next
        } else {
            withAnimation(.easeOut(duration: 0.16)) { route = next }
        }
    }

    private func showToast(_ message: String) {
        toastSeq += 1
        if reduceMotion {
            toastMessage = message
        } else {
            withAnimation(.easeOut(duration: 0.18)) { toastMessage = message }
        }
    }

    private var contentHeight: CGFloat {
        let rows = visibleTasks.count
        let listHeight = visibleTasks.isEmpty ? 86 : CGFloat(min(rows, 5)) * 47
        return min(540, 312 + listHeight)
    }

    // MARK: Header

    private var header: some View {
        let focusedMin = service.todayFocusedSeconds / 60
        let dateText = Date.now.formatted(.dateTime.weekday(.abbreviated).month(.abbreviated).day())
        return HStack(spacing: 9) {
            FocusMark(size: 24)
            VStack(alignment: .leading, spacing: 0) {
                Text("FocusCore")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(FocusTheme.text)
                Text(focusedMin > 0 ? "\(dateText) · \(focusedMin)m focused" : dateText)
                    .font(.system(size: 10.5))
                    .foregroundStyle(FocusTheme.textMuted)
                    .monospacedDigit()
            }
            Spacer(minLength: 6)
            syncChip
            Button {
                showingSettings = true
            } label: {
                Image(systemName: "gearshape")
                    .font(.system(size: 12.5, weight: .medium))
                    .foregroundStyle(FocusTheme.textMuted)
                    .frame(width: 28, height: 28)
                    .background(
                        RoundedRectangle(cornerRadius: FocusTheme.buttonRadius, style: .continuous)
                            .fill(FocusTheme.surfaceSubtle)
                    )
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Settings")
            .help("Sync and startup settings")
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
        .accessibilityLabel("Sync status: \(syncLabel)")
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
                HStack(alignment: .firstTextBaseline) {
                    Text(formatted(seconds: shownSeconds))
                        .font(.system(size: 36, weight: .bold, design: .monospaced))
                        .tracking(-0.8)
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
            HStack(spacing: 3) {
                Text(service.preferredMode == .stopwatch
                     ? "Stopwatch"
                     : "\(service.preferredDurationSec / 60)m")
                    .font(.system(size: 10.5, weight: .medium))
                Image(systemName: "chevron.down")
                    .font(.system(size: 8.5, weight: .semibold))
            }
            .foregroundStyle(FocusTheme.textMuted)
            .padding(.horizontal, 7)
            .padding(.vertical, 3.5)
            .background(
                RoundedRectangle(cornerRadius: 5, style: .continuous)
                    .fill(FocusTheme.surfaceSubtle)
            )
        }
        .menuStyle(.borderlessButton)
        .menuIndicator(.hidden)
        .fixedSize()
        .accessibilityLabel("Session length and mode")
    }

    private var controls: some View {
        HStack(spacing: 6) {
            if isStarting {
                Button("Cancel") { service.resetTimer() }
                    .buttonStyle(FocusSecondaryButtonStyle())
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
                .buttonStyle(FocusPrimaryButtonStyle())
            }

            if isRunning {
                Button {
                    service.pauseTimer()
                } label: {
                    Label("Pause", systemImage: "pause.fill")
                }
                .buttonStyle(FocusSecondaryButtonStyle())
            }

            if isPaused {
                Button("Reset") {
                    service.resetTimer()
                    showToast("Timer reset.")
                }
                .buttonStyle(FocusSecondaryButtonStyle())
            }

            if !isIdle && !isStarting {
                Button {
                    service.stopTimer()
                } label: {
                    Label("Stop", systemImage: "stop.fill")
                }
                .buttonStyle(FocusSecondaryButtonStyle())
            }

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
                        .padding(.horizontal, 7)
                        .padding(.vertical, 3.5)
                        .background(
                            RoundedRectangle(cornerRadius: 5, style: .continuous)
                                .fill(
                                    service.breakLengthSec == seconds
                                        ? FocusTheme.primaryContainer
                                        : Color.clear
                                )
                        )
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .disabled(isRunning || isStarting)
                .accessibilityLabel(seconds == 0 ? "No breaks" : "\(seconds / 60)-minute break")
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
            RepeatChip(selected: $quickAddRepeat)
            if !quickAddTitle.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                Button("Add") { addTask() }
                    .buttonStyle(FocusPrimaryButtonStyle())
            }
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
        if let createdId = service.quickAdd(
            title: title,
            repeatRule: quickAddRepeat,
            scheduledToday: scope == .today
        ) {
            selectedTaskId = createdId
        }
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
                    if reduceMotion {
                        scope = item
                    } else {
                        withAnimation(.easeOut(duration: 0.14)) { scope = item }
                    }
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
                    subtaskCounts: subtaskCounts[task.id],
                    isActive: service.timerState.taskId == task.id,
                    isSelected: selectedTaskId == task.id,
                    onSelect: {
                        selectedTaskId = task.id
                    },
                    onOpenDetail: {
                        selectedTaskId = task.id
                        navigate(to: .detail(task.id))
                    },
                    onFocus: {
                        selectedTaskId = task.id
                        service.startTimer(taskId: task.id)
                    },
                    onToggle: {
                        let done = task.status != "done"
                        let repeating = done && task.repeatRule != "none"
                        Task {
                            let nextDate = await service.setDone(task: task, done: done)
                            if repeating {
                                showToast(Self.advanceLabel(nextDate))
                            }
                        }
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
            Text("Nothing scheduled")
                .font(.system(size: 12, weight: .medium))
                .foregroundStyle(FocusTheme.textMuted)
            Text(scope == .today && !topLevelTasks.isEmpty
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
            Button {
                showingSettings = true
            } label: {
                HStack(spacing: 5) {
                    Circle()
                        .fill(footerDot)
                        .frame(width: 6, height: 6)
                    Text(footerText)
                        .font(.system(size: 10))
                        .foregroundStyle(FocusTheme.textMuted)
                        .lineLimit(1)
                        .truncationMode(.tail)
                }
            }
            .buttonStyle(.plain)

            Spacer(minLength: 6)

            Button(route == .timebox ? "Tasks" : "Timebox") {
                navigate(to: route == .timebox ? .main : .timebox)
            }
            .buttonStyle(.plain)
            .font(.system(size: 10, weight: .medium))
            .foregroundStyle(FocusTheme.primary)

            Text("·")
                .font(.system(size: 10))
                .foregroundStyle(FocusTheme.textMuted)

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
        case .disconnected: return FocusTheme.pauseAccent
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

    private static func advanceLabel(_ nextDate: Date?) -> String {
        guard let nextDate else { return "Advanced to Tomorrow" }
        let cal = Calendar.current
        if cal.isDateInTomorrow(nextDate) { return "Advanced to Tomorrow" }
        let formatted = nextDate.formatted(.dateTime.weekday(.abbreviated).month(.abbreviated).day())
        return "Advanced to \(formatted)"
    }
}

// MARK: - Task row

private struct TaskRow: View {
    let task: TaskModel
    let subtaskCounts: (done: Int, total: Int)?
    let isActive: Bool
    let isSelected: Bool
    let onSelect: () -> Void
    let onOpenDetail: () -> Void
    let onFocus: () -> Void
    let onToggle: () -> Void
    let onDelete: () -> Void

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var hovering = false

    private var isDone: Bool { task.status == "done" }
    private var showActions: Bool { hovering || isActive || isSelected }
    private var highlighted: Bool { isActive || isSelected }

    var body: some View {
        HStack(spacing: 4) {
            Button(action: onToggle) {
                FocusCheckbox(isDone: isDone)
                    .frame(width: 26, height: 26)
                    .contentShape(Rectangle())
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

            HStack(spacing: 4) {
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
        .padding(.leading, 9)
        .padding(.trailing, 10)
        .padding(.vertical, 5)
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
        .onTapGesture(count: 2) { onOpenDetail() }
        .onTapGesture(perform: onSelect)
        .contextMenu {
            Button(action: onFocus) {
                Label("Start focus", systemImage: "play.fill")
            }
            .disabled(isDone)
            Button(action: onOpenDetail) {
                Label("Edit details…", systemImage: "square.and.pencil")
            }
            Divider()
            Button(role: .destructive, action: onDelete) {
                Label("Delete task", systemImage: "trash")
            }
        }
    }

    private var detailText: String? {
        var parts: [String] = []
        let repeatLabel = RepeatChip.label(for: task.repeatRule)
        if !repeatLabel.isEmpty { parts.append(repeatLabel) }
        if let startMin = task.timeboxStartMin {
            parts.append(String(format: "%d:%02d", startMin / 60, startMin % 60)
                + (task.timeboxDurationMin.map { " · \($0)m" } ?? ""))
        }
        if let subtaskCounts, subtaskCounts.total > 0 {
            parts.append("\(subtaskCounts.done)/\(subtaskCounts.total)")
        }
        if !task.notes.isEmpty { parts.append(task.notes.replacingOccurrences(of: "\n", with: " ")) }
        if parts.isEmpty, let day = task.scheduledDate {
            parts.append(day.formatted(date: .abbreviated, time: .omitted))
        }
        return parts.isEmpty ? nil : parts.joined(separator: " · ")
    }
}

// MARK: - Task Detail Subview (inside 360 pt popover)

private struct TaskDetailPopoverView: View {
    @EnvironmentObject var service: FocusCoreService

    let taskId: UUID
    let onBack: () -> Void
    let onDelete: (TaskModel) -> Void
    let onToast: (String) -> Void
    let onOpenTimebox: () -> Void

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
            VStack(alignment: .leading, spacing: 12) {
                HStack(spacing: 8) {
                    Button {
                        onBack()
                    } label: {
                        Label("Back", systemImage: "chevron.left")
                    }
                    .buttonStyle(FocusSecondaryButtonStyle())

                    Spacer()

                    if let task, task.status != "done" {
                        Button("Complete") {
                            Task {
                                let next = await service.setDone(task: task, done: true)
                                if task.repeatRule != "none" {
                                    onToast(next.map {
                                        Calendar.current.isDateInTomorrow($0)
                                            ? "Advanced to Tomorrow"
                                            : "Advanced to \($0.formatted(.dateTime.weekday(.abbreviated).month(.abbreviated).day()))"
                                    } ?? "Advanced to Tomorrow")
                                } else {
                                    onToast("Completed.")
                                }
                            }
                        }
                        .buttonStyle(FocusSecondaryButtonStyle())
                    }

                    if let task {
                        Button {
                            onDelete(task)
                        } label: {
                            Image(systemName: "trash")
                                .foregroundStyle(FocusTheme.errorAccent)
                        }
                        .buttonStyle(FocusSecondaryButtonStyle())
                        .accessibilityLabel("Delete task")
                    }
                }

                if let task {
                    // Pomodoro length & primary Start action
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
                        HStack(spacing: 6) {
                            ForEach([15, 25, 45, 60], id: \.self) { mins in
                                let sec = mins * 60
                                Button {
                                    durationSec = sec
                                    service.setDurationSec(sec, for: task.id)
                                } label: {
                                    Text("\(mins)m")
                                        .font(.system(size: 11, weight: .medium))
                                        .foregroundStyle(durationSec == sec ? FocusTheme.onPrimaryContainer : FocusTheme.textMuted)
                                        .padding(.horizontal, 10)
                                        .padding(.vertical, 4)
                                        .background(
                                            RoundedRectangle(cornerRadius: 6, style: .continuous)
                                                .fill(durationSec == sec ? FocusTheme.primaryContainer : FocusTheme.surfaceSubtle)
                                        )
                                }
                                .buttonStyle(.plain)
                            }
                            Spacer()
                        }
                        Button {
                            Task {
                                await saveChanges(silent: true)
                                service.startTimer(taskId: task.id, mode: .pomodoro, totalSeconds: durationSec)
                                onBack()
                            }
                        } label: {
                            Text("Start \(durationSec / 60)m focus")
                                .frame(maxWidth: .infinity)
                        }
                        .buttonStyle(FocusPrimaryButtonStyle())
                        .disabled(task.status == "done")
                    }
                    .padding(11)
                    .background(
                        RoundedRectangle(cornerRadius: FocusTheme.cardRadius, style: .continuous)
                            .fill(FocusTheme.surface)
                    )
                    .overlay(
                        RoundedRectangle(cornerRadius: FocusTheme.cardRadius, style: .continuous)
                            .strokeBorder(FocusTheme.outline, lineWidth: 1)
                    )

                    // Repeat rule
                    VStack(alignment: .leading, spacing: 6) {
                        Text("Repeat")
                            .font(.system(size: 10.5, weight: .semibold))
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

                    // Title & Notes
                    VStack(alignment: .leading, spacing: 6) {
                        Text("Title")
                            .font(.system(size: 10.5, weight: .semibold))
                            .foregroundStyle(FocusTheme.textMuted)
                        TextField("Task title", text: $title)
                            .focusField()

                        Text("Notes")
                            .font(.system(size: 10.5, weight: .semibold))
                            .foregroundStyle(FocusTheme.textMuted)
                            .padding(.top, 2)
                        TextEditor(text: $notes)
                            .font(.system(size: 12))
                            .scrollContentBackground(.hidden)
                            .foregroundStyle(FocusTheme.text)
                            .padding(6)
                            .frame(minHeight: 68, maxHeight: 96)
                            .background(
                                RoundedRectangle(cornerRadius: FocusTheme.fieldRadius, style: .continuous)
                                    .fill(FocusTheme.surface)
                            )
                            .overlay(
                                RoundedRectangle(cornerRadius: FocusTheme.fieldRadius, style: .continuous)
                                    .strokeBorder(FocusTheme.outline, lineWidth: 1)
                            )
                    }

                    // Timebox line
                    HStack {
                        if let start = task.timeboxStartMin {
                            Text("Timebox: \(String(format: "%02d:%02d", start / 60, start % 60)) · \(task.timeboxDurationMin ?? 30)m")
                                .font(.system(size: 11, design: .monospaced))
                                .foregroundStyle(FocusTheme.textMuted)
                            Spacer()
                            Button("Clear") {
                                Task {
                                    await service.setTimebox(taskId: task.id, startMin: -1)
                                    onToast("Timebox cleared.")
                                }
                            }
                            .buttonStyle(FocusSecondaryButtonStyle())
                        } else {
                            Text("Not timeboxed")
                                .font(.system(size: 11))
                                .foregroundStyle(FocusTheme.textMuted)
                            Spacer()
                            Button("Schedule") { onOpenTimebox() }
                                .buttonStyle(FocusSecondaryButtonStyle())
                        }
                    }

                    // Subtasks
                    VStack(alignment: .leading, spacing: 6) {
                        HStack {
                            Text("Subtasks")
                                .font(.system(size: 10.5, weight: .semibold))
                                .foregroundStyle(FocusTheme.textMuted)
                            Spacer()
                            if !subtasks.isEmpty {
                                Text("\(subtasks.filter { $0.status == "done" }.count)/\(subtasks.count)")
                                    .font(.system(size: 10))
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
                                        .font(.system(size: 12))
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
                                    .focusField()
                                    .onSubmit { addSubtask() }
                                Button("Add") { addSubtask() }
                                    .buttonStyle(FocusSecondaryButtonStyle())
                                    .disabled(newSubtaskTitle.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                            }
                        }
                    }

                    Button {
                        Task { await saveChanges(silent: false) }
                    } label: {
                        Text("Save changes")
                            .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(FocusPrimaryButtonStyle())
                } else {
                    Text("Task not found.")
                        .font(.system(size: 12))
                        .foregroundStyle(FocusTheme.textMuted)
                }
            }
            .padding(14)
        }
        .scrollIndicators(.never)
        .onAppear { syncFieldsFromTask() }
        .onChange(of: taskId) { _ in syncFieldsFromTask() }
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

// MARK: - Timebox Subview (06:00–23:00, 30-minute slots)

private struct TimeboxPopoverView: View {
    @EnvironmentObject var service: FocusCoreService

    let onBack: () -> Void
    let onToast: (String) -> Void

    private var openTasks: [TaskModel] {
        service.tasks
            .filter { $0.deletedAt == nil && $0.parentId == nil && $0.status != "done" }
            .sorted { ($0.sortOrder, $0.title.lowercased()) < ($1.sortOrder, $1.title.lowercased()) }
    }

    private var scheduledToday: [TaskModel] {
        let cal = Calendar.current
        return service.tasks.filter {
            guard $0.deletedAt == nil && $0.parentId == nil && $0.timeboxStartMin != nil else { return false }
            guard let day = $0.scheduledDate else { return true }
            return cal.isDateInToday(day)
        }
    }

    private var nowMinutes: Int {
        let comps = Calendar.current.dateComponents([.hour, .minute], from: Date())
        return (comps.hour ?? 0) * 60 + (comps.minute ?? 0)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Button {
                    onBack()
                } label: {
                    Label("Back", systemImage: "chevron.left")
                }
                .buttonStyle(FocusSecondaryButtonStyle())

                Spacer()

                Text("06:00–23:00")
                    .font(.system(size: 10.5, design: .monospaced))
                    .foregroundStyle(FocusTheme.textMuted)
            }

            VStack(alignment: .leading, spacing: 2) {
                Text("Timebox")
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(FocusTheme.text)
                Text("30-minute blocks · Tap a slot to assign")
                    .font(.system(size: 11))
                    .foregroundStyle(FocusTheme.textMuted)
            }

            ScrollView {
                VStack(spacing: 4) {
                    ForEach(Array(stride(from: 6 * 60, through: 23 * 60, by: 30)), id: \.self) { slotMin in
                        let isNow = nowMinutes >= slotMin && nowMinutes < slotMin + 30
                        let owner = scheduledToday.first { $0.timeboxStartMin == slotMin }
                        Menu {
                            if let owner {
                                Button("Clear “\(owner.title)”") {
                                    Task {
                                        await service.setTimebox(taskId: owner.id, startMin: -1)
                                        onToast("Cleared \(slotLabel(slotMin)).")
                                    }
                                }
                                Divider()
                            }
                            if openTasks.isEmpty {
                                Button("Add a task first to assign") {}
                                    .disabled(true)
                            } else {
                                ForEach(openTasks.prefix(12)) { task in
                                    Button(task.title) {
                                        Task {
                                            await service.setTimebox(taskId: task.id, startMin: slotMin, durationMin: 30)
                                            onToast("Scheduled at \(slotLabel(slotMin)).")
                                        }
                                    }
                                }
                            }
                        } label: {
                            HStack(spacing: 8) {
                                Text(slotLabel(slotMin))
                                    .font(.system(size: 11, design: .monospaced))
                                    .foregroundStyle(isNow ? FocusTheme.onPrimaryContainer : FocusTheme.textMuted)
                                    .frame(width: 40, alignment: .leading)

                                Circle()
                                    .fill(isNow ? FocusTheme.primary : FocusTheme.outline)
                                    .frame(width: 6, height: 6)

                                Text(owner?.title ?? "Free")
                                    .font(.system(size: 12, weight: owner != nil ? .medium : .regular))
                                    .foregroundStyle(
                                        isNow ? FocusTheme.onPrimaryContainer
                                            : owner != nil ? FocusTheme.text : FocusTheme.textMuted
                                    )
                                    .lineLimit(1)

                                Spacer()

                                Text(isNow ? "Now · 30m" : (owner != nil ? "30m" : ""))
                                    .font(.system(size: 10))
                                    .foregroundStyle(isNow ? FocusTheme.onPrimaryContainer : FocusTheme.textMuted)
                            }
                            .padding(.horizontal, 10)
                            .padding(.vertical, 8)
                            .background(
                                RoundedRectangle(cornerRadius: 7, style: .continuous)
                                    .fill(isNow ? FocusTheme.primaryContainer : (owner != nil ? FocusTheme.surface : Color.clear))
                            )
                            .overlay(
                                RoundedRectangle(cornerRadius: 7, style: .continuous)
                                    .strokeBorder(
                                        isNow ? FocusTheme.primary.opacity(0.5)
                                            : (owner != nil ? FocusTheme.outline : Color.clear),
                                        lineWidth: 1
                                    )
                            )
                            .contentShape(Rectangle())
                        }
                        .menuStyle(.borderlessButton)
                        .menuIndicator(.hidden)
                    }
                }
            }
            .scrollIndicators(.never)
        }
        .padding(14)
    }

    private func slotLabel(_ min: Int) -> String {
        String(format: "%02d:%02d", min / 60, min % 60)
    }
}

// MARK: - Recurrence picker

/// Compact repeat chip used by inline quick add. Tapping cycles through rules
/// one-handedly; right-click opens the full menu.
private struct RepeatChip: View {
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
        Button {
            let idx = Self.options.firstIndex(of: selected) ?? 0
            selected = Self.options[(idx + 1) % Self.options.count]
        } label: {
            HStack(spacing: 3) {
                Image(systemName: "repeat")
                    .font(.system(size: 9, weight: .medium))
                Text(Self.compactLabel(for: selected))
                    .font(.system(size: 10, weight: .medium))
            }
            .foregroundStyle(selected == "none" ? FocusTheme.textMuted : FocusTheme.onPrimaryContainer)
            .padding(.horizontal, 7)
            .padding(.vertical, 3.5)
            .background(
                RoundedRectangle(cornerRadius: 5, style: .continuous)
                    .fill(selected == "none" ? FocusTheme.surfaceSubtle : FocusTheme.primaryContainer)
            )
        }
        .buttonStyle(.plain)
        .contextMenu {
            ForEach(Self.options, id: \.self) { rule in
                Button {
                    selected = rule
                } label: {
                    Text(rule == "none" ? "No repeat" : Self.compactLabel(for: rule))
                }
            }
        }
        .accessibilityLabel("Repeat rule: \(Self.compactLabel(for: selected)). Click to cycle.")
        .help("Repeat: \(Self.compactLabel(for: selected)). Click to cycle.")
    }
}
