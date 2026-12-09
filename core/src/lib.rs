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

use crate::models::{SyncResult, Task, TimeEntry, TimerMode, TimerState, TimerStateKind};
use crate::recurrence::{next_date_for_task, normalize_weekdays, parse_day};
use crate::store::Store;
use crate::sync::SyncClient;
use crate::timer::{TimerEngine, TimerPhase};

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

    fn record_time_entry_if_task_exists(
        &self,
        task_id: &str,
        mode: TimerMode,
        started_at: Option<i64>,
        duration_sec: i32,
    ) {
        if duration_sec <= 0 {
            return;
        }
        if let Ok(Some(_)) = self.store.get_task(task_id) {
            let now = time_now_ms();
            let started = started_at
                .unwrap_or_else(|| now - (duration_sec as i64) * 1000)
                .min(now);
            let entry = TimeEntry {
                id: uuid::Uuid::now_v7().to_string(),
                task_id: task_id.to_string(),
                mode,
                started_at: started,
                ended_at: now,
                duration_sec,
                created_at: now,
                updated_at: now,
                deleted_at: None,
            };
            let _ = self.store.insert_time_entry(&entry);
        }
    }

    pub(crate) fn timer_state_and_log(&self) -> TimerState {
        let mut timer = self.timer.lock().unwrap();
        let was_running_work = timer.phase() == TimerPhase::Work && timer.started_at_ms().is_some();
        let prev_task_id = timer.task_id();
        let prev_mode = timer.mode();
        let prev_total = timer.total_sec();
        let prev_started = timer.started_at_ms();
        let st = timer.state();
        drop(timer);

        let transitioned_out_of_work =
            was_running_work && (st.phase == "break" || st.kind == TimerStateKind::Idle);
        if transitioned_out_of_work && prev_total > 0 {
            if let Some(tid) = prev_task_id {
                self.record_time_entry_if_task_exists(&tid, prev_mode, prev_started, prev_total);
            }
        }
        st
    }

    pub(crate) fn timer_stop_and_log(&self) -> Option<i32> {
        let mut timer = self.timer.lock().unwrap();
        let was_work = timer.phase() == TimerPhase::Work;
        let prev_task_id = timer.task_id();
        let prev_mode = timer.mode();
        let prev_started = timer.started_at_ms();
        let completed = timer.stop();
        drop(timer);

        if was_work {
            if let (Some(secs), Some(tid)) = (completed, prev_task_id) {
                if secs >= 10 {
                    self.record_time_entry_if_task_exists(&tid, prev_mode, prev_started, secs);
                }
            }
        }
        completed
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
    "focuscore 0.3.10".into()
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
/// (`none` | `daily` | `weekdays` | `weekly` | `monthly` | `yearly` | `custom`).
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
        scheduled_time_min: None,
        duration_min: None,
        reminder_enabled: true,
        reminder_time_min: None,
        reminder_offset_min: 0,
        snoozed_until_ms: None,
        sort_order: 0,
        repeat_rule,
        repeat_interval: 1,
        repeat_unit: "day".into(),
        repeat_weekdays: String::new(),
        created_at: now,
        updated_at: now,
        deleted_at: None,
    };
    let db_res = with_core(|core| core.store.insert_task(&task));
    db_res.map(|_| id).map_err(|e| e.to_string())
}

pub fn focuscore_quick_add_subtask(parent_id: String, title: String) -> Result<String, String> {
    let now = time_now_ms();
    let id = uuid::Uuid::now_v7().to_string();
    let task = crate::models::Task {
        id: id.clone(),
        parent_id: Some(parent_id),
        title,
        notes: String::new(),
        status: "todo".into(),
        scheduled_date: None,
        timebox_start_min: None,
        timebox_duration_min: None,
        scheduled_time_min: None,
        duration_min: None,
        reminder_enabled: false,
        reminder_time_min: None,
        reminder_offset_min: 0,
        snoozed_until_ms: None,
        sort_order: 0,
        repeat_rule: "none".into(),
        repeat_interval: 1,
        repeat_unit: "day".into(),
        repeat_weekdays: String::new(),
        created_at: now,
        updated_at: now,
        deleted_at: None,
    };
    let db_res = with_core(|core| core.store.insert_task(&task));
    db_res.map(|_| id).map_err(|e| e.to_string())
}

