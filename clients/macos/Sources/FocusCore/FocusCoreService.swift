import Cocoa
import Foundation

// MARK: - Data models

public enum TimerMode: String, Codable, Sendable, CaseIterable {
    case pomodoro  = "Pomodoro"
    case stopwatch = "Stopwatch"
}

public enum TimerKind: String, Codable, Sendable {
    case idle, starting, running, paused
}

public struct TimerState: Codable, Sendable, Equatable {
    public var kind: TimerKind
    public var taskId: UUID?
    public var mode: TimerMode?
    public var remainingSec: Int
    public var elapsedSec: Int
    public var phase: String
    public var startingSec: Int
    public var breakLengthSec: Int
    public var updatedAt: Int64

    public static let idle = TimerState(
        kind: .idle,
        taskId: nil,
        mode: nil,
        remainingSec: 0,
        elapsedSec: 0,
        phase: "work",
        startingSec: 0,
        breakLengthSec: 300,
        updatedAt: 0
    )
}

// Renamed from `Task` to `TaskModel` to avoid conflict with Swift Concurrency `Task`
public struct TaskModel: Identifiable, Codable, Sendable, Equatable {
    public var id: UUID
    public var parentId: UUID?
    public var title: String
    public var notes: String
    public var status: String
    public var scheduledDate: Date?
    public var scheduledTimeMin: Int?
    public var durationMin: Int?
    public var reminderEnabled: Bool
    public var reminderTimeMin: Int?
    public var reminderOffsetMin: Int
    public var snoozedUntilMs: Int64?
    public var sortOrder: Int
    /// `none` | `daily` | `weekdays` | `weekly` | `monthly` | `yearly` | `custom`
    public var repeatRule: String
    public var repeatInterval: Int
    public var repeatUnit: String
    public var repeatWeekdays: String
    public var createdAt: Date
    public var updatedAt: Date
    public var deletedAt: Date?
}

public struct TimeEntryModel: Identifiable, Codable, Sendable, Equatable {
    public var id: String
    public var taskId: UUID?
    public var mode: String
    public var startedAt: Date
    public var endedAt: Date
    public var durationSec: Int
}

// MARK: - FocusCoreService

private struct CoreTaskDTO: Decodable {
    let id: String
    let parent_id: String?
    let title: String
    let notes: String
    let status: String
    let scheduled_date: String?
    let scheduled_time_min: Int?
    let duration_min: Int?
    let reminder_enabled: Bool
    let reminder_time_min: Int?
    let reminder_offset_min: Int?
    let snoozed_until_ms: Int64?
    let sort_order: Int
    let repeat_rule: String?
    let repeat_interval: Int?
    let repeat_unit: String?
    let repeat_weekdays: String?
    let created_at: Int64
    let updated_at: Int64
    let deleted_at: Int64?
}

private struct CoreTimeEntryDTO: Decodable {
    let id: String
    let task_id: String
    let mode: String
    let started_at: Int64
    let ended_at: Int64
    let duration_sec: Int
}

public struct Celebration: Identifiable, Equatable {
    public enum Kind { case breakStarted, breakEnded, sessionEnded }
    public let id = UUID()
    public let kind: Kind
    public let quote: String
    public let detail: String?

    public init(kind: Kind, quote: String, detail: String? = nil) {
        self.kind = kind
        self.quote = quote
        self.detail = detail
    }

    public var title: String {
        switch kind {
        case .breakStarted: return "Break time"
        case .breakEnded:   return "Break complete"
        case .sessionEnded: return "Session complete"
        }
    }

    public var subtitle: String {
        if let detail { return detail }
        switch kind {
        case .breakStarted: return "Step away for a moment."
        case .breakEnded:   return "Ready for the next round?"
        case .sessionEnded: return "Nice work. Take a breath."
        }
    }
}

@MainActor
public final class FocusCoreService: ObservableObject {
    public static let shared = FocusCoreService()

    public enum SyncStatus: String, Sendable {
        case localOnly
        case disconnected
        case syncing
        case connected
        case error
    }

