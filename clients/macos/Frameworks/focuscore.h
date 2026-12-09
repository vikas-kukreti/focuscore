#ifndef FOCUSCORE_H
#define FOCUSCORE_H

#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

// Returns a version string for the FocusCore library. Static storage; do not free.
const char* focuscore_version(void);

// Opens the FocusCore database at the given path.
// Returns 0 on success, non-zero error code on failure.
int32_t focuscore_open(const char* db_path);

// Closes the FocusCore database.
void focuscore_close(void);

// Quick-adds a task with the given title.
// `scheduled_date` may be NULL. Returns a newly allocated task id, or NULL on
// failure. The caller owns the returned string and must release it with
// focuscore_string_free().
char* focuscore_quick_add(const char* title, const char* scheduled_date);

// Quick-adds a task with an explicit recurrence rule
// ("none" | "daily" | "weekdays" | "weekly" | "monthly" | "yearly" | "custom").
char* focuscore_quick_add_with_repeat(const char* title,
                                      const char* scheduled_date,
                                      const char* repeat_rule);

// Quick-adds a single-level subtask under `parent_id`.
char* focuscore_quick_add_subtask(const char* parent_id, const char* title);

// Updates a task's title, notes, and repeat rule. Returns 0 on success.
int32_t focuscore_update_task_fields(const char* task_id,
                                     const char* title,
                                     const char* notes,
                                     const char* repeat_rule);

// Assigns or clears a task's daily timebox (`start_min < 0` clears). Returns 0 on success.
int32_t focuscore_set_task_timebox(const char* task_id,
                                   int32_t start_min,
                                   int32_t duration_min,
                                   const char* scheduled_date);

// Sets or clears a task's scheduled date, start time, and duration.
// `scheduled_date` may be NULL or "" to clear. `scheduled_time_min < 0` clears
// start time (0..1439); `duration_min <= 0` clears duration (1..1440).
// Changing schedule clears any active snooze. Returns 0 on success.
int32_t focuscore_set_task_schedule(const char* task_id,
                                    const char* scheduled_date,
                                    int32_t scheduled_time_min,
                                    int32_t duration_min);

// Sets or clears a task's reminder configuration. `enabled` is 0 or 1;
// `reminder_time_min < 0` clears reminder time (0..1439); `reminder_offset_min`
// is minutes early (>= 0). Changing reminder clears any active snooze.
// Returns 0 on success.
int32_t focuscore_set_task_reminder(const char* task_id,
                                    int32_t enabled,
                                    int32_t reminder_time_min,
                                    int32_t reminder_offset_min);

// Sets a task's repeat rule ("none" | "daily" | "weekdays" | "weekly" |
// "monthly" | "yearly" | "custom") and custom parameters (`repeat_interval`
// clamped to 1..99, `repeat_unit` "day"|"week"|"month"|"year", `repeat_weekdays`
// CSV of ISO weekdays 1..7). Changing repeat clears any active snooze.
// Returns 0 on success.
int32_t focuscore_set_task_repeat(const char* task_id,
                                  const char* repeat_rule,
                                  int32_t repeat_interval,
                                  const char* repeat_unit,
                                  const char* repeat_weekdays);

// Snoozes a task's reminder until `snoozed_until_ms` (Unix epoch ms UTC),
// or clears snooze when `snoozed_until_ms <= 0`. Returns 0 on success.
int32_t focuscore_snooze_task(const char* task_id, int64_t snoozed_until_ms);

// Lists time entries as JSON (`task_id` may be NULL or "" for all entries).
char* focuscore_list_time_entries(const char* task_id);

// Completes a task. Repeating tasks advance to their next occurrence; `today`
// is the local YYYY-MM-DD. Returns 0 on success.
int32_t focuscore_complete_task(const char* task_id, const char* today);

// Soft-deletes a task. Returns 0 on success.
int32_t focuscore_delete_task(const char* task_id);

// Lists live tasks as a JSON array. `scheduled_date` may be NULL for all tasks
// or a YYYY-MM-DD string for one day. Returns a newly allocated string that the
// caller must release with focuscore_string_free().
char* focuscore_list_tasks_json(const char* scheduled_date);

// Releases a string returned by a focuscore_* function. NULL is ignored.
void focuscore_string_free(void* ptr);

// Sets a task's status ("todo" / "done"). Returns 0 on success.
int32_t focuscore_set_task_status(const char* task_id, const char* status);

// One delta-sync round-trip against `base_url` using `token`.
// Returns 0 on success, non-zero on failure.
int32_t focuscore_sync(const char* base_url, const char* token);

// Timer engine. `mode` is 0 for Pomodoro and 1 for Stopwatch.
void focuscore_timer_start(const char* task_id, int32_t mode, int32_t total_sec);
void focuscore_timer_pause(void);
void focuscore_timer_resume(void);
void focuscore_timer_reset(void);
int32_t focuscore_timer_stop(void);
void focuscore_timer_set_break_length(int32_t seconds);
int32_t focuscore_timer_sync(const char* base_url, const char* token);

// Reads the current timer state through out-parameters. `*task_id` is a newly
// allocated string (or NULL) that the caller must free with
// focuscore_string_free(). This variant avoids a struct-return ABI dependency
// for Swift clients.
void focuscore_timer_state_into(int32_t* kind,
                                const char** task_id,
                                int32_t* mode,
                                int32_t* remaining_sec,
                                int32_t* elapsed_sec,
                                const char** phase,
                                int32_t* starting_sec,
                                int32_t* break_length_sec,
                                int64_t* updated_at);

#ifdef __cplusplus
}
#endif

#endif // FOCUSCORE_H