pub fn focuscore_update_task_fields(
    id: String,
    title: String,
    notes: String,
    repeat_rule: String,
) -> Result<(), String> {
    with_core(|core| {
        let mut task = core
            .store
            .get_task(&id)
            .map_err(|e| e.to_string())?
            .ok_or_else(|| "task not found".to_string())?;
        let trimmed = title.trim();
        if !trimmed.is_empty() {
            task.title = trimmed.to_string();
        }
        task.notes = notes;
        task.repeat_rule = match repeat_rule.as_str() {
            "daily" | "weekdays" | "weekly" | "monthly" | "yearly" | "custom" => repeat_rule,
            _ => "none".into(),
        };
        core.store
            .update_task(&task)
            .map(|_| ())
            .map_err(|e| e.to_string())
    })
}

pub fn focuscore_set_task_schedule(
    id: String,
    scheduled_date: Option<String>,
    scheduled_time_min: Option<i32>,
    duration_min: Option<i32>,
) -> Result<(), String> {
    let normalized_date = match scheduled_date {
        Some(d) => {
            let trimmed = d.trim();
            if trimmed.is_empty() {
                None
            } else {
                parse_day(trimmed).ok_or_else(|| format!("invalid scheduled_date: {trimmed}"))?;
                Some(trimmed.to_string())
            }
        }
        None => None,
    };
    with_core(|core| {
        let mut task = core
            .store
            .get_task(&id)
            .map_err(|e| e.to_string())?
            .ok_or_else(|| "task not found".to_string())?;
        task.scheduled_date = normalized_date;
        task.scheduled_time_min = scheduled_time_min
            .filter(|&m| m >= 0)
            .map(|m| m.clamp(0, 1439));
        task.duration_min = duration_min.filter(|&d| d > 0).map(|d| d.clamp(1, 1440));
        task.snoozed_until_ms = None;
        task.updated_at = time_now_ms();
        core.store
            .update_task(&task)
            .map(|_| ())
            .map_err(|e| e.to_string())
    })
}

pub fn focuscore_set_task_reminder(
    id: String,
    enabled: bool,
    reminder_time_min: Option<i32>,
    reminder_offset_min: i32,
) -> Result<(), String> {
    with_core(|core| {
        let mut task = core
            .store
            .get_task(&id)
            .map_err(|e| e.to_string())?
            .ok_or_else(|| "task not found".to_string())?;
        task.reminder_enabled = enabled;
        task.reminder_time_min = reminder_time_min
            .filter(|&m| m >= 0)
            .map(|m| m.clamp(0, 1439));
        task.reminder_offset_min = reminder_offset_min.clamp(0, 10080);
        task.snoozed_until_ms = None;
        task.updated_at = time_now_ms();
        core.store
            .update_task(&task)
            .map(|_| ())
            .map_err(|e| e.to_string())
    })
}

pub fn focuscore_set_task_repeat(
    id: String,
    repeat_rule: String,
    repeat_interval: i32,
    repeat_unit: String,
    repeat_weekdays: String,
) -> Result<(), String> {
    with_core(|core| {
        let mut task = core
            .store
            .get_task(&id)
            .map_err(|e| e.to_string())?
            .ok_or_else(|| "task not found".to_string())?;
        task.repeat_rule = match repeat_rule.as_str() {
            "daily" | "weekdays" | "weekly" | "monthly" | "yearly" | "custom" => repeat_rule,
            _ => "none".into(),
        };
        task.repeat_interval = repeat_interval.clamp(1, 99);
        task.repeat_unit = match repeat_unit.as_str() {
            "day" | "week" | "month" | "year" => repeat_unit,
            _ => "day".into(),
        };
        task.repeat_weekdays = normalize_weekdays(&repeat_weekdays);
        task.snoozed_until_ms = None;
        task.updated_at = time_now_ms();
        core.store
            .update_task(&task)
            .map(|_| ())
            .map_err(|e| e.to_string())
    })
}

pub fn focuscore_snooze_task(id: String, snoozed_until_ms: Option<i64>) -> Result<(), String> {
    with_core(|core| {
        let mut task = core
            .store
            .get_task(&id)
            .map_err(|e| e.to_string())?
            .ok_or_else(|| "task not found".to_string())?;
        task.snoozed_until_ms = snoozed_until_ms.filter(|&ms| ms > 0);
        task.updated_at = time_now_ms();
        core.store
            .update_task(&task)
            .map(|_| ())
            .map_err(|e| e.to_string())
    })
}

