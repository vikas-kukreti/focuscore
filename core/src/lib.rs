//! FocusCore shared library.
//!
//! Plain-Rust core (store, timer, sync client, models) plus:
//!   - `mod abi`: `#[no_mangle]` C ABI facade consumed by C# (csbindgen).
//!   - `interface.udl`: UniFFI interface definition for Kotlin/Swift bindings
//!     (generated with `uniffi-bindgen`; Rust side implements the same fns).
//!
//! All state lives in a single SQLite database (WAL mode). Time is Unix epoch
//! ms UTC. The timer engine is deterministic (timestamps, not sleep loops).
//!
//! This is an FFI/library-boundary API, so many public functions naturally take
//! several parameters and some items are only used by foreign clients.

#![allow(dead_code)]
#![allow(clippy::too_many_arguments)]

mod abi;
mod models;
mod recurrence;
mod store;
mod sync;
mod timer;

use std::sync::Arc;
use std::sync::Mutex;

use crate::models::{SyncResult, Task, TimeEntry, TimerMode, TimerState};
use crate::recurrence::next_date;
use crate::store::Store;
use crate::sync::SyncClient;
use crate::timer::TimerEngine;

static CORE: Mutex<Option<Core>> = Mutex::new(None);

struct Core {
    store: Arc<Store>,
    timer: Mutex<TimerEngine>,
    sync: SyncClient,
}

impl Core {
    fn open_with_path(db_path: Option<&str>) -> Result<Self, String> {
        let path = db_path.unwrap_or("focuscore.db");
        let store = Arc::new(
            Store::open(std::path::Path::new(path)).map_err(|e| format!("open store: {}", e))?,
        );
        Ok(Self {
            store,
            timer: Mutex::new(TimerEngine::new()),
            sync: SyncClient::new(String::new(), String::new()),
        })
    }

    fn open() -> Result<Self, String> {
        // A read-only or missing working directory must never make every later
        // FFI call panic. Fall back to an in-memory database for the session.
        Self::open_with_path(None).or_else(|_| Self::open_with_path(Some(":memory:")))
    }
}

fn with_core<F, R>(f: F) -> R
where
    F: FnOnce(&Core) -> R,
{
    let mut guard = CORE.lock().unwrap_or_else(|e| e.into_inner());
    if guard.is_none() {
        *guard = Some(Core::open().unwrap_or_else(|e| panic!("failed to open core: {e}")));
    }
    f(guard.as_ref().unwrap())
}

fn time_now_ms() -> i64 {
    std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|d| d.as_millis() as i64)
        .unwrap_or(0)
}

// ----- public free functions (testable; mirrored by UniFFI UDL) -----

pub fn focuscore_version() -> String {
    "focuscore 0.3.5".into()
}

pub fn focuscore_open(db_path: Option<String>) -> Result<String, String> {
    let mut guard = CORE.lock().unwrap_or_else(|e| e.into_inner());
    if guard.is_some() {
        return Err("core already open".into());
    }
    let core = Core::open_with_path(db_path.as_deref())?;
    *guard = Some(core);
    Ok("ok".into())
}

pub fn focuscore_close() {
    let mut guard = CORE.lock().unwrap_or_else(|e| e.into_inner());
    *guard = None;
}

pub fn focuscore_quick_add(
    title: String,
    scheduled_date: Option<String>,
) -> Result<String, String> {
    focuscore_quick_add_with_repeat(title, scheduled_date, "none".into())
}

/// Quick-add with an explicit recurrence rule
/// (`none` | `daily` | `weekdays` | `weekly` | `monthly`).
pub fn focuscore_quick_add_with_repeat(
    title: String,
    scheduled_date: Option<String>,
    repeat_rule: String,
) -> Result<String, String> {
    let now = time_now_ms();
    let id = uuid::Uuid::now_v7().to_string();
    let task = crate::models::Task {
        id: id.clone(),
        parent_id: None,
        title,
        notes: String::new(),
        status: "todo".into(),
        scheduled_date,
        timebox_start_min: None,
        timebox_duration_min: None,
        reminder_enabled: true,
        sort_order: 0,
        repeat_rule,
        created_at: now,
        updated_at: now,
        deleted_at: None,
    };
    let db_res = with_core(|core| core.store.insert_task(&task));
    db_res.map(|_| id).map_err(|e| e.to_string())
}

pub fn focuscore_list_tasks(scheduled_date: Option<String>) -> Vec<Task> {
    with_core(|core| {
        core.store
            .list_tasks(scheduled_date.as_deref())
            .unwrap_or_default()
    })
}

pub fn focuscore_get_task(id: String) -> Option<Task> {
    with_core(|core| core.store.get_task(&id).unwrap_or(None))
}

