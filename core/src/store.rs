//! SQLite store (WAL mode). All writes set `is_dirty = 1` for sync.

use rusqlite::{params, Connection};
use std::path::Path;
use std::sync::Mutex;

use crate::models::{Task, TimeEntry, TimerMode};
use crate::time_now_ms;

/// Schema is the shared `server/schema.sql` — single source of truth.
const SCHEMA: &str = include_str!("../../server/schema.sql");

const TASK_COLUMNS: &str = "id, parent_id, title, notes, status, scheduled_date, \
    timebox_start_min, timebox_duration_min, scheduled_time_min, duration_min, \
    reminder_enabled, reminder_time_min, reminder_offset_min, snoozed_until_ms, \
    sort_order, repeat_rule, repeat_interval, repeat_unit, repeat_weekdays, \
    created_at, updated_at, deleted_at";

fn task_from_row(r: &rusqlite::Row<'_>) -> rusqlite::Result<Task> {
    Ok(Task {
        id: r.get(0)?,
        parent_id: r.get(1)?,
        title: r.get(2)?,
        notes: r.get(3)?,
        status: r.get(4)?,
        scheduled_date: r.get(5)?,
        timebox_start_min: r.get(6)?,
        timebox_duration_min: r.get(7)?,
        scheduled_time_min: r.get(8)?,
        duration_min: r.get(9)?,
        reminder_enabled: r.get::<_, i32>(10)? != 0,
        reminder_time_min: r.get(11)?,
        reminder_offset_min: r.get(12)?,
        snoozed_until_ms: r.get(13)?,
        sort_order: r.get(14)?,
        repeat_rule: r.get(15)?,
        repeat_interval: r.get(16)?,
        repeat_unit: r.get(17)?,
        repeat_weekdays: r.get(18)?,
        created_at: r.get(19)?,
        updated_at: r.get(20)?,
        deleted_at: r.get(21)?,
    })
}

pub struct Store {
    conn: Mutex<Connection>,
}

impl Store {
    pub fn open(path: &Path) -> rusqlite::Result<Self> {
        let conn = Connection::open(path)?;
        conn.execute_batch(SCHEMA)?;
        // `CREATE TABLE IF NOT EXISTS` cannot add columns to an existing DB.
        // Older pre-alpha builds therefore lack fields such as repeat_rule,
        // which made every insert fail with "Failed to add task". Add any
        // missing columns in place; this is idempotent and safe to re-run.
        Self::upgrade_legacy_schema(&conn)?;
        Ok(Self {
            conn: Mutex::new(conn),
        })
    }

    fn upgrade_legacy_schema(conn: &Connection) -> rusqlite::Result<()> {
        let mut stmt = conn.prepare("PRAGMA table_info(tasks)")?;
        let existing: Vec<String> = stmt
            .query_map([], |row| row.get::<_, String>(1))?
            .filter_map(Result::ok)
            .collect();
        drop(stmt);

        let columns: &[(&str, &str)] = &[
            ("parent_id", "TEXT NULL"),
            ("notes", "TEXT NOT NULL DEFAULT ''"),
            ("status", "TEXT NOT NULL DEFAULT 'todo'"),
            ("scheduled_date", "TEXT NULL"),
            ("timebox_start_min", "INTEGER NULL"),
            ("timebox_duration_min", "INTEGER NULL"),
            ("scheduled_time_min", "INTEGER NULL"),
            ("duration_min", "INTEGER NULL"),
            ("reminder_enabled", "INTEGER NOT NULL DEFAULT 1"),
            ("reminder_time_min", "INTEGER NULL"),
            ("reminder_offset_min", "INTEGER NOT NULL DEFAULT 0"),
            ("snoozed_until_ms", "INTEGER NULL"),
            ("sort_order", "INTEGER NOT NULL DEFAULT 0"),
            ("repeat_rule", "TEXT NOT NULL DEFAULT 'none'"),
            ("repeat_interval", "INTEGER NOT NULL DEFAULT 1"),
            ("repeat_unit", "TEXT NOT NULL DEFAULT 'day'"),
            ("repeat_weekdays", "TEXT NOT NULL DEFAULT ''"),
            ("created_at", "INTEGER NOT NULL DEFAULT 0"),
            ("updated_at", "INTEGER NOT NULL DEFAULT 0"),
            ("deleted_at", "INTEGER NULL"),
            ("is_dirty", "INTEGER NOT NULL DEFAULT 1"),
        ];
        for (name, declaration) in columns {
            if !existing.iter().any(|column| column == name) {
                conn.execute(
                    &format!("ALTER TABLE tasks ADD COLUMN {} {}", name, declaration),
                    [],
                )?;
            }
        }
        Ok(())
    }