pub fn focuscore_set_task_timebox(
    id: String,
    start_min: i32,
    duration_min: i32,
    scheduled_date: Option<String>,
) -> Result<(), String> {
    with_core(|core| {
        let mut task = core
            .store
            .get_task(&id)
            .map_err(|e| e.to_string())?
            .ok_or_else(|| "task not found".to_string())?;
        if start_min < 0 {
            task.timebox_start_min = None;
            task.timebox_duration_min = None;
        } else {
            let day = scheduled_date
                .filter(|s| !s.is_empty())
                .or_else(|| task.scheduled_date.clone());
            // Keep one task per slot on that day when reassigning.
            if let Some(ref d) = day {
                if let Ok(existing) = core.store.list_tasks(Some(d)) {
                    for mut other in existing {
                        if other.id != id && other.timebox_start_min == Some(start_min) {
                            other.timebox_start_min = None;
                            other.timebox_duration_min = None;
                            let _ = core.store.update_task(&other);
                        }
                    }
                }
            }
            task.scheduled_date = day;
            task.timebox_start_min = Some(start_min);
            task.timebox_duration_min = Some(duration_min.max(5));
        }
        core.store
            .update_task(&task)
            .map(|_| ())
            .map_err(|e| e.to_string())
    })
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
            let next = next_date_for_task(&task, &anchor)
                .ok_or_else(|| format!("unknown repeat rule: {}", task.repeat_rule))?;
            task.scheduled_date = Some(next);
            task.status = "todo".into();
        } else {
            task.status = "done".into();
        }
        task.snoozed_until_ms = None;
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
    with_core(|core| core.timer_state_and_log())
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
    with_core(|core| core.timer_stop_and_log())
}

pub fn focuscore_timer_reset() {
    with_core(|core| core.timer.lock().unwrap().reset());
}

