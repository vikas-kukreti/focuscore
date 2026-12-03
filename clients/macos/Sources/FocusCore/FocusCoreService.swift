import Cocoa
import Foundation

// MARK: - Data models
//
// These local models mirror `core/interface.udl`. On CI they are replaced by the FocusCore
// UniFFI Swift bindings generated from `core/interface.udl` by `uniffi-bindgen-swift`
// (package `FocusCore`). Until then these are placeholders so the SwiftUI target compiles.

public enum TimerMode: String, Codable, Sendable, CaseIterable {
    case pomodoro   = "Pomodoro"
    case timebox    = "Timebox"
    case shortBreak = "ShortBreak"
    case longBreak  = "LongBreak"
}

public enum TimerKind: String, Codable, Sendable {
    case idle, running, paused
}

public struct TimerState: Codable, Sendable, Equatable {
    public var kind: TimerKind
    public var taskId: UUID?
    public var mode: TimerMode?
    public var remainingSec: Int
    public var elapsedSec: Int

    public static let idle = TimerState(kind: .idle, taskId: nil, mode: nil,
                                        remainingSec: 0, elapsedSec: 0)
}

// Renamed from `Task` to `TaskModel` to avoid conflict with Swift Concurrency `Task`
public struct TaskModel: Identifiable, Codable, Sendable, Equatable {
    public var id: UUID
    public var parentId: UUID?
    public var title: String
    public var notes: String
    public var status: String
    public var scheduledDate: Date?
    public var timeboxStartMin: Int?    // minutes since midnight (local time)
    public var timeboxDurationMin: Int?
    public var reminderEnabled: Bool
    public var sortOrder: Int
    /// `none` | `daily` | `weekdays` | `weekly` | `monthly`
    public var repeatRule: String
    public var createdAt: Date
    public var updatedAt: Date
    public var deletedAt: Date?
}

// MARK: - FocusCoreService
//
// Swift singleton wrapping the FocusCore C ABI (libfocuscore.a) and, on CI, the UniFFI
// Swift bindings. Opens the local database and polls timer state, publishing updates
// to SwiftUI via @Published.

/// Wire format returned by `focuscore_list_tasks_json` (snake_case, millisecond
/// timestamps and a `YYYY-MM-DD` scheduled date).
private struct CoreTaskDTO: Decodable {
    let id: String
    let parent_id: String?
    let title: String
    let notes: String
    let status: String
    let scheduled_date: String?
    let timebox_start_min: Int?
    let timebox_duration_min: Int?
    let reminder_enabled: Bool
    let sort_order: Int
    let repeat_rule: String?
    let created_at: Int64
    let updated_at: Int64
    let deleted_at: Int64?
}


@MainActor
public final class FocusCoreService: ObservableObject {
    public static let shared = FocusCoreService()

    public enum SyncStatus: String, Sendable {
        /// No server configured: everything is stored locally.
        case localOnly
        /// A server is configured but this launch has not synced yet.
        case disconnected
        case syncing
        case connected
        case error
    }

    @Published public private(set) var timerState: TimerState = .idle
    @Published public private(set) var tasks: [TaskModel] = []
    @Published public private(set) var isOpen: Bool = false
    @Published public private(set) var syncStatus: SyncStatus = .localOnly
    @Published public private(set) var errorMessage: String? = nil
    @Published public private(set) var lastSyncAt: Date? = nil
    /// Persisted in UserDefaults; edited from the sync settings sheet.
    @Published public var serverURL: String = ""
    @Published public var token: String = ""

    private enum DefaultsKey {
        static let serverURL = "sync_base_url"
        static let token = "sync_token"
    }

    /// Sync is only "configured" when both a server and a token are present.
    public var isSyncConfigured: Bool {
        !serverURL.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty &&
        !token.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    /// ~/Library/Application Support/FocusCore/focuscore.db
    public let dbURL: URL

    nonisolated(unsafe) private var pollTask: Swift.Task<Void, Never>?

    private init() {
        let defaults = UserDefaults.standard
        serverURL = defaults.string(forKey: DefaultsKey.serverURL) ?? ""
        token = defaults.string(forKey: DefaultsKey.token) ?? ""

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
            // Opening the local database says nothing about the network: only a
            // successful sync is allowed to report "Synced".
            syncStatus = isSyncConfigured ? .disconnected : .localOnly
            errorMessage = nil
            startPolling()
            Task { await refreshTasks() }
        } catch {
            syncStatus = .error
            errorMessage = error.localizedDescription
        }
    }