    @Published public private(set) var timerState: TimerState = .idle
    @Published public private(set) var tasks: [TaskModel] = []
    @Published public private(set) var timeEntries: [TimeEntryModel] = []
    @Published public private(set) var isOpen: Bool = false
    @Published public private(set) var syncStatus: SyncStatus = .localOnly
    @Published public private(set) var errorMessage: String? = nil
    @Published public private(set) var lastSyncAt: Date? = nil
    @Published public var celebration: Celebration? = nil
    @Published public var serverURL: String = ""
    @Published public var token: String = ""
    /// 0 = no breaks, otherwise 300 (5 min) or 600 (10 min).
    @Published public var breakLengthSec: Int = 5 * 60
    /// Preferred mode and Pomodoro length when starting a new session.
    @Published public var preferredMode: TimerMode = .pomodoro
    @Published public var preferredDurationSec: Int = 25 * 60

    private enum DefaultsKey {
        static let serverURL = "sync_base_url"
        static let token = "sync_token"
        static let breakLengthSec = "break_length_sec"
        static let preferredMode = "preferred_timer_mode"
        static let preferredDurationSec = "preferred_duration_sec"
        static let taskDurations = "task_durations_sec"
    }

    public var isSyncConfigured: Bool {
        !serverURL.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty &&
        !token.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    public var todayFocusedSeconds: Int {
        let cal = Calendar.current
        return timeEntries
            .filter { cal.isDateInToday($0.endedAt) }
            .reduce(0) { $0 + max(0, $1.durationSec) }
    }

    public func taskFocusedSeconds(_ taskId: UUID) -> Int {
        timeEntries
            .filter { $0.taskId == taskId }
            .reduce(0) { $0 + max(0, $1.durationSec) }
    }

    public func durationSec(for taskId: UUID) -> Int {
        if let durationMin = tasks.first(where: { $0.id == taskId && $0.deletedAt == nil })?.durationMin,
           durationMin > 0 {
            return durationMin * 60
        }
        let dict = UserDefaults.standard.dictionary(forKey: DefaultsKey.taskDurations) as? [String: Int]
        if let saved = dict?[taskId.uuidString], saved >= 60 {
            return saved
        }
        return preferredDurationSec
    }

    public func setDurationSec(_ seconds: Int, for taskId: UUID) {
        let clampedSec = max(60, seconds)
        var dict = (UserDefaults.standard.dictionary(forKey: DefaultsKey.taskDurations) as? [String: Int]) ?? [:]
        dict[taskId.uuidString] = clampedSec
        UserDefaults.standard.set(dict, forKey: DefaultsKey.taskDurations)
        if isOpen, let task = tasks.first(where: { $0.id == taskId && $0.deletedAt == nil }) {
            let mins = max(1, min(1440, (clampedSec + 30) / 60))
            Swift.Task {
                await setTaskSchedule(
                    taskId: taskId,
                    scheduledDate: task.scheduledDate,
                    scheduledTimeMin: task.scheduledTimeMin,
                    durationMin: mins
                )
            }
        }
        objectWillChange.send()
    }

    public func setPreferredSession(mode: TimerMode, durationSec: Int) {
        preferredMode = mode
        if durationSec >= 60 {
            preferredDurationSec = durationSec
        }
        let defaults = UserDefaults.standard
        defaults.set(mode == .stopwatch ? "stopwatch" : "pomodoro", forKey: DefaultsKey.preferredMode)
        defaults.set(preferredDurationSec, forKey: DefaultsKey.preferredDurationSec)
    }

    /// ~/Library/Application Support/FocusCore/focuscore.db
    public let dbURL: URL

    nonisolated(unsafe) private var pollTask: Swift.Task<Void, Never>?

    private init() {
        let defaults = UserDefaults.standard
        serverURL = defaults.string(forKey: DefaultsKey.serverURL) ?? ""
        token = defaults.string(forKey: DefaultsKey.token) ?? ""
        let savedBreak = defaults.object(forKey: DefaultsKey.breakLengthSec) as? Int
        breakLengthSec = savedBreak ?? 5 * 60
        preferredMode = defaults.string(forKey: DefaultsKey.preferredMode) == "stopwatch" ? .stopwatch : .pomodoro
        let savedDur = defaults.integer(forKey: DefaultsKey.preferredDurationSec)
        preferredDurationSec = savedDur >= 60 ? savedDur : 25 * 60

        if let support = FileManager.default.urls(for: .applicationSupportDirectory,
                                                  in: .userDomainMask).first {
            self.dbURL = support
                .appendingPathComponent("FocusCore", isDirectory: true)
                .appendingPathComponent("focuscore.db")
        } else {
            self.dbURL = URL(fileURLWithPath: NSTemporaryDirectory())
                .appendingPathComponent("FocusCore/focuscore.db")
        }
    }

    public func open() {
        guard !isOpen else { return }
        do {
            try FileManager.default.createDirectory(
                at: dbURL.deletingLastPathComponent(),
                withIntermediateDirectories: true
            )
            let rc = dbURL.path.withCString { focuscore_open($0) }
            guard rc == 0 else { throw FocusCoreError.openFailed(rc) }
            isOpen = true
            syncStatus = isSyncConfigured ? .disconnected : .localOnly
            errorMessage = nil
            startPolling()
            Task {
                await refreshTasks()
                await refreshTimeEntries()
                if isSyncConfigured {
                    await syncNow()
                }
            }
        } catch {
            syncStatus = .error
            errorMessage = error.localizedDescription
        }
    }

    public func close() {
        stopPolling()
        GetReadyWindow.close()
        CelebrationWindow.close()
        focuscore_close()
        isOpen = false
        syncStatus = .localOnly
        timerState = .idle
    }

    // MARK: - Sync

    public func saveSyncSettings(serverURL: String, token: String) {
        self.serverURL = serverURL.trimmingCharacters(in: .whitespacesAndNewlines)
        self.token = token.trimmingCharacters(in: .whitespacesAndNewlines)
        let defaults = UserDefaults.standard
        defaults.set(self.serverURL, forKey: DefaultsKey.serverURL)
        defaults.set(self.token, forKey: DefaultsKey.token)
        syncStatus = isSyncConfigured ? .disconnected : .localOnly
        errorMessage = nil
    }

    public func syncNow() async {
        guard isOpen, isSyncConfigured else {
            if !isSyncConfigured {
                syncStatus = .localOnly
                errorMessage = "Add a server URL and token to sync."
            }
            return
        }
        syncStatus = .syncing
        errorMessage = nil

        let url = serverURL
        let tok = token
        let rc: Int32 = await Swift.Task.detached {
            url.withCString { urlPtr in
                tok.withCString { tokenPtr in
                    focuscore_sync(urlPtr, tokenPtr)
                }
            }
        }.value

        if rc == 0 {
            lastSyncAt = Date()
            syncStatus = .connected
            await refreshTasks()
            await refreshTimeEntries()
            await syncTimer()
        } else {
            syncStatus = .error
            errorMessage = "Sync failed (code \(rc)). Check the server URL and token."
        }
    }

    /// Flips a task between todo and done. Returns the next scheduled date when
    /// a repeating task advances so the UI can show the advance toast.
    @discardableResult
    public func setDone(task: TaskModel, done: Bool) async -> Date? {
        guard isOpen else { return nil }
        let rc: Int32
        if done {
            let today = Self.dayString()
            rc = task.id.uuidString.lowercased().withCString { idPtr in
                today.withCString { todayPtr in
                    focuscore_complete_task(idPtr, todayPtr)
                }
            }
        } else {
            rc = task.id.uuidString.lowercased().withCString { idPtr in
                "todo".withCString { statusPtr in
                    focuscore_set_task_status(idPtr, statusPtr)
                }
            }
        }
        if rc != 0 {
            errorMessage = "Could not update the task (\(rc))"
            return nil
        }
        await refreshTasks()
        if done && task.repeatRule != "none" {
            return tasks.first { $0.id == task.id }?.scheduledDate
        }
        return nil
    }

    public func deleteTask(task: TaskModel) async {
        guard isOpen else { return }
        let rc = task.id.uuidString.lowercased().withCString { focuscore_delete_task($0) }
        if rc != 0 {
            errorMessage = "Could not delete the task (\(rc))"
            return
        }
        await refreshTasks()
    }

    @discardableResult
    public func quickAdd(title: String, repeatRule: String = "none", scheduledDate: Date?) -> UUID? {
        let trimmed = title.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return nil }
        guard isOpen else {
            errorMessage = "FocusCore database is not open"
            return nil
        }
        let idPtr: UnsafePointer<Int8>?
        if let scheduledDate {
            let day = Self.dayString(scheduledDate)
            idPtr = day.withCString { dayPtr in
                repeatRule.withCString { rulePtr in
                    trimmed.withCString {
                        focuscore_quick_add_with_repeat($0, dayPtr, rulePtr)
                    }
                }
            }
        } else {
            idPtr = repeatRule.withCString { rulePtr in
                trimmed.withCString {
                    focuscore_quick_add_with_repeat($0, nil, rulePtr)
                }
            }
        }
        guard let idPtr else {
            errorMessage = "Failed to add task"
            return nil
        }
        let createdId = UUID(uuidString: String(cString: idPtr))
        focuscore_string_free(UnsafeMutableRawPointer(mutating: idPtr))
        Task { await refreshTasks() }
        return createdId
    }

