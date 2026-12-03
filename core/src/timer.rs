//! Deterministic timer engine.
//!
//! State is derived from monotonic UTC timestamps:
//!   - Starting: the five-second "get ready" countdown before work begins
//!   - Running: started_at + paused_duration -> remaining = total - elapsed
//!   - Paused: remaining frozen at pause time
//!
//! Pomodoro sessions roll into a configurable break (5 min, 10 min, or none)
//! when work ends, then back to idle when the break ends. No sleep loops are
//! used; every client derives the same state from these timestamps.

use serde::{Deserialize, Serialize};

use crate::models::{TimerMode, TimerState, TimerStateKind};
use crate::time_now_ms;

/// Default pomodoro work length (seconds).
const DEFAULT_WORK_SEC: i32 = 25 * 60;
/// Five seconds of "get ready" before the first work second is counted.
pub const START_COUNTDOWN_SEC: i32 = 5;
/// Breaks are opt-in per session; five minutes is the friendly default.
pub const DEFAULT_BREAK_SEC: i32 = 5 * 60;

#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum TimerPhase {
    Work,
    Break,
}

impl TimerPhase {
    pub fn as_str(&self) -> &'static str {
        match self {
            TimerPhase::Work => "work",
            TimerPhase::Break => "break",
        }
    }

    pub fn from_str(value: &str) -> Self {
        if value == "break" {
            TimerPhase::Break
        } else {
            TimerPhase::Work
        }
    }
}

/// Serializable snapshot exchanged with the sync server and other clients.
#[derive(Clone, Debug, Serialize, Deserialize, PartialEq)]
pub struct TimerSnapshot {
    pub kind: String, // idle | starting | running | paused
    pub task_id: Option<String>,
    pub task_title: String,
    pub mode: String, // pomodoro | stopwatch
    pub phase: String,
    pub total_sec: i32,
    pub started_at: Option<i64>,
    pub paused_at: Option<i64>,
    pub paused_duration_sec: i32,
    pub remaining_sec: i32,
    pub break_length_sec: i32,
    pub updated_at: i64,
}

impl TimerSnapshot {
    pub fn idle() -> Self {
        Self {
            kind: "idle".into(),
            task_id: None,
            task_title: String::new(),
            mode: "pomodoro".into(),
            phase: "work".into(),
            total_sec: DEFAULT_WORK_SEC,
            started_at: None,
            paused_at: None,
            paused_duration_sec: 0,
            remaining_sec: DEFAULT_WORK_SEC,
            break_length_sec: DEFAULT_BREAK_SEC,
            updated_at: 0,
        }
    }
}

pub struct TimerEngine {
    task_id: Option<String>,
    mode: TimerMode,
    phase: TimerPhase,
    total_sec: i32,
    started_at: Option<i64>,
    paused_duration_sec: i32, // accumulated paused time while running
    paused_at: Option<i64>,   // set when paused, None when running
    remaining_sec: i32,       // frozen remaining when paused/stopped
    break_length_sec: i32,
    updated_at: i64,
}

impl Default for TimerEngine {
    fn default() -> Self {
        Self::new()
    }
}

impl TimerEngine {
    pub fn new() -> Self {
        Self {
            task_id: None,
            mode: TimerMode::Pomodoro,
            phase: TimerPhase::Work,
            total_sec: DEFAULT_WORK_SEC,
            started_at: None,
            paused_duration_sec: 0,
            paused_at: None,
            remaining_sec: DEFAULT_WORK_SEC,
            break_length_sec: DEFAULT_BREAK_SEC,
            updated_at: 0,
        }
    }

    /// Returns the current state, advancing work -> break -> idle when needed.
    ///
    /// This is intentionally mutating: any client poll can be the one that
    /// observes the end of a phase, and the transition must be persisted and
    /// pushed to the other devices.
    pub fn state(&mut self) -> TimerState {
        self.advance_if_finished();

        let now = time_now_ms();
        let starting =
            self.started_at.is_some() && self.paused_at.is_none() && self.started_at.unwrap() > now;
        let kind = if starting {
            TimerStateKind::Starting
        } else if self.started_at.is_some() && self.paused_at.is_none() {
            TimerStateKind::Running
        } else if self.started_at.is_some() && self.paused_at.is_some() {
            TimerStateKind::Paused
        } else {
            TimerStateKind::Idle
        };

        let remaining = self.current_remaining().max(0);
        let elapsed = (self.total_sec - remaining).max(0).min(self.total_sec);
        TimerState {
            kind,
            task_id: self.task_id.clone(),
            mode: Some(self.mode.clone()),
            remaining_sec: remaining,
            elapsed_sec: elapsed,
            phase: self.phase.as_str().to_string(),
            starting_sec: self.starting_sec(),
            break_length_sec: self.break_length_sec,
            updated_at: self.updated_at,
        }
    }