    public func close() {
        stopPolling()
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

    /// Runs one delta-sync round-trip. Never mutates tasks unless the core says
    /// the sync succeeded.
    public func syncNow() async {
        guard isSyncConfigured else {
            syncStatus = .localOnly
            errorMessage = "Add a server URL and token to sync."
            return
        }
        syncStatus = .syncing
        errorMessage = nil

        let rc = serverURL.withCString { urlPtr in
            token.withCString { tokenPtr in
                focuscore_sync(urlPtr, tokenPtr)
            }
        }
        if rc == 0 {
            lastSyncAt = Date()
            syncStatus = .connected
            await refreshTasks()
        } else {
            syncStatus = .error
            errorMessage = "Sync failed (code \(rc)). Check the server URL and token."
        }
    }

    /// Flips a task between todo and done through the core. Repeating tasks are
    /// rolled forward to their next occurrence instead of being closed.
    public func setDone(task: TaskModel, done: Bool) async {
        guard isOpen else { return }
        let rc: Int32
        if done {
            let today = Self.dayString()
            rc = task.id.uuidString.withCString { idPtr in
                today.withCString { todayPtr in
                    focuscore_complete_task(idPtr, todayPtr)
                }
            }
        } else {
            rc = task.id.uuidString.withCString { idPtr in
                "todo".withCString { statusPtr in
                    focuscore_set_task_status(idPtr, statusPtr)
                }
            }
        }
        if rc != 0 {
            errorMessage = "Could not update the task (\(rc))"
            return
        }
        await refreshTasks()
    }

    /// Soft-deletes a task through the core. No admin or network involved.
    public func deleteTask(task: TaskModel) async {
        guard isOpen else { return }
        let rc = task.id.uuidString.withCString { focuscore_delete_task($0) }
        if rc != 0 {
            errorMessage = "Could not delete the task (\(rc))"
            return
        }
        await refreshTasks()
    }

    public func quickAdd(title: String, repeatRule: String = "none") {
        let trimmed = title.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        // Never call into the core unless it opened successfully: the Rust
        // side panics (and aborts the process) when it has no open core.
        guard isOpen else {
            errorMessage = "FocusCore database is not open"
            return
        }
        let day = Self.dayString()
        let idPtr = day.withCString { dayPtr in
            repeatRule.withCString { rulePtr in
                trimmed.withCString {
                    focuscore_quick_add_with_repeat($0, dayPtr, rulePtr)
                }
            }
        }
        guard let idPtr else {
            errorMessage = "Failed to add task"
            return
        }
        focuscore_string_free(UnsafeMutableRawPointer(mutating: idPtr))
        Task { await refreshTasks() }
    }

    public func startTimer(taskId: UUID? = nil, mode: TimerMode = .pomodoro, totalSeconds: Int = 25 * 60) {
        guard isOpen else {
            errorMessage = "FocusCore database is not open"
            return
        }
        let id = (taskId ?? UUID()).uuidString
        let modeValue: Int32 = mode == .pomodoro ? 0 : 1
        id.withCString { focuscore_timer_start($0, modeValue, Int32(totalSeconds)) }
        Task { await refreshTimerState() }
    }

    public func pauseTimer() {
        guard isOpen else { return }
        focuscore_timer_pause()
        Task { await refreshTimerState() }
    }

    public func resumeTimer() {
        guard isOpen else { return }
        focuscore_timer_resume()
        Task { await refreshTimerState() }
    }

    public func stopTimer() {
        guard isOpen else { return }
        _ = focuscore_timer_stop()
        timerState = .idle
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
                // Quick-added tasks always carry today's date; fall back to the
                // creation day for rows imported before scheduled dates existed.
                let scheduled = dto.scheduled_date.flatMap { Self.date(fromDay: $0) } ?? created
                return TaskModel(
                    id: id,
                    parentId: dto.parent_id.flatMap { UUID(uuidString: $0) },
                    title: dto.title,
                    notes: dto.notes,
                    status: dto.status,
                    scheduledDate: scheduled,
                    timeboxStartMin: dto.timebox_start_min,
                    timeboxDurationMin: dto.timebox_duration_min,
                    reminderEnabled: dto.reminder_enabled,
                    sortOrder: dto.sort_order,
                    repeatRule: dto.repeat_rule ?? "none",
                    createdAt: created,
                    updatedAt: updated,
                    deletedAt: dto.deleted_at.map { Date(timeIntervalSince1970: Double($0) / 1000) }
                )
            }
            errorMessage = nil
        } catch {
            errorMessage = "Failed to read tasks"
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
        focuscore_timer_state_into(&kind, &taskIdPtr, &mode, &remaining, &elapsed)

        var taskId: UUID? = nil
        if let ptr = taskIdPtr {
            taskId = UUID(uuidString: String(cString: ptr))
            focuscore_string_free(UnsafeMutableRawPointer(mutating: ptr))
        }

        let timerKind: TimerKind
        switch kind {
        case 1: timerKind = .running
        case 2: timerKind = .paused
        default: timerKind = .idle
        }

        let timerMode: TimerMode?
        switch mode {
        case 0: timerMode = .pomodoro
        case 1: timerMode = .timebox
        default: timerMode = nil
        }

        timerState = TimerState(
            kind: timerKind,
            taskId: taskId,
            mode: timerMode,
            remainingSec: Int(remaining),
            elapsedSec: Int(elapsed)
        )
    }

    // MARK: - Private

    private func startPolling() {
        stopPolling()
        pollTask = Swift.Task { [weak self] in
            while !Swift.Task.isCancelled {
                if let self = self {
                    await self.refreshTimerState()
                }
                try? await Swift.Task.sleep(nanoseconds: 1_000_000_000) // 1 second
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
//
// Keep these declarations byte-for-byte in sync with `core/src/abi.rs` and
// `clients/macos/Frameworks/focuscore.h`. A mismatch here corrupts the call
// frame and crashes the app.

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

@_silgen_name("focuscore_timer_state_into")
private func focuscore_timer_state_into(
    _ kind: UnsafeMutablePointer<Int32>,
    _ taskId: UnsafeMutablePointer<UnsafePointer<Int8>?>,
    _ mode: UnsafeMutablePointer<Int32>,
    _ remainingSec: UnsafeMutablePointer<Int32>,
    _ elapsedSec: UnsafeMutablePointer<Int32>
)