    @discardableResult
    public func quickAdd(title: String, repeatRule: String = "none", scheduledToday: Bool = true) -> UUID? {
        quickAdd(title: title, repeatRule: repeatRule, scheduledDate: scheduledToday ? Date() : nil)
    }

    public func quickAddSubtask(parentId: UUID, title: String) async {
        let trimmed = title.trimmingCharacters(in: .whitespacesAndNewlines)
        guard isOpen, !trimmed.isEmpty else { return }
        let idPtr = parentId.uuidString.lowercased().withCString { parentPtr in
            trimmed.withCString { titlePtr in
                focuscore_quick_add_subtask(parentPtr, titlePtr)
            }
        }
        if let idPtr {
            focuscore_string_free(UnsafeMutableRawPointer(mutating: idPtr))
        }
        await refreshTasks()
    }

    public func updateTaskFields(id: UUID, title: String, notes: String, repeatRule: String) async {
        guard isOpen else { return }
        let rc = id.uuidString.lowercased().withCString { idPtr in
            title.withCString { titlePtr in
                notes.withCString { notesPtr in
                    repeatRule.withCString { rulePtr in
                        focuscore_update_task_fields(idPtr, titlePtr, notesPtr, rulePtr)
                    }
                }
            }
        }
        if rc != 0 {
            errorMessage = "Failed to save task"
            return
        }
        await refreshTasks()
    }