pub fn focuscore_sync(base_url: String, token: String) -> Result<SyncResult, String> {
    with_core(|core| {
        core.sync.set_store(Arc::clone(&core.store));
        core.sync.sync_with(&base_url, &token)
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

    #[test]
    fn dirty_tasks_and_subtasks_and_timebox_work() {
        let _db = open_test_db();
        let parent = focuscore_quick_add_with_repeat(
            "Parent task".into(),
            Some("2026-12-07".into()),
            "weekdays".into(),
        )
        .unwrap();
        let child = focuscore_quick_add_subtask(parent.clone(), "Child step".into()).unwrap();

        focuscore_update_task_fields(
            parent.clone(),
            "Parent edited".into(),
            "Some markdown notes".into(),
            "weekly".into(),
        )
        .unwrap();
        focuscore_set_task_timebox(parent.clone(), 540, 30, Some("2026-12-07".into())).unwrap();

        let p = focuscore_get_task(parent.clone()).unwrap();
        assert_eq!(p.title, "Parent edited");
        assert_eq!(p.notes, "Some markdown notes");
        assert_eq!(p.repeat_rule, "weekly");
        assert_eq!(p.timebox_start_min, Some(540));
        assert_eq!(p.timebox_duration_min, Some(30));

        let c = focuscore_get_task(child).unwrap();
        assert_eq!(c.parent_id.as_deref(), Some(parent.as_str()));

        let dirty = with_core(|core| core.store.dirty_tasks().unwrap());
        assert_eq!(dirty.len(), 2);
        assert!(dirty.iter().any(|t| t.repeat_rule == "weekly"));
    }

    #[test]
    fn stopping_active_work_session_logs_time_entry() {
        let _db = open_test_db();
        let task_id = focuscore_quick_add("Deep work".into(), Some("2026-12-07".into())).unwrap();
        focuscore_timer_start(task_id.clone(), TimerMode::Pomodoro, 1500);
        with_core(|core| {
            let mut timer = core.timer.lock().unwrap();
            // Simulate 45 seconds elapsed via snapshot apply (so started_at is in past).
            let mut snap = timer.snapshot();
            snap.started_at = Some(time_now_ms() - 45_000);
            snap.updated_at += 1;
            timer.apply_snapshot(&snap);
        });
        let logged = focuscore_timer_stop().unwrap_or(0);
        assert!(logged >= 44, "expected >=44s logged, got {logged}");
        let entries = focuscore_list_time_entries(task_id);
        assert_eq!(entries.len(), 1);
        assert!(entries[0].duration_sec >= 44);
    }

    #[test]
    fn legacy_v0314_database_upgrades_preserving_existing_rows() {
        let _guard = TEST_DB_LOCK.lock().unwrap_or_else(|e| e.into_inner());
        focuscore_close();

        let nano = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .unwrap()
            .as_nanos();
        let path = std::env::temp_dir().join(format!("focuscore-v0314-test-{}.db", nano));
        {
            let conn = rusqlite::Connection::open(&path).unwrap();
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
                    repeat_rule TEXT NOT NULL DEFAULT 'none',
                    created_at INTEGER NOT NULL,
                    updated_at INTEGER NOT NULL,
                    deleted_at INTEGER NULL,
                    is_dirty INTEGER NOT NULL DEFAULT 1
                );
                INSERT INTO tasks (id, title, scheduled_date, repeat_rule, created_at, updated_at)
                VALUES ('old-1', 'Existing v0.3.14 task', '2026-12-09', 'weekly', 1000, 2000);",
            )
            .unwrap();
        }

        focuscore_open(Some(path.to_string_lossy().to_string())).unwrap();
        let existing = focuscore_get_task("old-1".into()).expect("existing row must survive");
        assert_eq!(existing.title, "Existing v0.3.14 task");
        assert_eq!(existing.repeat_rule, "weekly");
        assert_eq!(existing.scheduled_time_min, None);
        assert_eq!(existing.duration_min, None);
        assert_eq!(existing.reminder_time_min, None);
        assert_eq!(existing.reminder_offset_min, 0);
        assert_eq!(existing.snoozed_until_ms, None);
        assert_eq!(existing.repeat_interval, 1);
        assert_eq!(existing.repeat_unit, "day");
        assert_eq!(existing.repeat_weekdays, "");

        focuscore_set_task_schedule(
            "old-1".into(),
            Some("2026-12-10".into()),
            Some(540),
            Some(45),
        )
        .unwrap();
        let updated = focuscore_get_task("old-1".into()).unwrap();
        assert_eq!(updated.scheduled_time_min, Some(540));
        assert_eq!(updated.duration_min, Some(45));

        focuscore_close();
        let _ = std::fs::remove_file(path);
    }

    #[test]
    fn old_task_json_deserializes_with_defaults() {
        let legacy_json = r#"{
            "id": "t1",
            "parent_id": null,
            "title": "Legacy JSON",
            "notes": "",
            "status": "todo",
            "scheduled_date": "2026-12-09",
            "timebox_start_min": null,
            "timebox_duration_min": null,
            "reminder_enabled": true,
            "sort_order": 0,
            "created_at": 1000,
            "updated_at": 1000,
            "deleted_at": null
        }"#;
        let task: Task = serde_json::from_str(legacy_json).unwrap();
        assert_eq!(task.repeat_rule, "none");
        assert_eq!(task.scheduled_time_min, None);
        assert_eq!(task.duration_min, None);
        assert_eq!(task.reminder_time_min, None);
        assert_eq!(task.reminder_offset_min, 0);
        assert_eq!(task.snoozed_until_ms, None);
        assert_eq!(task.repeat_interval, 1);
        assert_eq!(task.repeat_unit, "day");
        assert_eq!(task.repeat_weekdays, "");
    }

    #[test]
    fn abi_scheduling_reminder_repeat_and_snooze_round_trip() {
        let _db = open_test_db();
        let title = std::ffi::CString::new("Scheduled task").unwrap();
        let id_ptr = crate::abi::focuscore_quick_add(title.as_ptr(), std::ptr::null());
        assert!(!id_ptr.is_null());
        let id_str = unsafe { std::ffi::CStr::from_ptr(id_ptr) }
            .to_str()
            .unwrap()
            .to_owned();
        crate::abi::focuscore_string_free(id_ptr as *mut std::os::raw::c_void);
        let id_c = std::ffi::CString::new(id_str.clone()).unwrap();

        // Set schedule (clamping out-of-range values).
        let date_c = std::ffi::CString::new("2026-12-07").unwrap();
        assert_eq!(
            crate::abi::focuscore_set_task_schedule(id_c.as_ptr(), date_c.as_ptr(), 1500, 2000),
            0
        );
        let t = focuscore_get_task(id_str.clone()).unwrap();
        assert_eq!(t.scheduled_date.as_deref(), Some("2026-12-07"));
        assert_eq!(t.scheduled_time_min, Some(1439));
        assert_eq!(t.duration_min, Some(1440));

        // Snooze, then verify changing reminder clears snooze.
        assert_eq!(
            crate::abi::focuscore_snooze_task(id_c.as_ptr(), 9_999_999),
            0
        );
        assert_eq!(
            focuscore_get_task(id_str.clone()).unwrap().snoozed_until_ms,
            Some(9_999_999)
        );
        assert_eq!(
            crate::abi::focuscore_set_task_reminder(id_c.as_ptr(), 1, 540, 1440),
            0
        );
        let t = focuscore_get_task(id_str.clone()).unwrap();
        assert!(t.reminder_enabled);
        assert_eq!(t.reminder_time_min, Some(540));
        assert_eq!(t.reminder_offset_min, 1440);
        assert_eq!(t.snoozed_until_ms, None);

        // Snooze again, then verify changing repeat clears snooze.
        assert_eq!(
            crate::abi::focuscore_snooze_task(id_c.as_ptr(), 8_888_888),
            0
        );
        let rule_c = std::ffi::CString::new("custom").unwrap();
        let unit_c = std::ffi::CString::new("week").unwrap();
        let weekdays_c = std::ffi::CString::new("5, 1, 3, 9, 1").unwrap();
        assert_eq!(
            crate::abi::focuscore_set_task_repeat(
                id_c.as_ptr(),
                rule_c.as_ptr(),
                2,
                unit_c.as_ptr(),
                weekdays_c.as_ptr(),
            ),
            0
        );
        let t = focuscore_get_task(id_str.clone()).unwrap();
        assert_eq!(t.repeat_rule, "custom");
        assert_eq!(t.repeat_interval, 2);
        assert_eq!(t.repeat_unit, "week");
        assert_eq!(t.repeat_weekdays, "1,3,5");
        assert_eq!(t.snoozed_until_ms, None);

        // Snooze, then complete repeating task -> advances to Wed 2026-12-09 and clears snooze.
        assert_eq!(
            crate::abi::focuscore_snooze_task(id_c.as_ptr(), 7_777_777),
            0
        );
        let today_c = std::ffi::CString::new("2026-12-07").unwrap();
        assert_eq!(
            crate::abi::focuscore_complete_task(id_c.as_ptr(), today_c.as_ptr()),
            0
        );
        let t = focuscore_get_task(id_str.clone()).unwrap();
        assert_eq!(t.status, "todo");
        assert_eq!(t.scheduled_date.as_deref(), Some("2026-12-09"));
        assert_eq!(t.snoozed_until_ms, None);

        // Snooze, then clear snooze via <= 0, then snooze and clear via schedule change.
        assert_eq!(
            crate::abi::focuscore_snooze_task(id_c.as_ptr(), 6_666_666),
            0
        );
        assert_eq!(crate::abi::focuscore_snooze_task(id_c.as_ptr(), 0), 0);
        assert_eq!(
            focuscore_get_task(id_str.clone()).unwrap().snoozed_until_ms,
            None
        );

        assert_eq!(
            crate::abi::focuscore_snooze_task(id_c.as_ptr(), 5_555_555),
            0
        );
        assert_eq!(
            crate::abi::focuscore_set_task_schedule(id_c.as_ptr(), std::ptr::null(), -1, -1),
            0
        );
        let t = focuscore_get_task(id_str.clone()).unwrap();
        assert_eq!(t.scheduled_date, None);
        assert_eq!(t.scheduled_time_min, None);
        assert_eq!(t.duration_min, None);
        assert_eq!(t.snoozed_until_ms, None);

        // Snooze, then soft-delete -> clears snooze.
        assert_eq!(
            crate::abi::focuscore_snooze_task(id_c.as_ptr(), 4_444_444),
            0
        );
        assert_eq!(crate::abi::focuscore_delete_task(id_c.as_ptr()), 0);
        let t = focuscore_get_task(id_str).unwrap();
        assert!(t.deleted_at.is_some());
        assert_eq!(t.snoozed_until_ms, None);
    }
}