pub fn focuscore_update_task(task: Task) -> Result<(), String> {
    with_core(|core| core.store.update_task(&task).map(|_| ())).map_err(|e| e.to_string())
}

pub fn focuscore_delete_task(id: String) -> Result<(), String> {
    with_core(|core| core.store.delete_task(&id).map(|_| ())).map_err(|e| e.to_string())
}

/// Completes a task. Repeating tasks advance to their next occurrence and stay
/// open; one-off tasks are marked done. `today` is the client's local
/// `YYYY-MM-DD` so the core never has to guess a time zone.
pub fn focuscore_complete_task(id: String, today: String) -> Result<(), String> {
    with_core(|core| {
        let mut task = core
            .store
            .get_task(&id)
            .map_err(|e| e.to_string())?
            .ok_or_else(|| "task not found".to_string())?;

        if task.repeat_rule != "none" {
            // Never schedule backwards: if the client completes an overdue task,
            // continue from today rather than from the stale date.
            let anchor = task
                .scheduled_date
                .clone()
                .filter(|d| d.as_str() >= today.as_str())
                .unwrap_or_else(|| today.clone());
            let next = next_date(&task.repeat_rule, &anchor)
                .ok_or_else(|| format!("unknown repeat rule: {}", task.repeat_rule))?;
            task.scheduled_date = Some(next);
            task.status = "todo".into();
        } else {
            task.status = "done".into();
        }
        task.updated_at = time_now_ms();
        core.store
            .update_task(&task)
            .map(|_| ())
            .map_err(|e| e.to_string())
    })
}

pub fn focuscore_insert_time_entry(
    id: String,
    task_id: String,
    mode: TimerMode,
    started_at: i64,
    ended_at: i64,
    duration_sec: i32,
    created_at: i64,
    updated_at: i64,
) -> Result<String, String> {
    let entry = crate::models::TimeEntry {
        id: id.clone(),
        task_id,
        mode,
        started_at,
        ended_at,
        duration_sec,
        created_at,
        updated_at,
        deleted_at: None,
    };
    let db_res = with_core(|core| core.store.insert_time_entry(&entry));
    db_res.map(|_| id).map_err(|e| e.to_string())
}

pub fn focuscore_list_time_entries(task_id: String) -> Vec<TimeEntry> {
    with_core(|core| {
        core.store
            .list_time_entries_for_task(&task_id)
            .unwrap_or_default()
    })
}

pub fn focuscore_timer_state() -> TimerState {
    with_core(|core| core.timer.lock().unwrap().state())
}

pub fn focuscore_timer_start(task_id: String, mode: TimerMode, total_sec: i32) {
    with_core(|core| core.timer.lock().unwrap().start(task_id, mode, total_sec));
}

/// 0 = no breaks, otherwise the break length in seconds (300 / 600).
pub fn focuscore_timer_set_break_length(seconds: i32) {
    with_core(|core| core.timer.lock().unwrap().set_break_length(seconds));
}

/// Pushes this device's timer/break state to the sync server and applies a
/// newer state from another device. Safe to call every few seconds.
pub fn focuscore_timer_sync(base_url: String, token: String) -> Result<(), String> {
    with_core(|core| {
        let mut timer = core.timer.lock().unwrap();
        let mut snapshot = timer.snapshot();
        if let Some(task_id) = snapshot.task_id.as_deref() {
            if let Ok(Some(task)) = core.store.get_task(task_id) {
                snapshot.task_title = task.title;
            }
        }
        crate::sync::sync_timer(&base_url, &token, &mut timer, &snapshot)
    })
}

pub fn focuscore_timer_pause() {
    with_core(|core| core.timer.lock().unwrap().pause());
}

pub fn focuscore_timer_resume() {
    with_core(|core| core.timer.lock().unwrap().resume());
}

pub fn focuscore_timer_stop() -> Option<i32> {
    with_core(|core| core.timer.lock().unwrap().stop())
}

pub fn focuscore_timer_reset() {
    with_core(|core| core.timer.lock().unwrap().reset());
}

pub fn focuscore_sync(_base_url: String, _token: String) -> Result<SyncResult, String> {
    with_core(|core| {
        core.sync.set_store(Arc::clone(&core.store));
        core.sync.sync()
    })
    .map_err(|e| e.to_string())
}

#[cfg(test)]
mod tests {
    use super::*;

    /// Close any open core and open a fresh temp database for this test.
    static TEST_DB_LOCK: Mutex<()> = Mutex::new(());