    public func setTaskSchedule(
        taskId: UUID,
        scheduledDate: Date?,
        scheduledTimeMin: Int?,
        durationMin: Int?
    ) async {
        guard isOpen else { return }
        let dayStr = scheduledDate.map { Self.dayString($0) }
        let timeVal = Int32(scheduledTimeMin.map { max(0, min(1439, $0)) } ?? -1)
        let durVal = Int32(durationMin.map { max(1, min(1440, $0)) } ?? -1)
        let rc: Int32 = taskId.uuidString.lowercased().withCString { idPtr in
            if let dayStr {
                return dayStr.withCString { datePtr in
                    focuscore_set_task_schedule(idPtr, datePtr, timeVal, durVal)
                }
            } else {
                return focuscore_set_task_schedule(idPtr, nil, timeVal, durVal)
            }
        }
        if rc != 0 {
            errorMessage = "Could not update task schedule (\(rc))"
            return
        }
        await refreshTasks()
    }

    public func setTaskReminder(
        taskId: UUID,
        enabled: Bool,
        reminderTimeMin: Int?,
        reminderOffsetMin: Int
    ) async {
        guard isOpen else { return }
        let enabledVal: Int32 = enabled ? 1 : 0
        let timeVal = Int32(reminderTimeMin.map { max(0, min(1439, $0)) } ?? -1)
        let offsetVal = Int32(max(0, min(10080, reminderOffsetMin)))
        let rc = taskId.uuidString.lowercased().withCString { idPtr in
            focuscore_set_task_reminder(idPtr, enabledVal, timeVal, offsetVal)
        }
        if rc != 0 {
            errorMessage = "Could not update task reminder (\(rc))"
            return
        }
        await refreshTasks()
    }

    public func setTaskRepeat(
        taskId: UUID,
        repeatRule: String,
        repeatInterval: Int,
        repeatUnit: String,
        repeatWeekdays: String
    ) async {
        guard isOpen else { return }
        let clampedInterval = Int32(max(1, min(99, repeatInterval)))
        let rc = taskId.uuidString.lowercased().withCString { idPtr in
            repeatRule.withCString { rulePtr in
                repeatUnit.withCString { unitPtr in
                    repeatWeekdays.withCString { weekdaysPtr in
                        focuscore_set_task_repeat(idPtr, rulePtr, clampedInterval, unitPtr, weekdaysPtr)
                    }
                }
            }
        }
        if rc != 0 {
            errorMessage = "Could not update task repeat (\(rc))"
            return
        }
        await refreshTasks()
    }

