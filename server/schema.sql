-- FocusCore shared SQLite schema (UUIDv7 PKs, Unix epoch ms UTC)
-- Embedded by both the Rust core (`include_str!`) and the Go server.

PRAGMA journal_mode = WAL;

CREATE TABLE IF NOT EXISTS tasks (
    id TEXT PRIMARY KEY,
    parent_id TEXT NULL REFERENCES tasks(id) ON DELETE CASCADE,
    title TEXT NOT NULL,
    notes TEXT NOT NULL DEFAULT '',
    status TEXT NOT NULL DEFAULT 'todo',            -- 'todo' | 'done'
    scheduled_date TEXT NULL,                       -- 'YYYY-MM-DD', NULL = backlog/inbox
    timebox_start_min INTEGER NULL,                 -- minutes from midnight
    timebox_duration_min INTEGER NULL,              -- planned duration in minutes
    scheduled_time_min INTEGER NULL,                -- local start time, minutes from midnight (0-1439)
    duration_min INTEGER NULL,                      -- planned duration in minutes (1-1440)
    reminder_enabled INTEGER NOT NULL DEFAULT 1,
    reminder_time_min INTEGER NULL,                 -- local reminder time, minutes from midnight
    reminder_offset_min INTEGER NOT NULL DEFAULT 0, -- minutes before scheduled reminder time
    snoozed_until_ms INTEGER NULL,                  -- epoch ms when snoozed
    sort_order INTEGER NOT NULL DEFAULT 0,
    repeat_rule TEXT NOT NULL DEFAULT 'none',       -- 'none' | 'daily' | 'weekdays' | 'weekly' | 'monthly' | 'yearly' | 'custom'
    repeat_interval INTEGER NOT NULL DEFAULT 1,     -- custom repeat interval (1-99)
    repeat_unit TEXT NOT NULL DEFAULT 'day',        -- 'day' | 'week' | 'month' | 'year'
    repeat_weekdays TEXT NOT NULL DEFAULT '',       -- CSV of ISO weekdays 1=Mon..7=Sun
    created_at INTEGER NOT NULL,                    -- epoch ms
    updated_at INTEGER NOT NULL,                    -- epoch ms
    deleted_at INTEGER NULL,                        -- soft delete, epoch ms
    is_dirty INTEGER NOT NULL DEFAULT 1
);

CREATE INDEX IF NOT EXISTS idx_tasks_scheduled ON tasks(scheduled_date);
CREATE INDEX IF NOT EXISTS idx_tasks_parent ON tasks(parent_id);
CREATE INDEX IF NOT EXISTS idx_tasks_dirty ON tasks(is_dirty);

CREATE TABLE IF NOT EXISTS time_entries (
    id TEXT PRIMARY KEY,
    task_id TEXT NOT NULL REFERENCES tasks(id) ON DELETE CASCADE,
    mode TEXT NOT NULL,                             -- 'pomodoro' | 'stopwatch'
    started_at INTEGER NOT NULL,                    -- epoch ms
    ended_at INTEGER NOT NULL,                      -- epoch ms
    duration_sec INTEGER NOT NULL,
    created_at INTEGER NOT NULL,
    updated_at INTEGER NOT NULL,
    deleted_at INTEGER NULL,
    is_dirty INTEGER NOT NULL DEFAULT 1
);

CREATE INDEX IF NOT EXISTS idx_time_entries_task ON time_entries(task_id);
CREATE INDEX IF NOT EXISTS idx_time_entries_dirty ON time_entries(is_dirty);

CREATE TABLE IF NOT EXISTS sync_meta (
    key TEXT PRIMARY KEY,
    value TEXT NOT NULL
);

-- One live timer per account, shared by every device. Remaining time is
-- derived from the timestamps, never from a stale stored countdown.
CREATE TABLE IF NOT EXISTS timer_state (
    id INTEGER PRIMARY KEY CHECK (id = 1),
    kind TEXT NOT NULL,                             -- 'idle' | 'starting' | 'running' | 'paused'
    task_id TEXT NULL,
    task_title TEXT NOT NULL DEFAULT '',
    mode TEXT NOT NULL DEFAULT 'pomodoro',          -- 'pomodoro' | 'stopwatch'
    phase TEXT NOT NULL DEFAULT 'work',             -- 'work' | 'break'
    total_sec INTEGER NOT NULL DEFAULT 0,
    started_at INTEGER NULL,
    paused_at INTEGER NULL,
    paused_duration_sec INTEGER NOT NULL DEFAULT 0,
    remaining_sec INTEGER NOT NULL DEFAULT 0,
    break_length_sec INTEGER NOT NULL DEFAULT 0,    -- 0 = no breaks
    updated_at INTEGER NOT NULL DEFAULT 0
);