    /// Serializes tests: the whole crate shares one global `CORE`, so parallel
    /// tests used to open/close the database under each other.
    fn open_test_db() -> std::sync::MutexGuard<'static, ()> {
        let guard = TEST_DB_LOCK.lock().unwrap_or_else(|e| e.into_inner());
        focuscore_close();
        let nano = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .unwrap()
            .as_nanos();
        let path = std::env::temp_dir().join(format!("focuscore-test-{}.db", nano));
        focuscore_open(Some(path.to_string_lossy().to_string())).unwrap();
        guard
    }

    #[test]
    fn version_nonempty() {
        assert!(!focuscore_version().is_empty());
    }

    #[test]
    fn quick_add_and_list_task() {
        let _db = open_test_db();
        let id = focuscore_quick_add("Buy milk".into(), None).unwrap();
        assert!(!id.is_empty());
        let tasks = focuscore_list_tasks(None);
        assert_eq!(tasks.len(), 1);
        assert_eq!(tasks[0].title, "Buy milk");
        assert_eq!(tasks[0].status, "todo");

        // Get + update.
        let got = focuscore_get_task(id.clone()).unwrap();
        assert_eq!(got.title, "Buy milk");
        let mut updated = got;
        updated.title = "Buy milk and eggs".into();
        updated.sort_order = 5;
        focuscore_update_task(updated.clone()).unwrap();
        let got2 = focuscore_get_task(id.clone()).unwrap();
        assert_eq!(got2.title, "Buy milk and eggs");
        assert_eq!(got2.sort_order, 5);

        // Soft delete.
        focuscore_delete_task(id).unwrap();
        let after = focuscore_list_tasks(None);
        assert!(after.is_empty(), "deleted task should not appear");
    }

    #[test]
    fn legacy_database_without_repeat_rule_is_upgraded() {
        let _guard = TEST_DB_LOCK.lock().unwrap_or_else(|e| e.into_inner());
        focuscore_close();

        let nano = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .unwrap()
            .as_nanos();
        let path = std::env::temp_dir().join(format!("focuscore-legacy-test-{}.db", nano));
        {
            let conn = rusqlite::Connection::open(&path).unwrap();
            // Schema as shipped before repeat_rule was added.
            conn.execute_batch(
                "CREATE TABLE tasks (
                    id TEXT PRIMARY KEY,
                    parent_id TEXT NULL,
                    title TEXT NOT NULL,
                    notes TEXT NOT NULL DEFAULT '',
                    status TEXT NOT NULL DEFAULT 'todo',
                    scheduled_date TEXT NULL,
                    timebox_start_min INTEGER NULL,
                    timebox_duration_min INTEGER NULL,
                    reminder_enabled INTEGER NOT NULL DEFAULT 1,
                    sort_order INTEGER NOT NULL DEFAULT 0,
                    created_at INTEGER NOT NULL,
                    updated_at INTEGER NOT NULL,
                    deleted_at INTEGER NULL,
                    is_dirty INTEGER NOT NULL DEFAULT 1
                );
                CREATE INDEX idx_tasks_scheduled ON tasks(scheduled_date);
                CREATE INDEX idx_tasks_parent ON tasks(parent_id);
                CREATE INDEX idx_tasks_dirty ON tasks(is_dirty);",
            )
            .unwrap();
        }

        focuscore_open(Some(path.to_string_lossy().to_string())).unwrap();
        let id = focuscore_quick_add_with_repeat("Legacy add".into(), None, "daily".into())
            .expect("old databases must be upgraded before inserts");
        let task = focuscore_get_task(id).unwrap();
        assert_eq!(task.repeat_rule, "daily");
        focuscore_close();
        let _ = std::fs::remove_file(path);
    }

    #[test]
    fn timer_lifecycle() {
        let _db = open_test_db();
        focuscore_timer_start("t1".into(), TimerMode::Pomodoro, 60);
        let st = focuscore_timer_state();
        assert!(matches!(st.kind, crate::models::TimerStateKind::Starting));
        assert_eq!(st.remaining_sec, 60);

        focuscore_timer_pause();
        let st = focuscore_timer_state();
        assert!(matches!(st.kind, crate::models::TimerStateKind::Paused));

        focuscore_timer_resume();
        let st = focuscore_timer_state();
        assert!(matches!(st.kind, crate::models::TimerStateKind::Running));

        let done = focuscore_timer_stop();
        assert!(done.is_some() && done.unwrap() >= 0);
        let st = focuscore_timer_state();
        assert!(matches!(st.kind, crate::models::TimerStateKind::Idle));
    }

    #[test]
    fn time_entry_round_trip() {
        let _db = open_test_db();
        let task_id = focuscore_quick_add("parent task".into(), None).unwrap();
        let id = focuscore_insert_time_entry(
            "e1".into(),
            task_id.clone(),
            TimerMode::Pomodoro,
            1000,
            1600,
            60,
            1000,
            1600,
        )
        .unwrap();
        assert_eq!(id, "e1");
        let entries = focuscore_list_time_entries(task_id);
        assert_eq!(entries.len(), 1);
        assert_eq!(entries[0].duration_sec, 60);
    }

    /// Regression: `focuscore_quick_add` used to build `CString` from a string
    /// that already contained a trailing NUL, which panicked across `extern "C"`
    /// and aborted the host app (macOS/Windows) on every quick-add.
    #[test]
    fn abi_quick_add_returns_freeable_c_string() {
        let _db = open_test_db();
        let title = std::ffi::CString::new("abi quick add").unwrap();
        let id = crate::abi::focuscore_quick_add(title.as_ptr(), std::ptr::null());
        assert!(!id.is_null(), "quick_add must return an id");
        let id_str = unsafe { std::ffi::CStr::from_ptr(id) }
            .to_str()
            .unwrap()
            .to_owned();
        assert!(!id_str.is_empty());
        crate::abi::focuscore_string_free(id as *mut std::os::raw::c_void);
        assert!(focuscore_get_task(id_str).is_some());
    }

    #[test]
    fn repeating_task_advances_instead_of_closing() {
        let _db = open_test_db();
        let id = focuscore_quick_add_with_repeat(
            "Daily standup".into(),
            Some("2026-12-03".into()),
            "daily".into(),
        )
        .unwrap();

        let inserted = focuscore_get_task(id.clone()).unwrap();
        assert_eq!(inserted.repeat_rule, "daily");

        focuscore_complete_task(id.clone(), "2026-12-03".into()).unwrap();
        let next = focuscore_get_task(id).unwrap();
        assert_eq!(next.status, "todo");
        assert_eq!(next.scheduled_date.as_deref(), Some("2026-12-04"));
    }

    #[test]
    fn overdue_repeating_task_continues_from_today() {
        let _db = open_test_db();
        let id = focuscore_quick_add_with_repeat(
            "Weekly review".into(),
            Some("2026-01-01".into()),
            "weekly".into(),
        )
        .unwrap();

        focuscore_complete_task(id.clone(), "2026-12-03".into()).unwrap();
        let next = focuscore_get_task(id).unwrap();
        assert_eq!(next.scheduled_date.as_deref(), Some("2026-12-10"));
    }

    #[test]
    fn completing_one_off_task_marks_it_done() {
        let _db = open_test_db();
        let id = focuscore_quick_add("One off".into(), Some("2026-12-03".into())).unwrap();
        focuscore_complete_task(id.clone(), "2026-12-03".into()).unwrap();
        let task = focuscore_get_task(id).unwrap();
        assert_eq!(task.status, "done");
    }

    #[test]
    fn abi_set_task_status_marks_done() {
        let _db = open_test_db();
        let title = std::ffi::CString::new("abi status task").unwrap();
        let id = crate::abi::focuscore_quick_add(title.as_ptr(), std::ptr::null());
        assert!(!id.is_null());
        let id_str = unsafe { std::ffi::CStr::from_ptr(id) }
            .to_str()
            .unwrap()
            .to_owned();

        let task_c = std::ffi::CString::new(id_str.clone()).unwrap();
        let done = std::ffi::CString::new("done").unwrap();
        assert_eq!(
            crate::abi::focuscore_set_task_status(task_c.as_ptr(), done.as_ptr()),
            0
        );
        let task = focuscore_get_task(id_str).unwrap();
        assert_eq!(task.status, "done");

        crate::abi::focuscore_string_free(id as *mut std::os::raw::c_void);
    }

    #[test]
    fn abi_list_tasks_json_round_trips() {
        let _db = open_test_db();
        let title = std::ffi::CString::new("abi list task").unwrap();
        let id = crate::abi::focuscore_quick_add(title.as_ptr(), std::ptr::null());
        assert!(!id.is_null());
        crate::abi::focuscore_string_free(id as *mut std::os::raw::c_void);

        let json_ptr = crate::abi::focuscore_list_tasks_json(std::ptr::null());
        assert!(!json_ptr.is_null(), "list_tasks_json must return a string");
        let json = unsafe { std::ffi::CStr::from_ptr(json_ptr) }
            .to_str()
            .unwrap()
            .to_owned();
        crate::abi::focuscore_string_free(json_ptr as *mut std::os::raw::c_void);

        let parsed: serde_json::Value = serde_json::from_str(&json).unwrap();
        let tasks = parsed.as_array().expect("JSON array");
        assert!(tasks.iter().any(|t| t["title"] == "abi list task"));
    }
}
