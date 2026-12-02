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
    public var createdAt: Date
    public var updatedAt: Date
    public var deletedAt: Date?
}

// MARK: - FocusCoreService
//
// Swift singleton wrapping the FocusCore C ABI (libfocuscore.a) and, on CI, the UniFFI
// Swift bindings. Opens the local database and polls timer state, publishing updates
// to SwiftUI via @Published.

@MainActor
public final class FocusCoreService: ObservableObject {
    public static let shared = FocusCoreService()

    public enum SyncStatus: String, Sendable {
        case disconnected, connected, syncing, error
    }

    @Published public private(set) var timerState: TimerState = .idle
    @Published public private(set) var tasks: [TaskModel] = []
    @Published public private(set) var isOpen: Bool = false
    @Published public private(set) var syncStatus: SyncStatus = .disconnected
    @Published public private(set) var errorMessage: String? = nil

    /// ~/Library/Application Support/FocusCore/focuscore.db
    public let dbURL: URL

    nonisolated(unsafe) private var pollTask: Swift.Task<Void, Never>?

    private init() {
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
            syncStatus = .connected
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
        syncStatus = .disconnected
        timerState = .idle
    }

    public func quickAdd(title: String) {
        let trimmed = title.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        // Never call into the core unless it opened successfully: the Rust
        // side panics (and aborts the process) when it has no open core.
        guard isOpen else {
            errorMessage = "FocusCore database is not open"
            return
        }
        let idPtr = trimmed.withCString { focuscore_quick_add($0, nil) }
        guard let idPtr else {
            errorMessage = "Failed to add task"
            return
        }
        let idString = String(cString: idPtr)
        focuscore_string_free(UnsafeMutableRawPointer(mutating: idPtr))

        // The core has no list-tasks ABI yet, so keep the new task in memory for
        // this session so the popover reflects it immediately.
        if let id = UUID(uuidString: idString) {
            let now = Date()
            tasks.append(TaskModel(
                id: id,
                parentId: nil,
                title: trimmed,
                notes: "",
                status: "open",
                scheduledDate: now,
                timeboxStartMin: nil,
                timeboxDurationMin: nil,
                reminderEnabled: false,
                sortOrder: tasks.count,
                createdAt: now,
                updatedAt: now,
                deletedAt: nil
            ))
        }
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
        // TODO: call UniFFI `list_tasks()` once bindings are generated. Until
        // then locally quick-added tasks stay in `tasks` for the current session.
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

@_silgen_name("focuscore_string_free")
private func focuscore_string_free(_ ptr: UnsafeMutableRawPointer?)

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