    /// Moves work -> break or break -> idle exactly once.
    fn advance_if_finished(&mut self) {
        if self.mode != TimerMode::Pomodoro || self.started_at.is_none() || self.paused_at.is_some()
        {
            return;
        }
        if self.current_remaining() > 0 {
            return;
        }

        let now = time_now_ms();
        if self.phase == TimerPhase::Work && self.break_length_sec > 0 {
            self.phase = TimerPhase::Break;
            self.total_sec = self.break_length_sec;
            self.started_at = Some(now);
            self.paused_duration_sec = 0;
            self.remaining_sec = self.total_sec;
        } else {
            self.phase = TimerPhase::Work;
            self.started_at = None;
            self.paused_at = None;
            self.paused_duration_sec = 0;
            self.remaining_sec = 0;
        }
        self.updated_at = now;
    }

    /// Current remaining seconds derived from wall-clock (not stored).
    fn current_remaining(&self) -> i32 {
        if self.started_at.is_none() {
            return self.remaining_sec;
        }
        if self.paused_at.is_some() {
            return self.remaining_sec;
        }
        let now = time_now_ms();
        let started = self.started_at.unwrap();
        if now <= started {
            // Still in the five-second get-ready window.
            return self.total_sec;
        }
        let elapsed_ms = (now - started).max(0) - (self.paused_duration_sec as i64) * 1000;
        (self.total_sec - (elapsed_ms / 1000) as i32).max(0)
    }

    fn starting_sec(&self) -> i32 {
        let Some(started) = self.started_at else {
            return 0;
        };
        if self.paused_at.is_some() {
            return 0;
        }
        let now = time_now_ms();
        if now >= started {
            return 0;
        }
        (((started - now) + 999) / 1000) as i32
    }

    pub fn start(&mut self, task_id: String, mode: TimerMode, total_sec: i32) {
        let now = time_now_ms();
        // If resuming a paused timer, keep remaining_sec and add the paused
        // duration gap so paused time isn't double counted.
        if self.paused_at.is_some() {
            let pause_elapsed_ms = now - self.paused_at.unwrap();
            self.paused_duration_sec += (pause_elapsed_ms / 1000) as i32;
            self.paused_at = None;
        } else {
            // Fresh start: reset remaining to total and show the get-ready
            // countdown before the first work second is counted.
            self.phase = TimerPhase::Work;
            self.total_sec = total_sec;
            self.remaining_sec = total_sec;
            self.started_at = Some(now + (START_COUNTDOWN_SEC as i64) * 1000);
            self.paused_duration_sec = 0;
        }
        self.task_id = Some(task_id);
        self.mode = mode;
        self.updated_at = now;
    }

    pub fn pause(&mut self) {
        if self.started_at.is_none() || self.paused_at.is_some() {
            return;
        }
        let now = time_now_ms();
        self.remaining_sec = self.current_remaining().max(0);
        self.paused_at = Some(now);
        self.updated_at = now;
    }

    pub fn resume(&mut self) {
        if self.paused_at.is_none() {
            return;
        }
        let now = time_now_ms();
        let pause_elapsed_ms = now - self.paused_at.unwrap();
        self.paused_duration_sec += (pause_elapsed_ms / 1000) as i32;
        self.paused_at = None;
        // Resume immediately; the get-ready countdown is only for fresh starts.
        let elapsed = self.total_sec - self.remaining_sec.max(0);
        self.started_at = Some(now - (elapsed as i64) * 1000);
        self.updated_at = now;
    }

    pub fn stop(&mut self) -> Option<i32> {
        let _ = self.started_at?;
        let completed_sec = (self.total_sec - self.current_remaining().max(0)).max(0);
        // Reset to idle but keep the user's break preference.
        self.started_at = None;
        self.paused_at = None;
        self.paused_duration_sec = 0;
        self.phase = TimerPhase::Work;
        self.remaining_sec = self.total_sec;
        self.updated_at = time_now_ms();
        Some(completed_sec)
    }

    pub fn reset(&mut self) {
        let break_length = self.break_length_sec;
        *self = Self::new();
        self.break_length_sec = break_length;
        self.updated_at = time_now_ms();
    }

    /// Sets the break length (0 = no breaks). Persisted by the sync snapshot so
    /// a session started on another device keeps the same cadence.
    pub fn set_break_length(&mut self, seconds: i32) {
        self.break_length_sec = seconds.max(0);
        self.updated_at = time_now_ms();
    }