    public func snoozeTask(taskId: UUID, until: Date?) async {
        guard isOpen else { return }
        let untilMs: Int64
        if let until {
            untilMs = max(0, Int64((until.timeIntervalSince1970 * 1000.0).rounded()))
        } else {
            untilMs = 0
        }
        let rc = taskId.uuidString.lowercased().withCString { idPtr in
            focuscore_snooze_task(idPtr, untilMs)
        }
        if rc != 0 {
            errorMessage = "Could not snooze task (\(rc))"
            return
        }
        await refreshTasks()
    }

    public func startTimer(taskId: UUID? = nil, mode: TimerMode? = nil, totalSeconds: Int? = nil) {
        guard isOpen else {
            errorMessage = "FocusCore database is not open"
            return
        }
        CelebrationWindow.close()
        let effectiveMode = mode ?? preferredMode
        let effectiveSeconds: Int
        if effectiveMode == .stopwatch {
            effectiveSeconds = 0
        } else if let totalSeconds {
            effectiveSeconds = totalSeconds
        } else if let taskId {
            effectiveSeconds = durationSec(for: taskId)
        } else {
            effectiveSeconds = preferredDurationSec
        }

        focuscore_timer_set_break_length(Int32(breakLengthSec))
        let id = (taskId ?? UUID()).uuidString.lowercased()
        let modeValue: Int32 = effectiveMode == .pomodoro ? 0 : 1
        id.withCString { focuscore_timer_start($0, modeValue, Int32(effectiveSeconds)) }
        Task {
            await refreshTimerState()
            await syncTimer()
        }
    }

    public func setBreakLength(_ seconds: Int) {
        breakLengthSec = seconds
        UserDefaults.standard.set(seconds, forKey: DefaultsKey.breakLengthSec)
        guard isOpen else { return }
        focuscore_timer_set_break_length(Int32(seconds))
        Task { await refreshTimerState() }
    }

    public func pauseTimer() {
        guard isOpen else { return }
        focuscore_timer_pause()
        Task {
            await refreshTimerState()
            await syncTimer()
        }
    }

    public func resumeTimer() {
        guard isOpen else { return }
        focuscore_timer_resume()
        Task {
            await refreshTimerState()
            await syncTimer()
        }
    }

    public func stopTimer() {
        guard isOpen else { return }
        GetReadyWindow.close()
        _ = focuscore_timer_stop()
        timerState = .idle
        Task {
            await refreshTimeEntries()
            await syncTimer()
        }
    }

    public func resetTimer() {
        guard isOpen else { return }
        GetReadyWindow.close()
        focuscore_timer_reset()
        timerState = .idle
        Task { await syncTimer() }
    }

    public func refreshTasks() async {
        guard isOpen else { return }

        let jsonPtr = focuscore_list_tasks_json(nil)
        guard let jsonPtr else {
            errorMessage = "Failed to load tasks"
            return
        }
        let json = String(cString: jsonPtr)
        focuscore_string_free(UnsafeMutableRawPointer(mutating: jsonPtr))

        guard let data = json.data(using: .utf8) else { return }
        do {
            let decoded = try JSONDecoder().decode([CoreTaskDTO].self, from: data)
            tasks = decoded.compactMap { dto in
                guard let id = UUID(uuidString: dto.id) else { return nil }
                let created = Date(timeIntervalSince1970: Double(dto.created_at) / 1000)
                let updated = Date(timeIntervalSince1970: Double(dto.updated_at) / 1000)
                let scheduled = dto.scheduled_date.flatMap { Self.date(fromDay: $0) }
                return TaskModel(
                    id: id,
                    parentId: dto.parent_id.flatMap { UUID(uuidString: $0) },
                    title: dto.title,
                    notes: dto.notes,
                    status: dto.status,
                    scheduledDate: scheduled,
                    scheduledTimeMin: dto.scheduled_time_min,
                    durationMin: dto.duration_min,
                    reminderEnabled: dto.reminder_enabled,
                    reminderTimeMin: dto.reminder_time_min,
                    reminderOffsetMin: dto.reminder_offset_min ?? 0,
                    snoozedUntilMs: dto.snoozed_until_ms,
                    sortOrder: dto.sort_order,
                    repeatRule: dto.repeat_rule ?? "none",
                    repeatInterval: max(1, min(99, dto.repeat_interval ?? 1)),
                    repeatUnit: dto.repeat_unit ?? "day",
                    repeatWeekdays: dto.repeat_weekdays ?? "",
                    createdAt: created,
                    updatedAt: updated,
                    deletedAt: dto.deleted_at.map { Date(timeIntervalSince1970: Double($0) / 1000) }
                )
            }
            errorMessage = nil
            await NotificationManager.shared.rescheduleTaskReminders(tasks: tasks)
        } catch {
            errorMessage = "Failed to read tasks"
        }
    }