    fn conn(&self) -> std::sync::MutexGuard<'_, Connection> {
        self.conn.lock().unwrap()
    }

    /// Insert a task. Returns the task id.
    pub fn insert_task(&self, task: &Task) -> rusqlite::Result<String> {
        self.conn().execute(
            "INSERT INTO tasks (id, parent_id, title, notes, status, scheduled_date, \
             timebox_start_min, timebox_duration_min, scheduled_time_min, duration_min, \
             reminder_enabled, reminder_time_min, reminder_offset_min, snoozed_until_ms, \
             sort_order, repeat_rule, repeat_interval, repeat_unit, repeat_weekdays, \
             created_at, updated_at, deleted_at, is_dirty)
             VALUES (?1,?2,?3,?4,?5,?6,?7,?8,?9,?10,?11,?12,?13,?14,?15,?16,?17,?18,?19,?20,?21,NULL,1)",
            params![
                task.id,
                task.parent_id,
                task.title,
                task.notes,
                task.status,
                task.scheduled_date,
                task.timebox_start_min,
                task.timebox_duration_min,
                task.scheduled_time_min,
                task.duration_min,
                task.reminder_enabled as i32,
                task.reminder_time_min,
                task.reminder_offset_min,
                task.snoozed_until_ms,
                task.sort_order,
                task.repeat_rule,
                task.repeat_interval,
                task.repeat_unit,
                task.repeat_weekdays,
                task.created_at,
                task.updated_at,
            ],
        )?;
        Ok(task.id.clone())
    }

    pub fn list_tasks(&self, scheduled_date: Option<&str>) -> rusqlite::Result<Vec<Task>> {
        let conn = self.conn();
        let (sql, params) = match scheduled_date {
            Some(d) => (
                format!(
                    "SELECT {TASK_COLUMNS} FROM tasks \
                     WHERE scheduled_date = ?1 AND (deleted_at IS NULL) \
                     ORDER BY sort_order, created_at"
                ),
                vec![d.to_string()],
            ),
            None => (
                format!(
                    "SELECT {TASK_COLUMNS} FROM tasks \
                     WHERE (deleted_at IS NULL) \
                     ORDER BY sort_order, created_at"
                ),
                vec![],
            ),
        };
        let mut stmt = conn.prepare(&sql)?;
        let rows = stmt.query_map(rusqlite::params_from_iter(params), task_from_row)?;
        let mut out = Vec::new();
        for row in rows {
            out.push(row?);
        }
        Ok(out)
    }

    pub fn get_task(&self, id: &str) -> rusqlite::Result<Option<Task>> {
        let conn = self.conn();
        let sql = format!("SELECT {TASK_COLUMNS} FROM tasks WHERE id = ?1");
        let result: Result<Task, rusqlite::Error> =
            conn.query_row(&sql, params![id], task_from_row);
        match result {
            Ok(t) => Ok(Some(t)),
            Err(rusqlite::Error::QueryReturnedNoRows) => Ok(None),
            Err(e) => Err(e),
        }
    }

    pub fn update_task(&self, task: &Task) -> rusqlite::Result<usize> {
        let now = time_now_ms();
        self.conn().execute(
            "UPDATE tasks SET title = ?2, notes = ?3, status = ?4, scheduled_date = ?5, \
             timebox_start_min = ?6, timebox_duration_min = ?7, scheduled_time_min = ?8, \
             duration_min = ?9, reminder_enabled = ?10, reminder_time_min = ?11, \
             reminder_offset_min = ?12, snoozed_until_ms = ?13, sort_order = ?14, \
             repeat_rule = ?15, repeat_interval = ?16, repeat_unit = ?17, \
             repeat_weekdays = ?18, updated_at = ?19, deleted_at = ?20, is_dirty = 1 \
             WHERE id = ?1",
            params![
                task.id,
                task.title,
                task.notes,
                task.status,
                task.scheduled_date,
                task.timebox_start_min,
                task.timebox_duration_min,
                task.scheduled_time_min,
                task.duration_min,
                task.reminder_enabled as i32,
                task.reminder_time_min,
                task.reminder_offset_min,
                task.snoozed_until_ms,
                task.sort_order,
                task.repeat_rule,
                task.repeat_interval,
                task.repeat_unit,
                task.repeat_weekdays,
                now,
                task.deleted_at,
            ],
        )
    }

    pub fn delete_task(&self, id: &str) -> rusqlite::Result<usize> {
        let now = time_now_ms();
        // Soft delete the task and any single-level children, clearing any
        // pending snooze and bumping updated_at so incremental sync propagates.
        self.conn().execute(
            "UPDATE tasks SET deleted_at = ?2, snoozed_until_ms = NULL, updated_at = ?2, is_dirty = 1 \
             WHERE id = ?1 OR parent_id = ?1",
            params![id, now],
        )
    }

    pub fn upsert_synced_task(&self, task: &Task) -> rusqlite::Result<usize> {
        self.conn().execute(
            "INSERT INTO tasks (id, parent_id, title, notes, status, scheduled_date, \
             timebox_start_min, timebox_duration_min, scheduled_time_min, duration_min, \
             reminder_enabled, reminder_time_min, reminder_offset_min, snoozed_until_ms, \
             sort_order, repeat_rule, repeat_interval, repeat_unit, repeat_weekdays, \
             created_at, updated_at, deleted_at, is_dirty)
             VALUES (?1,?2,?3,?4,?5,?6,?7,?8,?9,?10,?11,?12,?13,?14,?15,?16,?17,?18,?19,?20,?21,?22,0)
             ON CONFLICT(id) DO UPDATE SET
               parent_id = excluded.parent_id,
               title = excluded.title,
               notes = excluded.notes,
               status = excluded.status,
               scheduled_date = excluded.scheduled_date,
               timebox_start_min = excluded.timebox_start_min,
               timebox_duration_min = excluded.timebox_duration_min,
               scheduled_time_min = excluded.scheduled_time_min,
               duration_min = excluded.duration_min,
               reminder_enabled = excluded.reminder_enabled,
               reminder_time_min = excluded.reminder_time_min,
               reminder_offset_min = excluded.reminder_offset_min,
               snoozed_until_ms = excluded.snoozed_until_ms,
               sort_order = excluded.sort_order,
               repeat_rule = excluded.repeat_rule,
               repeat_interval = excluded.repeat_interval,
               repeat_unit = excluded.repeat_unit,
               repeat_weekdays = excluded.repeat_weekdays,
               created_at = excluded.created_at,
               updated_at = excluded.updated_at,
               deleted_at = excluded.deleted_at,
               is_dirty = 0
             WHERE excluded.updated_at >= tasks.updated_at",
            params![
                task.id,
                task.parent_id,
                task.title,
                task.notes,
                task.status,
                task.scheduled_date,
                task.timebox_start_min,
                task.timebox_duration_min,
                task.scheduled_time_min,
                task.duration_min,
                task.reminder_enabled as i32,
                task.reminder_time_min,
                task.reminder_offset_min,
                task.snoozed_until_ms,
                task.sort_order,
                task.repeat_rule,
                task.repeat_interval,
                task.repeat_unit,
                task.repeat_weekdays,
                task.created_at,
                task.updated_at,
                task.deleted_at,
            ],
        )
    }

    pub fn upsert_synced_time_entry(&self, entry: &TimeEntry) -> rusqlite::Result<usize> {
        self.conn().execute(
            "INSERT INTO time_entries (id, task_id, mode, started_at, ended_at, duration_sec, \
             created_at, updated_at, deleted_at, is_dirty)
             VALUES (?1,?2,?3,?4,?5,?6,?7,?8,?9,0)
             ON CONFLICT(id) DO UPDATE SET
               task_id = excluded.task_id,
               mode = excluded.mode,
               started_at = excluded.started_at,
               ended_at = excluded.ended_at,
               duration_sec = excluded.duration_sec,
               created_at = excluded.created_at,
               updated_at = excluded.updated_at,
               deleted_at = excluded.deleted_at,
               is_dirty = 0
             WHERE excluded.updated_at >= time_entries.updated_at",
            params![
                entry.id,
                entry.task_id,
                match entry.mode {
                    TimerMode::Pomodoro => "pomodoro",
                    TimerMode::Stopwatch => "stopwatch",
                },
                entry.started_at,
                entry.ended_at,
                entry.duration_sec,
                entry.created_at,
                entry.updated_at,
                entry.deleted_at,
            ],
        )
    }

    pub fn get_sync_meta(&self, key: &str) -> rusqlite::Result<Option<String>> {
        let conn = self.conn();
        match conn.query_row(
            "SELECT value FROM sync_meta WHERE key = ?1",
            params![key],
            |r| r.get::<_, String>(0),
        ) {
            Ok(v) => Ok(Some(v)),
            Err(rusqlite::Error::QueryReturnedNoRows) => Ok(None),
            Err(e) => Err(e),
        }
    }

    pub fn set_sync_meta(&self, key: &str, value: &str) -> rusqlite::Result<usize> {
        self.conn().execute(
            "INSERT INTO sync_meta (key, value) VALUES (?1, ?2) \
             ON CONFLICT(key) DO UPDATE SET value = excluded.value",
            params![key, value],
        )
    }

    pub fn insert_time_entry(&self, entry: &TimeEntry) -> rusqlite::Result<String> {
        self.conn().execute(
            "INSERT INTO time_entries (id, task_id, mode, started_at, ended_at, duration_sec, \
             created_at, updated_at, deleted_at, is_dirty)
             VALUES (?1,?2,?3,?4,?5,?6,?7,?8,NULL,1)",
            params![
                entry.id,
                entry.task_id,
                match entry.mode {
                    TimerMode::Pomodoro => "pomodoro",
                    TimerMode::Stopwatch => "stopwatch",
                },
                entry.started_at,
                entry.ended_at,
                entry.duration_sec,
                entry.created_at,
                entry.updated_at,
            ],
        )?;
        Ok(entry.id.clone())
    }

    pub fn list_time_entries_for_task(
        &self,
        task_id: &str,
    ) -> rusqlite::Result<Vec<crate::models::TimeEntry>> {
        let conn = self.conn();
        let mut stmt = conn.prepare(
            "SELECT id, task_id, mode, started_at, ended_at, duration_sec, created_at, updated_at, \
             deleted_at FROM time_entries WHERE task_id = ?1 AND (deleted_at IS NULL) ORDER BY started_at",
        )?;
        let rows = stmt.query_map(params![task_id], |r| {
            Ok(crate::models::TimeEntry {
                id: r.get(0)?,
                task_id: r.get(1)?,
                mode: match r.get::<_, String>(2)?.as_str() {
                    "pomodoro" => crate::models::TimerMode::Pomodoro,
                    _ => crate::models::TimerMode::Stopwatch,
                },
                started_at: r.get(3)?,
                ended_at: r.get(4)?,
                duration_sec: r.get(5)?,
                created_at: r.get(6)?,
                updated_at: r.get(7)?,
                deleted_at: r.get(8)?,
            })
        })?;
        let mut out = Vec::new();
        for row in rows {
            out.push(row?);
        }
        Ok(out)
    }

    pub fn list_all_time_entries(&self) -> rusqlite::Result<Vec<crate::models::TimeEntry>> {
        let conn = self.conn();
        let mut stmt = conn.prepare(
            "SELECT id, task_id, mode, started_at, ended_at, duration_sec, created_at, updated_at, \
             deleted_at FROM time_entries WHERE deleted_at IS NULL ORDER BY started_at",
        )?;
        let rows = stmt.query_map([], |r| {
            Ok(crate::models::TimeEntry {
                id: r.get(0)?,
                task_id: r.get(1)?,
                mode: match r.get::<_, String>(2)?.as_str() {
                    "pomodoro" => crate::models::TimerMode::Pomodoro,
                    _ => crate::models::TimerMode::Stopwatch,
                },
                started_at: r.get(3)?,
                ended_at: r.get(4)?,
                duration_sec: r.get(5)?,
                created_at: r.get(6)?,
                updated_at: r.get(7)?,
                deleted_at: r.get(8)?,
            })
        })?;
        let mut out = Vec::new();
        for row in rows {
            out.push(row?);
        }
        Ok(out)
    }

    /// Dirty task ids for sync (is_dirty = 1), ordered by updated_at.
    /// Dirty tasks for sync (is_dirty = 1), ordered by updated_at.
    pub fn dirty_tasks(&self) -> rusqlite::Result<Vec<Task>> {
        self.list_dirty()
    }

    /// Dirty time entries for sync.
    pub fn dirty_time_entries(&self) -> rusqlite::Result<Vec<crate::models::TimeEntry>> {
        self.list_dirty_time_entries()
    }

    fn list_dirty(&self) -> rusqlite::Result<Vec<Task>> {
        let conn = self.conn();
        let sql =
            format!("SELECT {TASK_COLUMNS} FROM tasks WHERE is_dirty = 1 ORDER BY updated_at");
        let mut stmt = conn.prepare(&sql)?;
        let rows = stmt.query_map([], task_from_row)?;
        let mut out = Vec::new();
        for row in rows {
            out.push(row?);
        }
        Ok(out)
    }

    fn list_dirty_time_entries(&self) -> rusqlite::Result<Vec<crate::models::TimeEntry>> {
        let conn = self.conn();
        let mut stmt = conn.prepare(
            "SELECT id, task_id, mode, started_at, ended_at, duration_sec, created_at, updated_at, \
             deleted_at FROM time_entries WHERE is_dirty = 1 ORDER BY updated_at",
        )?;
        let rows = stmt.query_map([], |r| {
            Ok(crate::models::TimeEntry {
                id: r.get(0)?,
                task_id: r.get(1)?,
                mode: match r.get::<_, String>(2)?.as_str() {
                    "pomodoro" => crate::models::TimerMode::Pomodoro,
                    _ => crate::models::TimerMode::Stopwatch,
                },
                started_at: r.get(3)?,
                ended_at: r.get(4)?,
                duration_sec: r.get(5)?,
                created_at: r.get(6)?,
                updated_at: r.get(7)?,
                deleted_at: r.get(8)?,
            })
        })?;
        let mut out = Vec::new();
        for row in rows {
            out.push(row?);
        }
        Ok(out)
    }

    pub fn mark_dirty_cleared(&self, table: &str, ids: &[String]) -> rusqlite::Result<usize> {
        if ids.is_empty() {
            return Ok(0);
        }
        let mut total = 0usize;
        for id in ids {
            total += self.conn().execute(
                &format!("UPDATE {} SET is_dirty = 0 WHERE id = ?1", table),
                params![id],
            )?;
        }
        Ok(total)
    }
}
