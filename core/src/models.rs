//! Shared data models (plain Rust; mirrored by `interface.udl` for UniFFI).

use serde::{Deserialize, Serialize};

pub fn default_repeat_rule() -> String {
    "none".to_string()
}

pub fn default_repeat_interval() -> i32 {
    1
}

pub fn default_repeat_unit() -> String {
    "day".to_string()
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct Task {
    pub id: String,
    pub parent_id: Option<String>,
    pub title: String,
    pub notes: String,
    pub status: String,                 // 'todo' | 'done'
    pub scheduled_date: Option<String>, // 'YYYY-MM-DD'
    pub timebox_start_min: Option<i32>,
    pub timebox_duration_min: Option<i32>,
    #[serde(default)]
    pub scheduled_time_min: Option<i32>,
    #[serde(default)]
    pub duration_min: Option<i32>,
    pub reminder_enabled: bool,
    #[serde(default)]
    pub reminder_time_min: Option<i32>,
    #[serde(default)]
    pub reminder_offset_min: i32,
    #[serde(default)]
    pub snoozed_until_ms: Option<i64>,
    pub sort_order: i32,
    /// `none` | `daily` | `weekdays` | `weekly` | `monthly` | `yearly` | `custom`
    #[serde(default = "default_repeat_rule")]
    pub repeat_rule: String,
    #[serde(default = "default_repeat_interval")]
    pub repeat_interval: i32,
    #[serde(default = "default_repeat_unit")]
    pub repeat_unit: String,
    #[serde(default)]
    pub repeat_weekdays: String,
    pub created_at: i64,
    pub updated_at: i64,
    pub deleted_at: Option<i64>,
}

#[derive(Clone, Debug)]
pub struct TimeEntry {
    pub id: String,
    pub task_id: String,
    pub mode: TimerMode,
    pub started_at: i64,
    pub ended_at: i64,
    pub duration_sec: i32,
    pub created_at: i64,
    pub updated_at: i64,
    pub deleted_at: Option<i64>,
}

#[derive(Clone, Debug, PartialEq)]
pub enum TimerMode {
    Pomodoro,
    Stopwatch,
}

#[derive(Clone, Debug)]
pub struct TimerState {
    pub kind: TimerStateKind,
    pub task_id: Option<String>,
    pub mode: Option<TimerMode>,
    pub remaining_sec: i32,
    pub elapsed_sec: i32,
    /// `work` | `break`
    pub phase: String,
    /// Seconds left in the five-second pre-start countdown (0 while running).
    pub starting_sec: i32,
    /// 0 = breaks disabled, otherwise 300 or 600.
    pub break_length_sec: i32,
    pub updated_at: i64,
}

#[derive(Clone, Debug, PartialEq)]
pub enum TimerStateKind {
    Idle,
    Starting,
    Running,
    Paused,
}

#[derive(Clone, Debug)]
pub struct SyncResult {
    pub tasks_pushed: i32,
    pub tasks_pulled: i32,
    pub entries_pushed: i32,
    pub entries_pulled: i32,
}