    public func refreshTimeEntries() async {
        guard isOpen else { return }
        let jsonPtr = focuscore_list_time_entries(nil)
        guard let jsonPtr else { return }
        let json = String(cString: jsonPtr)
        focuscore_string_free(UnsafeMutableRawPointer(mutating: jsonPtr))
        guard let data = json.data(using: .utf8),
              let decoded = try? JSONDecoder().decode([CoreTimeEntryDTO].self, from: data) else {
            return
        }
        timeEntries = decoded.map { dto in
            TimeEntryModel(
                id: dto.id,
                taskId: UUID(uuidString: dto.task_id),
                mode: dto.mode,
                startedAt: Date(timeIntervalSince1970: Double(dto.started_at) / 1000),
                endedAt: Date(timeIntervalSince1970: Double(dto.ended_at) / 1000),
                durationSec: dto.duration_sec
            )
        }
    }

    private static func dayString(_ date: Date = Date()) -> String {
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.timeZone = .current
        formatter.dateFormat = "yyyy-MM-dd"
        return formatter.string(from: date)
    }

    private static func date(fromDay day: String) -> Date? {
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.timeZone = .current
        formatter.dateFormat = "yyyy-MM-dd"
        return formatter.date(from: day)
    }

    public func refreshTimerState() async {
        guard isOpen else { return }

        var kind: Int32 = 0
        var taskIdPtr: UnsafePointer<Int8>? = nil
        var mode: Int32 = -1
        var remaining: Int32 = 0
        var elapsed: Int32 = 0
        var phasePtr: UnsafePointer<Int8>? = nil
        var startingSec: Int32 = 0
        var breakLengthSec: Int32 = 0
        var updatedAt: Int64 = 0
        focuscore_timer_state_into(&kind, &taskIdPtr, &mode, &remaining, &elapsed,
                                   &phasePtr, &startingSec, &breakLengthSec, &updatedAt)

        var taskId: UUID? = nil
        if let ptr = taskIdPtr {
            taskId = UUID(uuidString: String(cString: ptr))
            focuscore_string_free(UnsafeMutableRawPointer(mutating: ptr))
        }
        var phase = "work"
        if let ptr = phasePtr {
            phase = String(cString: ptr)
            focuscore_string_free(UnsafeMutableRawPointer(mutating: ptr))
        }

        let timerKind: TimerKind
        switch kind {
        case 1: timerKind = .running
        case 2: timerKind = .paused
        case 3: timerKind = .starting
        default: timerKind = .idle
        }

        let timerMode: TimerMode?
        switch mode {
        case 0: timerMode = .pomodoro
        case 1: timerMode = .stopwatch
        default: timerMode = nil
        }

        let previous = timerState
        timerState = TimerState(
            kind: timerKind,
            taskId: taskId,
            mode: timerMode,
            remainingSec: Int(remaining),
            elapsedSec: Int(elapsed),
            phase: phase,
            startingSec: Int(startingSec),
            breakLengthSec: Int(breakLengthSec),
            updatedAt: updatedAt
        )
        if timerKind != .idle && Int(breakLengthSec) != self.breakLengthSec {
            self.breakLengthSec = Int(breakLengthSec)
            UserDefaults.standard.set(self.breakLengthSec, forKey: DefaultsKey.breakLengthSec)
        }
        if timerKind == .starting {
            GetReadyWindow.show(seconds: Int(startingSec)) { [weak self] in
                self?.resetTimer()
            }
        } else {
            GetReadyWindow.close()
        }
        detectCelebration(from: previous, to: timerState)
    }

