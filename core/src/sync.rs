//! HTTP delta-sync client (POST /sync) using Last-Write-Wins conflict resolution.

use crate::models::{SyncResult, Task, TimeEntry, TimerMode};
use crate::store::Store;
use crate::time_now_ms;
use crate::timer::{TimerEngine, TimerSnapshot};
use serde::{Deserialize, Serialize};
use std::sync::Arc;

const SYNC_PATH: &str = "/sync";
const TIMER_PATH: &str = "/timer";

#[derive(Serialize, Deserialize)]
struct SyncRequest {
    last_sync: i64,
    tasks: Vec<TaskPayload>,
    time_entries: Vec<TimeEntryPayload>,
}

#[derive(Serialize, Deserialize)]
struct TaskPayload {
    id: String,
    parent_id: Option<String>,
    title: String,
    notes: String,
    status: String,
    scheduled_date: Option<String>,
    timebox_start_min: Option<i32>,
    timebox_duration_min: Option<i32>,
    #[serde(default)]
    scheduled_time_min: Option<i32>,
    #[serde(default)]
    duration_min: Option<i32>,
    reminder_enabled: i32,
    #[serde(default)]
    reminder_time_min: Option<i32>,
    #[serde(default)]
    reminder_offset_min: i32,
    #[serde(default)]
    snoozed_until_ms: Option<i64>,
    sort_order: i32,
    #[serde(default)]
    repeat_rule: String,
    #[serde(default = "crate::models::default_repeat_interval")]
    repeat_interval: i32,
    #[serde(default = "crate::models::default_repeat_unit")]
    repeat_unit: String,
    #[serde(default)]
    repeat_weekdays: String,
    created_at: i64,
    updated_at: i64,
    deleted_at: Option<i64>,
    is_dirty: i32,
}

#[derive(Serialize, Deserialize)]
struct TimeEntryPayload {
    id: String,
    task_id: String,
    mode: String,
    started_at: i64,
    ended_at: i64,
    duration_sec: i32,
    created_at: i64,
    updated_at: i64,
    deleted_at: Option<i64>,
    is_dirty: i32,
}

#[derive(Deserialize)]
struct SyncResponse {
    tasks: Vec<TaskPayload>,
    time_entries: Vec<TimeEntryPayload>,
}

pub struct SyncClient {
    base_url: String,
    token: String,
    last_sync: std::sync::Mutex<i64>,
    store: std::sync::Mutex<Option<Arc<Store>>>,
}

impl SyncClient {
    pub fn new(base_url: String, token: String) -> Self {
        Self {
            base_url,
            token,
            last_sync: std::sync::Mutex::new(0),
            store: std::sync::Mutex::new(None),
        }
    }

    pub fn set_store(&self, store: Arc<Store>) {
        *self.store.lock().unwrap() = Some(store);
    }

    pub fn set_last_sync(&self, v: i64) {
        *self.last_sync.lock().unwrap() = v;
    }

    pub fn last_sync(&self) -> i64 {
        *self.last_sync.lock().unwrap()
    }