    pub fn break_length_sec(&self) -> i32 {
        self.break_length_sec
    }

    pub fn task_id(&self) -> Option<String> {
        self.task_id.clone()
    }

    pub fn snapshot(&self) -> TimerSnapshot {
        let now = time_now_ms();
        let starting =
            self.started_at.is_some() && self.paused_at.is_none() && self.started_at.unwrap() > now;
        let kind = if starting {
            "starting"
        } else if self.started_at.is_some() && self.paused_at.is_none() {
            "running"
        } else if self.started_at.is_some() && self.paused_at.is_some() {
            "paused"
        } else {
            "idle"
        };
        TimerSnapshot {
            kind: kind.into(),
            task_id: self.task_id.clone(),
            task_title: String::new(),
            mode: match self.mode {
                TimerMode::Pomodoro => "pomodoro".into(),
                TimerMode::Stopwatch => "stopwatch".into(),
            },
            phase: self.phase.as_str().into(),
            total_sec: self.total_sec,
            started_at: self.started_at,
            paused_at: self.paused_at,
            paused_duration_sec: self.paused_duration_sec,
            remaining_sec: self.current_remaining().max(0),
            break_length_sec: self.break_length_sec,
            updated_at: self.updated_at,
        }
    }

    /// Applies a newer snapshot fetched from the sync server. Older/equal
    /// snapshots are ignored so local actions never get visually rolled back.
    pub fn apply_snapshot(&mut self, snapshot: &TimerSnapshot) {
        if snapshot.updated_at <= self.updated_at {
            return;
        }
        self.task_id = snapshot.task_id.clone();
        self.mode = if snapshot.mode == "stopwatch" {
            TimerMode::Stopwatch
        } else {
            TimerMode::Pomodoro
        };
        self.phase = TimerPhase::from_str(&snapshot.phase);
        self.total_sec = snapshot.total_sec.max(0);
        self.started_at = snapshot.started_at;
        self.paused_at = snapshot.paused_at;
        self.paused_duration_sec = snapshot.paused_duration_sec.max(0);
        self.remaining_sec = snapshot.remaining_sec.max(0);
        self.break_length_sec = snapshot.break_length_sec.max(0);
        self.updated_at = snapshot.updated_at;
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn fresh_timer_is_idle() {
        let mut t = TimerEngine::new();
        assert!(matches!(t.state().kind, TimerStateKind::Idle));
    }

    #[test]
    fn start_shows_five_second_get_ready_countdown() {
        let mut t = TimerEngine::new();
        t.start("t1".into(), TimerMode::Pomodoro, 60);
        let st = t.state();
        assert!(matches!(st.kind, TimerStateKind::Starting));
        assert_eq!(st.starting_sec, START_COUNTDOWN_SEC);
        assert_eq!(st.remaining_sec, 60);
    }

    #[test]
    fn start_then_pause_freezes_remaining() {
        let mut t = TimerEngine::new();
        t.start("t1".into(), TimerMode::Pomodoro, 60);
        t.pause();
        let st = t.state();
        assert!(matches!(st.kind, TimerStateKind::Paused));
        assert_eq!(st.remaining_sec, 60);
    }

    #[test]
    fn stop_returns_idle() {
        let mut t = TimerEngine::new();
        t.start("t1".into(), TimerMode::Stopwatch, 100);
        let done = t.stop();
        assert!(done.is_some());
        assert!(matches!(t.state().kind, TimerStateKind::Idle));
    }

    #[test]
    fn remote_snapshot_applies_only_when_newer() {
        let mut t = TimerEngine::new();
        let mut snap = TimerSnapshot::idle();
        snap.updated_at = 100;
        snap.kind = "running".into();
        snap.started_at = Some(1000);
        snap.total_sec = 300;
        snap.break_length_sec = 600;
        t.apply_snapshot(&snap);
        assert_eq!(t.break_length_sec(), 600);

        let mut older = snap.clone();
        older.updated_at = 50;
        older.break_length_sec = 0;
        t.apply_snapshot(&older);
        assert_eq!(t.break_length_sec(), 600);
    }

    #[test]
    fn snapshot_is_json_round_trippable() {
        let mut t = TimerEngine::new();
        t.set_break_length(600);
        t.start("t1".into(), TimerMode::Pomodoro, 1500);
        let json = serde_json::to_string(&t.snapshot()).unwrap();
        let decoded: TimerSnapshot = serde_json::from_str(&json).unwrap();
        assert_eq!(decoded.break_length_sec, 600);
        assert_eq!(decoded.kind, "starting");
    }
}