    private func detectCelebration(from previous: TimerState, to current: TimerState) {
        guard previous.updatedAt != current.updatedAt else { return }
        let wasWork = previous.phase == "work" && previous.kind == .running
        let nowBreak = current.phase == "break" && current.kind == .running
        let wasBreak = previous.phase == "break" && previous.kind == .running

        if wasWork && nowBreak {
            let minutes = max(1, current.breakLengthSec / 60)
            presentCelebration(Celebration(
                kind: .breakStarted,
                quote: Quotes.breakQuote(),
                detail: "\(minutes)-minute break begins now."
            ))
            NotificationManager.shared.scheduleBreakStarted(
                taskId: current.taskId,
                title: activeTaskTitle(for: current)
            )
            Task { await refreshTimeEntries() }
        } else if wasBreak && current.kind == .idle {
            presentCelebration(Celebration(
                kind: .breakEnded,
                quote: Quotes.endQuote(),
                detail: "Ready when you are."
            ))
            NotificationManager.shared.scheduleBreakEnded()
        } else if wasWork && current.kind == .idle {
            let minutes = max(1, (previous.elapsedSec + 30) / 60)
            presentCelebration(Celebration(
                kind: .sessionEnded,
                quote: Quotes.endQuote(),
                detail: "\(minutes)m logged · \(activeTaskTitle(for: previous))"
            ))
            NotificationManager.shared.schedulePomodoroCompletion(
                taskId: previous.taskId ?? UUID(),
                title: activeTaskTitle(for: previous)
            )
            Task { await refreshTimeEntries() }
        }
    }

    private func presentCelebration(_ moment: Celebration) {
        celebration = moment
        CelebrationWindow.show(moment) { [weak self] in
            if self?.celebration?.id == moment.id {
                self?.celebration = nil
            }
        }
    }

    private func activeTaskTitle(for state: TimerState) -> String {
        guard let id = state.taskId else { return "Focus session" }
        return tasks.first { $0.id == id }?.title ?? "Focus session"
    }

    public func syncTimer() async {
        guard isOpen, isSyncConfigured else { return }
        let url = serverURL
        let tok = token
        await Swift.Task.detached {
            _ = url.withCString { urlPtr in
                tok.withCString { tokenPtr in
                    focuscore_timer_sync(urlPtr, tokenPtr)
                }
            }
        }.value
        await refreshTimerState()
    }

    // MARK: - Private

    private func startPolling() {
        stopPolling()
        pollTask = Swift.Task { [weak self] in
            var tick = 0
            while !Swift.Task.isCancelled {
                if let self = self {
                    await self.refreshTimerState()
                    tick += 1
                    if tick % 3 == 0 {
                        await self.syncTimer()
                    }
                    if tick % 30 == 0 && self.isSyncConfigured {
                        await self.syncNow()
                    }
                }
                try? await Swift.Task.sleep(nanoseconds: 1_000_000_000)
            }
        }
    }

    nonisolated private func stopPolling() {
        pollTask?.cancel()
        pollTask = nil
    }

    deinit {
        stopPolling()
    }
}

public enum FocusCoreError: LocalizedError {
    case openFailed(Int32)
    case notOpen

    public var errorDescription: String? {
        switch self {
        case .openFailed(let rc):
            return "Failed to open FocusCore database (code \(rc))"
        case .notOpen:
            return "FocusCore database is not open"
        }
    }
}

// MARK: - C ABI (libfocuscore.a)

@_silgen_name("focuscore_version")
private func focuscore_version() -> UnsafePointer<Int8>

@_silgen_name("focuscore_open")
private func focuscore_open(_ dbPath: UnsafePointer<Int8>) -> Int32

@_silgen_name("focuscore_close")
private func focuscore_close()

@_silgen_name("focuscore_quick_add")
private func focuscore_quick_add(
    _ title: UnsafePointer<Int8>,
    _ scheduledDate: UnsafePointer<Int8>?
) -> UnsafePointer<Int8>?

@_silgen_name("focuscore_quick_add_with_repeat")
private func focuscore_quick_add_with_repeat(
    _ title: UnsafePointer<Int8>,
    _ scheduledDate: UnsafePointer<Int8>?,
    _ repeatRule: UnsafePointer<Int8>
) -> UnsafePointer<Int8>?

@_silgen_name("focuscore_quick_add_subtask")
private func focuscore_quick_add_subtask(
    _ parentId: UnsafePointer<Int8>,
    _ title: UnsafePointer<Int8>
) -> UnsafePointer<Int8>?

