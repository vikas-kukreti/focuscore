# Task Scheduling, Duration, Reminders, Snooze, and Custom Repeat

**Status:** implemented in v0.3.15
**Scope:** Rust core, Go sync server, Android, macOS, Windows

This spec adds the scheduling fields shown in the supplied TickTick reference screenshots while keeping FocusCore local-first and backward compatible.

## 1. Data model

Add these columns to `tasks` in `server/schema.sql`:

| Column | Type | Default | Meaning |
|---|---|---|---|
| `scheduled_time_min` | INTEGER NULL | NULL | Local start time, minutes from midnight (0–1439). NULL = all-day. |
| `duration_min` | INTEGER NULL | NULL | Planned task duration in minutes (1–1440). NULL = unspecified. |
| `reminder_time_min` | INTEGER NULL | NULL | Local reminder time, minutes from midnight. NULL = no reminder. |
| `reminder_offset_min` | INTEGER NOT NULL | 0 | Minutes before the scheduled day's reminder time: 0, 1440, 2880, 4320, or 10080. |
| `snoozed_until_ms` | INTEGER NULL | NULL | Epoch ms. While in the future, the reminder is deferred to this instant. |
| `repeat_interval` | INTEGER NOT NULL | 1 | Custom repeat interval (1–99). |
| `repeat_unit` | TEXT NOT NULL | `'day'` | Custom repeat unit: `day`, `week`, `month`, `year`. |
| `repeat_weekdays` | TEXT NOT NULL | `''` | CSV of ISO weekdays 1=Mon … 7=Sun for custom weekly repeats. Empty = same weekday as the anchor. |

`repeat_rule` keeps its existing values and gains `yearly` and `custom`:

- `none`, `daily`, `weekdays`, `weekly`, `monthly`, `yearly`, `custom`.
- For `custom`, `repeat_interval`, `repeat_unit`, and `repeat_weekdays` define the recurrence.
- For non-custom rules, the extra repeat columns are ignored.

`reminder_enabled` stays. A reminder is only schedulable when `reminder_enabled = 1`, `reminder_time_min` is non-null, and `scheduled_date` is non-null.

Existing databases get the new columns through idempotent `ALTER TABLE` migrations in both the Rust store and the Go server. Existing task rows default to no time, no duration, no reminder time, interval 1, unit `day`, empty weekdays, and no snooze.

## 2. Reminder timing

For a task with a scheduled date and reminder time:

```
fire_at = local_datetime(scheduled_date, reminder_time_min) - reminder_offset_min * 60_000
if snoozed_until_ms > now:
    fire_at = snoozed_until_ms
```

- `reminder_offset_min = 0` → on the day at the reminder time.
- `1440` → 1 day early, `2880` → 2 days early, `4320` → 3 days early, `10080` → 1 week early.
- If `fire_at <= now`, do not schedule a new notification; the user can still snooze from a visible reminder.
- Snooze sets `snoozed_until_ms = now + snooze_duration` and marks the task dirty for sync.
- Completing, deleting, rescheduling, or changing the reminder clears `snoozed_until_ms`.
- Reminders are scheduled locally on each device. Sync carries the fields, so every client can schedule the same reminder. A snooze on one device propagates; clients reschedule after sync.

Default reminder time when enabling a reminder: **09:00 local**. Default offset: **0** (on the day).

## 3. Duration and task time

- `scheduled_time_min` and `duration_min` are display/planning fields.
- A task row/card shows `HH:MM · Nm` when present.
- Starting a focus session on a task uses `duration_min * 60` as the initial Pomodoro length when set; otherwise use the existing per-task duration/preferred duration fallback.
- Duration is planned length, not a due time. No timebox behavior returns.

## 4. Custom repeat semantics

`next_date` must support:

- `daily` — next day.
- `weekdays` — next Mon–Fri.
- `weekly` — next same weekday.
- `monthly` — next month, clamp to the last valid day.
- `yearly` — next year, clamp Feb 29.
- `custom`:
  - unit `day`: add `interval` days.
  - unit `week`:
    - with empty `repeat_weekdays`: add `interval * 7` days.
    - with selected weekdays: pick the next selected ISO weekday strictly after the anchor. If the week rolls over, advance by `interval` weeks from the anchor week and pick the first selected weekday in that week.
  - unit `month`: add `interval` months, clamp the day.
  - unit `year`: add `interval` years, clamp Feb 29.
- `repeat_interval` is clamped to 1–99.
- No end-date/occurrence limit in this pass.

## 5. FFI / interfaces

Add typed FFI functions (and C#/Swift wrappers) so desktop clients can update the new fields without replacing the whole task:

- `focuscore_set_task_schedule(id, scheduled_date, scheduled_time_min, duration_min) -> int`
- `focuscore_set_task_reminder(id, enabled, reminder_time_min, reminder_offset_min) -> int`
- `focuscore_set_task_repeat(id, repeat_rule, repeat_interval, repeat_unit, repeat_weekdays) -> int`
- `focuscore_snooze_task(id, snoozed_until_ms) -> int`

Use nullable C strings / sentinel values consistently with the existing ABI. Update the macOS header and the Windows `Native` imports.

## 6. Sync and server

- Extend the Rust `Task` model and `TaskPayload` with all new fields using serde defaults for old payloads.
- Extend the Go `taskRow`, push SQL, and pull SQL with the new fields.
- Extend `server/schema.sql` and add an idempotent column migration in Go.
- Extend Android's local task JSON, sync payload, and task model.
- Keep old clients compatible: unknown/missing fields must default safely.

## 7. Platform UI and notifications

### Android

- Task detail: Date, Time, Duration, Reminder, Repeat rows/pills.
- Date/time/duration sheets: month calendar, time picker, duration presets + custom.
- Reminder sheet: None, On the day, 1/2/3 days early, 1 week early, time picker (09:00 default).
- Custom repeat sheet: interval, unit, weekday chips.
- Reminder scheduling via `AlarmManager` + `BroadcastReceiver`; notification actions Snooze 10m, Snooze 1h, Complete. Reschedule on app start, boot, task changes, and sync. Handle exact-alarm permission with an inexact fallback.
- Task rows show time/duration/reminder/repeat badges.

### macOS

- Task detail inspector: Date, Time, Duration, Reminder, Repeat rows.
- Reminder scheduling via `UNUserNotificationCenter` with a `task-reminder` category and Snooze 10m, Snooze 1h, Complete actions.
- Reschedule all pending task reminders after task load, edits, completion, and sync; cancel on delete.
- Use `UNCalendarNotificationTrigger` for date reminders and `UNTimeIntervalNotificationTrigger` for snoozes.

### Windows

- Task detail: Date, Time, Duration, Reminder, Repeat rows.
- Reminder scheduling with a lightweight timer while the tray app is running; show a native reminder popup with Snooze 10m, Snooze 1h, Complete.
- Persist snooze and reschedule after task changes/sync.
- No new Windows App SDK dependency.

## 8. Validation

- Rust: recurrence unit tests for all rules/custom weekdays, migration tests, FFI update/snooze tests.
- Go: sync round-trip tests for new fields and legacy database migration.
- Android: unit tests for custom recurrence, reminder calculation, snooze/reschedule, and build/smoke.
- macOS/Windows: compile via CI and preserve existing smoke/builds.
- Release only after all clients sync the new fields and schedule reminders locally.