    pub fn sync_with(&self, base_url: &str, token: &str) -> Result<SyncResult, String> {
        let base_url = base_url.trim().trim_end_matches('/');
        let token = token.trim();
        if base_url.is_empty() || token.is_empty() {
            return Err("sync URL and token are required".into());
        }

        let store = self.store.lock().unwrap().clone();
        let store = store.ok_or("sync store not set")?;

        let stored_url = store
            .get_sync_meta("last_sync_url")
            .ok()
            .flatten()
            .unwrap_or_default();
        let last_sync = if stored_url == base_url {
            store
                .get_sync_meta("last_sync_ms")
                .ok()
                .flatten()
                .and_then(|s| s.parse::<i64>().ok())
                .unwrap_or_else(|| self.last_sync())
        } else {
            0
        };

        let dirty_tasks = store.dirty_tasks().map_err(|e| e.to_string())?;
        let dirty_entries = store.dirty_time_entries().map_err(|e| e.to_string())?;

        let req = SyncRequest {
            last_sync,
            tasks: dirty_tasks.iter().map(task_to_payload).collect(),
            time_entries: dirty_entries.iter().map(entry_to_payload).collect(),
        };

        let client = ureq::Agent::new_with_defaults();
        let response = client
            .post(&format!("{}{}", base_url, SYNC_PATH))
            .header("Authorization", &format!("Bearer {}", token))
            .header("Content-Type", "application/json")
            .send_json(&req)
            .map_err(|e| format!("sync request failed: {}", e))?;
        let mut body = response.into_body();
        let resp: SyncResponse = body
            .read_json()
            .map_err(|e| format!("sync response parse failed: {}", e))?;

        let mut tasks_pulled = 0i32;
        for t in &resp.tasks {
            let existing = store.get_task(&t.id).map_err(|e| e.to_string())?;
            let should_write =
                existing.is_none() || existing.as_ref().unwrap().updated_at <= t.updated_at;
            if should_write {
                let task = Task {
                    id: t.id.clone(),
                    parent_id: t.parent_id.clone(),
                    title: t.title.clone(),
                    notes: t.notes.clone(),
                    status: t.status.clone(),
                    scheduled_date: t.scheduled_date.clone(),
                    timebox_start_min: t.timebox_start_min,
                    timebox_duration_min: t.timebox_duration_min,
                    scheduled_time_min: t.scheduled_time_min,
                    duration_min: t.duration_min,
                    reminder_enabled: t.reminder_enabled != 0,
                    reminder_time_min: t.reminder_time_min,
                    reminder_offset_min: t.reminder_offset_min.max(0),
                    snoozed_until_ms: t.snoozed_until_ms,
                    sort_order: t.sort_order,
                    repeat_rule: if t.repeat_rule.is_empty() {
                        "none".into()
                    } else {
                        t.repeat_rule.clone()
                    },
                    repeat_interval: t.repeat_interval.clamp(1, 99),
                    repeat_unit: if t.repeat_unit.is_empty() {
                        "day".into()
                    } else {
                        t.repeat_unit.clone()
                    },
                    repeat_weekdays: t.repeat_weekdays.clone(),
                    created_at: t.created_at,
                    updated_at: t.updated_at,
                    deleted_at: t.deleted_at,
                };
                store.upsert_synced_task(&task).map_err(|e| e.to_string())?;
                tasks_pulled += 1;
            }
        }

        let mut entries_pulled = 0i32;
        for payload in &resp.time_entries {
            let entry = crate::models::TimeEntry {
                id: payload.id.clone(),
                task_id: payload.task_id.clone(),
                mode: match payload.mode.as_str() {
                    "pomodoro" => TimerMode::Pomodoro,
                    _ => TimerMode::Stopwatch,
                },
                started_at: payload.started_at,
                ended_at: payload.ended_at,
                duration_sec: payload.duration_sec,
                created_at: payload.created_at,
                updated_at: payload.updated_at,
                deleted_at: payload.deleted_at,
            };
            store
                .upsert_synced_time_entry(&entry)
                .map_err(|e| e.to_string())?;
            entries_pulled += 1;
        }

        let pushed_task_ids: Vec<String> = dirty_tasks.iter().map(|t| t.id.clone()).collect();
        let pushed_entry_ids: Vec<String> = dirty_entries.iter().map(|e| e.id.clone()).collect();
        store
            .mark_dirty_cleared("tasks", &pushed_task_ids)
            .map_err(|e| e.to_string())?;
        store
            .mark_dirty_cleared("time_entries", &pushed_entry_ids)
            .map_err(|e| e.to_string())?;

        let now = time_now_ms();
        self.set_last_sync(now);
        let _ = store.set_sync_meta("last_sync_url", base_url);
        let _ = store.set_sync_meta("last_sync_ms", &now.to_string());

        Ok(SyncResult {
            tasks_pushed: dirty_tasks.len() as i32,
            tasks_pulled,
            entries_pushed: dirty_entries.len() as i32,
            entries_pulled,
        })
    }

    pub fn sync(&self) -> Result<SyncResult, String> {
        let base_url = self.base_url.clone();
        let token = self.token.clone();
        self.sync_with(&base_url, &token)
    }
}

fn task_to_payload(t: &Task) -> TaskPayload {
    TaskPayload {
        id: t.id.clone(),
        parent_id: t.parent_id.clone(),
        title: t.title.clone(),
        notes: t.notes.clone(),
        status: t.status.clone(),
        scheduled_date: t.scheduled_date.clone(),
        timebox_start_min: t.timebox_start_min,
        timebox_duration_min: t.timebox_duration_min,
        scheduled_time_min: t.scheduled_time_min,
        duration_min: t.duration_min,
        reminder_enabled: t.reminder_enabled as i32,
        reminder_time_min: t.reminder_time_min,
        reminder_offset_min: t.reminder_offset_min,
        snoozed_until_ms: t.snoozed_until_ms,
        sort_order: t.sort_order,
        repeat_rule: t.repeat_rule.clone(),
        repeat_interval: t.repeat_interval,
        repeat_unit: t.repeat_unit.clone(),
        repeat_weekdays: t.repeat_weekdays.clone(),
        created_at: t.created_at,
        updated_at: t.updated_at,
        deleted_at: t.deleted_at,
        is_dirty: 1,
    }
}