@_silgen_name("focuscore_update_task_fields")
private func focuscore_update_task_fields(
    _ taskId: UnsafePointer<Int8>,
    _ title: UnsafePointer<Int8>,
    _ notes: UnsafePointer<Int8>,
    _ repeatRule: UnsafePointer<Int8>
) -> Int32

@_silgen_name("focuscore_set_task_schedule")
private func focuscore_set_task_schedule(
    _ taskId: UnsafePointer<Int8>,
    _ scheduledDate: UnsafePointer<Int8>?,
    _ scheduledTimeMin: Int32,
    _ durationMin: Int32
) -> Int32

@_silgen_name("focuscore_set_task_reminder")
private func focuscore_set_task_reminder(
    _ taskId: UnsafePointer<Int8>,
    _ enabled: Int32,
    _ reminderTimeMin: Int32,
    _ reminderOffsetMin: Int32
) -> Int32

@_silgen_name("focuscore_set_task_repeat")
private func focuscore_set_task_repeat(
    _ taskId: UnsafePointer<Int8>,
    _ repeatRule: UnsafePointer<Int8>,
    _ repeatInterval: Int32,
    _ repeatUnit: UnsafePointer<Int8>,
    _ repeatWeekdays: UnsafePointer<Int8>
) -> Int32

@_silgen_name("focuscore_snooze_task")
private func focuscore_snooze_task(
    _ taskId: UnsafePointer<Int8>,
    _ snoozedUntilMs: Int64
) -> Int32

@_silgen_name("focuscore_list_time_entries")
private func focuscore_list_time_entries(_ taskId: UnsafePointer<Int8>?) -> UnsafePointer<Int8>?

@_silgen_name("focuscore_delete_task")
private func focuscore_delete_task(_ taskId: UnsafePointer<Int8>) -> Int32

@_silgen_name("focuscore_complete_task")
private func focuscore_complete_task(
    _ taskId: UnsafePointer<Int8>,
    _ today: UnsafePointer<Int8>
) -> Int32

@_silgen_name("focuscore_list_tasks_json")
private func focuscore_list_tasks_json(_ scheduledDate: UnsafePointer<Int8>?) -> UnsafePointer<Int8>?

@_silgen_name("focuscore_string_free")
private func focuscore_string_free(_ ptr: UnsafeMutableRawPointer?)

@_silgen_name("focuscore_set_task_status")
private func focuscore_set_task_status(
    _ taskId: UnsafePointer<Int8>,
    _ status: UnsafePointer<Int8>
) -> Int32

@_silgen_name("focuscore_sync")
private func focuscore_sync(
    _ baseUrl: UnsafePointer<Int8>,
    _ token: UnsafePointer<Int8>
) -> Int32

@_silgen_name("focuscore_timer_start")
private func focuscore_timer_start(
    _ taskId: UnsafePointer<Int8>,
    _ mode: Int32,
    _ totalSec: Int32
)

@_silgen_name("focuscore_timer_pause")
private func focuscore_timer_pause()

@_silgen_name("focuscore_timer_resume")
private func focuscore_timer_resume()

@_silgen_name("focuscore_timer_stop")
private func focuscore_timer_stop() -> Int32

@_silgen_name("focuscore_timer_reset")
private func focuscore_timer_reset()

@_silgen_name("focuscore_timer_state_into")
private func focuscore_timer_state_into(
    _ kind: UnsafeMutablePointer<Int32>,
    _ taskId: UnsafeMutablePointer<UnsafePointer<Int8>?>,
    _ mode: UnsafeMutablePointer<Int32>,
    _ remainingSec: UnsafeMutablePointer<Int32>,
    _ elapsedSec: UnsafeMutablePointer<Int32>,
    _ phase: UnsafeMutablePointer<UnsafePointer<Int8>?>,
    _ startingSec: UnsafeMutablePointer<Int32>,
    _ breakLengthSec: UnsafeMutablePointer<Int32>,
    _ updatedAt: UnsafeMutablePointer<Int64>
)

@_silgen_name("focuscore_timer_set_break_length")
private func focuscore_timer_set_break_length(_ seconds: Int32)

@_silgen_name("focuscore_timer_sync")
private func focuscore_timer_sync(
    _ baseUrl: UnsafePointer<Int8>,
    _ token: UnsafePointer<Int8>
) -> Int32