fn entry_to_payload(e: &TimeEntry) -> TimeEntryPayload {
    TimeEntryPayload {
        id: e.id.clone(),
        task_id: e.task_id.clone(),
        mode: match e.mode {
            TimerMode::Pomodoro => "pomodoro",
            TimerMode::Stopwatch => "stopwatch",
        }
        .to_string(),
        started_at: e.started_at,
        ended_at: e.ended_at,
        duration_sec: e.duration_sec,
        created_at: e.created_at,
        updated_at: e.updated_at,
        deleted_at: e.deleted_at,
        is_dirty: 1,
    }
}

/// Cross-device timer heartbeat. The server uses Last-Write-Wins on
/// `updated_at`, so starting/pausing/stopping on one device is reflected on the
/// others, and a break that begins on the laptop shows up on the phone.
pub fn sync_timer(
    base_url: &str,
    token: &str,
    timer: &mut TimerEngine,
    snapshot: &TimerSnapshot,
) -> Result<(), String> {
    let client = ureq::Agent::new_with_defaults();
    let response = client
        .post(&format!("{}{}", base_url.trim_end_matches('/'), TIMER_PATH))
        .header("Authorization", &format!("Bearer {}", token))
        .header("Content-Type", "application/json")
        .send_json(snapshot)
        .map_err(|e| format!("timer sync request failed: {}", e))?;
    let mut body = response.into_body();
    let remote: TimerSnapshot = body
        .read_json()
        .map_err(|e| format!("timer sync response parse failed: {}", e))?;
    timer.apply_snapshot(&remote);
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn old_sync_payload_deserializes_with_defaults() {
        let old_json = r#"{
            "id": "t1",
            "parent_id": null,
            "title": "Old sync task",
            "notes": "",
            "status": "todo",
            "scheduled_date": "2026-12-09",
            "timebox_start_min": null,
            "timebox_duration_min": null,
            "reminder_enabled": 1,
            "sort_order": 0,
            "repeat_rule": "daily",
            "created_at": 1000,
            "updated_at": 2000,
            "deleted_at": null,
            "is_dirty": 0
        }"#;
        let payload: TaskPayload = serde_json::from_str(old_json).unwrap();
        assert_eq!(payload.scheduled_time_min, None);
        assert_eq!(payload.duration_min, None);
        assert_eq!(payload.reminder_time_min, None);
        assert_eq!(payload.reminder_offset_min, 0);
        assert_eq!(payload.snoozed_until_ms, None);
        assert_eq!(payload.repeat_interval, 1);
        assert_eq!(payload.repeat_unit, "day");
        assert_eq!(payload.repeat_weekdays, "");
    }

    #[test]
    fn task_payload_round_trips_new_fields() {
        let task = Task {
            id: "t2".into(),
            parent_id: None,
            title: "Custom repeat".into(),
            notes: "notes".into(),
            status: "todo".into(),
            scheduled_date: Some("2026-12-09".into()),
            timebox_start_min: None,
            timebox_duration_min: None,
            scheduled_time_min: Some(540),
            duration_min: Some(45),
            reminder_enabled: true,
            reminder_time_min: Some(540),
            reminder_offset_min: 1440,
            snoozed_until_ms: Some(1_700_000_000_000),
            sort_order: 2,
            repeat_rule: "custom".into(),
            repeat_interval: 2,
            repeat_unit: "week".into(),
            repeat_weekdays: "1,3,5".into(),
            created_at: 1000,
            updated_at: 2000,
            deleted_at: None,
        };
        let json = serde_json::to_string(&task_to_payload(&task)).unwrap();
        let decoded: TaskPayload = serde_json::from_str(&json).unwrap();
        assert_eq!(decoded.scheduled_time_min, Some(540));
        assert_eq!(decoded.duration_min, Some(45));
        assert_eq!(decoded.reminder_time_min, Some(540));
        assert_eq!(decoded.reminder_offset_min, 1440);
        assert_eq!(decoded.snoozed_until_ms, Some(1_700_000_000_000));
        assert_eq!(decoded.repeat_rule, "custom");
        assert_eq!(decoded.repeat_interval, 2);
        assert_eq!(decoded.repeat_unit, "week");
        assert_eq!(decoded.repeat_weekdays, "1,3,5");
    }
}
