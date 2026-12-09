//! C ABI facade consumed by C# via csbindgen-generated P/Invoke bindings.
//!
//! These live in their own module so their `focuscore_*` names don't collide
//! with the UniFFI free functions of the same name in the crate root.

use std::ffi::{CStr, CString};
use std::os::raw::{c_char, c_int, c_void};
use std::ptr;

use crate::models::{TimerMode, TimerStateKind};
use crate::{time_now_ms, with_core, Core, CORE};

// ----- C ABI types (repr(C) so the C# P/Invoke struct layout matches) -----

/// Mirror of `TimerStateKind` as a plain C enum.
#[repr(C)]
pub enum TimerStateKindAbi {
    Idle = 0,
    Running = 1,
    Paused = 2,
    Starting = 3,
}

/// Mirror of `TimerMode` as a plain C enum.
#[repr(C)]
pub enum TimerModeAbi {
    Pomodoro = 0,
    Stopwatch = 1,
}

/// Mirror of `TimerState` returned by value from `focuscore_timer_state()`.
///
/// `task_id` is a null-terminated UTF-8 string allocated with `CString::into_raw`;
/// the caller must copy it and then call `focuscore_string_free` to release it.
#[repr(C)]
pub struct TimerStateAbi {
    pub kind: c_int,            // 0 Idle, 1 Running, 2 Paused, 3 Starting
    pub task_id: *const c_char, // null when none
    pub mode: c_int,            // -1 = none, otherwise a TimerModeAbi discriminant
    pub remaining_sec: c_int,
    pub elapsed_sec: c_int,
    pub phase: *const c_char, // "work" | "break"
    pub starting_sec: c_int,  // 5..1 during the get-ready countdown, else 0
    pub break_length_sec: c_int,
    pub updated_at: i64,
}

/// Release a `*const c_char` / `*mut c_char` previously returned by a focuscore_* function.
#[no_mangle]
pub extern "C" fn focuscore_string_free(ptr: *mut c_void) {
    if !ptr.is_null() {
        unsafe {
            drop(CString::from_raw(ptr as *mut c_char));
        }
    }
}

fn cstr_to_string(ptr: *const c_char) -> String {
    if ptr.is_null() {
        return String::new();
    }
    unsafe { CStr::from_ptr(ptr).to_string_lossy().into_owned() }
}

/// Builds a C string that can be handed across the FFI boundary.
///
/// User text can contain an interior NUL byte, which `CString::new` rejects.
/// Dropping those bytes is safer than panicking across `extern "C"` (which
/// aborts the host process).
fn to_c_string(s: impl Into<String>) -> CString {
    let s: String = s.into();
    CString::new(s.replace('\0', "")).unwrap_or_default()
}

// ----- timer engine -----

#[no_mangle]
pub extern "C" fn focuscore_timer_state() -> TimerStateAbi {
    let st = with_core(|core| core.timer_state_and_log());
    let task_id_ptr = st
        .task_id
        .as_deref()
        .map(|s| to_c_string(s).into_raw() as *const c_char)
        .unwrap_or(ptr::null());
    let mode = match st.mode {
        Some(TimerMode::Pomodoro) => TimerModeAbi::Pomodoro as c_int,
        Some(TimerMode::Stopwatch) => TimerModeAbi::Stopwatch as c_int,
        None => -1,
    };
    let kind = match st.kind {
        TimerStateKind::Idle => TimerStateKindAbi::Idle as c_int,
        TimerStateKind::Running => TimerStateKindAbi::Running as c_int,
        TimerStateKind::Paused => TimerStateKindAbi::Paused as c_int,
        TimerStateKind::Starting => TimerStateKindAbi::Starting as c_int,
    };
    TimerStateAbi {
        kind,
        task_id: task_id_ptr,
        mode,
        remaining_sec: st.remaining_sec,
        elapsed_sec: st.elapsed_sec,
        phase: to_c_string(st.phase).into_raw() as *const c_char,
        starting_sec: st.starting_sec,
        break_length_sec: st.break_length_sec,
        updated_at: st.updated_at,
    }
}

/// Same data as `focuscore_timer_state`, written through out-parameters.
///
/// Swift cannot see the C struct layout without a bridging header, so the macOS
/// client uses this variant instead of relying on a struct-return ABI match.
#[no_mangle]
pub extern "C" fn focuscore_timer_state_into(
    kind: *mut c_int,
    task_id: *mut *const c_char,
    mode: *mut c_int,
    remaining_sec: *mut c_int,
    elapsed_sec: *mut c_int,
    phase: *mut *const c_char,
    starting_sec: *mut c_int,
    break_length_sec: *mut c_int,
    updated_at: *mut i64,
) {
    let st = with_core(|core| core.timer_state_and_log());
    let kind_value = match st.kind {
        TimerStateKind::Idle => TimerStateKindAbi::Idle as c_int,
        TimerStateKind::Running => TimerStateKindAbi::Running as c_int,
        TimerStateKind::Paused => TimerStateKindAbi::Paused as c_int,
        TimerStateKind::Starting => TimerStateKindAbi::Starting as c_int,
    };
    let mode_value = match st.mode {
        Some(TimerMode::Pomodoro) => TimerModeAbi::Pomodoro as c_int,
        Some(TimerMode::Stopwatch) => TimerModeAbi::Stopwatch as c_int,
        None => -1,
    };
    let task_id_ptr = st
        .task_id
        .as_deref()
        .map(|s| to_c_string(s).into_raw() as *const c_char)
        .unwrap_or(ptr::null());
    unsafe {
        if !kind.is_null() {
            *kind = kind_value;
        }
        if !task_id.is_null() {
            *task_id = task_id_ptr;
        }
        if !mode.is_null() {
            *mode = mode_value;
        }
        if !remaining_sec.is_null() {
            *remaining_sec = st.remaining_sec;
        }
        if !elapsed_sec.is_null() {
            *elapsed_sec = st.elapsed_sec;
        }
        if !phase.is_null() {
            *phase = to_c_string(st.phase).into_raw() as *const c_char;
        }
        if !starting_sec.is_null() {
            *starting_sec = st.starting_sec;
        }
        if !break_length_sec.is_null() {
            *break_length_sec = st.break_length_sec;
        }
        if !updated_at.is_null() {
            *updated_at = st.updated_at;
        }
    }
}

#[no_mangle]
pub extern "C" fn focuscore_timer_start(task_id: *const c_char, mode: c_int, total_sec: c_int) {
    let task_id = cstr_to_string(task_id);
    let mode = match mode {
        1 => TimerMode::Stopwatch,
        _ => TimerMode::Pomodoro,
    };
    with_core(|core| {
        let mut t = core.timer.lock().unwrap();
        t.start(task_id, mode, total_sec);
    });
}

#[no_mangle]
pub extern "C" fn focuscore_timer_pause() {
    with_core(|core| core.timer.lock().unwrap().pause());
}

#[no_mangle]
pub extern "C" fn focuscore_timer_resume() {
    with_core(|core| core.timer.lock().unwrap().resume());
}

#[no_mangle]
pub extern "C" fn focuscore_timer_set_break_length(seconds: c_int) {
    with_core(|core| core.timer.lock().unwrap().set_break_length(seconds));
}

/// Pushes and pulls the active timer snapshot. Returns 0 on success.
#[no_mangle]
pub extern "C" fn focuscore_timer_sync(base_url: *const c_char, token: *const c_char) -> c_int {
    match crate::focuscore_timer_sync(cstr_to_string(base_url), cstr_to_string(token)) {
        Ok(_) => 0,
        Err(_) => 1,
    }
}

#[no_mangle]
pub extern "C" fn focuscore_timer_reset() {
    with_core(|core| core.timer.lock().unwrap().reset());
}

#[no_mangle]
pub extern "C" fn focuscore_timer_stop() -> c_int {
    with_core(|core| core.timer_stop_and_log()).unwrap_or(-1)
}

// ----- time entries -----

#[no_mangle]
pub extern "C" fn focuscore_insert_time_entry(
    id: *const c_char,
    task_id: *const c_char,
    mode: c_int,
    started_at: i64,
    ended_at: i64,
    duration_sec: i32,
    created_at: i64,
    updated_at: i64,
) -> *const c_char {
    let id = cstr_to_string(id);
    if id.is_empty() {
        return std::ptr::null::<c_char>();
    }
    let task_id = cstr_to_string(task_id);
    let mode = match mode {
        1 => TimerMode::Stopwatch,
        _ => TimerMode::Pomodoro,
    };
    let res = with_core(|_| {
        crate::focuscore_insert_time_entry(
            id.clone(),
            task_id,
            mode,
            started_at,
            ended_at,
            duration_sec,
            created_at,
            updated_at,
        )
    });
    match res {
        Ok(_) => to_c_string(id).into_raw() as *const c_char,
        Err(_) => std::ptr::null::<c_char>(),
    }
}

#[no_mangle]
pub extern "C" fn focuscore_list_time_entries(task_id: *const c_char) -> *const c_char {
    let task_id = cstr_to_string(task_id);
    let entries = with_core(|core| {
        if task_id.is_empty() {
            core.store.list_all_time_entries().unwrap_or_default()
        } else {
            core.store
                .list_time_entries_for_task(&task_id)
                .unwrap_or_default()
        }
    });
    let mut s = String::from("[");
    for (i, e) in entries.iter().enumerate() {
        if i > 0 {
            s.push(',');
        }
        s.push_str("{\"id\":\"");
        s.push_str(&escape_json(&e.id));
        s.push_str("\",\"task_id\":\"");
        s.push_str(&escape_json(&e.task_id));
        s.push_str("\",\"mode\":\"");
        s.push_str(if e.mode == TimerMode::Pomodoro {
            "pomodoro"
        } else {
            "stopwatch"
        });
        s.push_str("\",\"started_at\":");
        s.push_str(&e.started_at.to_string());
        s.push_str(",\"ended_at\":");
        s.push_str(&e.ended_at.to_string());
        s.push_str(",\"duration_sec\":");
        s.push_str(&e.duration_sec.to_string());
        s.push_str(",\"created_at\":");
        s.push_str(&e.created_at.to_string());
        s.push_str(",\"updated_at\":");
        s.push_str(&e.updated_at.to_string());
        s.push('}');
    }
    s.push(']');
    to_c_string(s).into_raw() as *const c_char
}

fn escape_json(s: &str) -> String {
    let mut out = String::with_capacity(s.len());
    for ch in s.chars() {
        match ch {
            '\\' => out.push_str("\\\\"),
            '"' => out.push_str("\\\""),
            '\n' => out.push_str("\\n"),
            '\r' => out.push_str("\\r"),
            '\t' => out.push_str("\\t"),
            c if c.is_control() => out.push_str(&format!("\\u{:04x}", c as u32)),
            c => out.push(c),
        }
    }
    out
}

// ----- sync -----

#[no_mangle]
pub extern "C" fn focuscore_sync(base_url: *const c_char, token: *const c_char) -> c_int {
    let base_url = cstr_to_string(base_url);
    let token = cstr_to_string(token);
    match with_core(|_| crate::focuscore_sync(base_url, token)) {
        Ok(_) => 0,
        Err(_) => 1,
    }
}

#[no_mangle]
pub extern "C" fn focuscore_version() -> *const c_char {
    c"focuscore 0.3.10".as_ptr()
}

#[no_mangle]
pub extern "C" fn focuscore_open(db_path: *const c_char) -> i32 {
    let path = if db_path.is_null() {
        None
    } else {
        unsafe {
            std::ffi::CStr::from_ptr(db_path)
                .to_str()
                .ok()
                .map(|s| s.to_string())
        }
    };
    match Core::open_with_path(path.as_deref()) {
        Ok(core) => {
            let mut guard = CORE.lock().unwrap_or_else(|e| e.into_inner());
            *guard = Some(core);
            0
        }
        Err(_) => 1,
    }
}

#[no_mangle]
pub extern "C" fn focuscore_close() {
    let mut guard = CORE.lock().unwrap_or_else(|e| e.into_inner());
    *guard = None;
}

#[no_mangle]
pub extern "C" fn focuscore_quick_add(
    title: *const c_char,
    scheduled_date: *const c_char,
) -> *const c_char {
    let title = cstr_to_string(title);
    let date = if scheduled_date.is_null() {
        None
    } else {
        Some(cstr_to_string(scheduled_date))
    };
    match crate::focuscore_quick_add(title, date) {
        Ok(id) => to_c_string(id).into_raw() as *const c_char,
        Err(_) => std::ptr::null::<c_char>(),
    }
}

/// Quick-adds a task with an explicit recurrence rule. Same ownership and return
/// conventions as `focuscore_quick_add`.
#[no_mangle]
pub extern "C" fn focuscore_quick_add_with_repeat(
    title: *const c_char,
    scheduled_date: *const c_char,
    repeat_rule: *const c_char,
) -> *const c_char {
    let title = cstr_to_string(title);
    let date = if scheduled_date.is_null() {
        None
    } else {
        Some(cstr_to_string(scheduled_date))
    };
    let rule = cstr_to_string(repeat_rule);
    match crate::focuscore_quick_add_with_repeat(title, date, rule) {
        Ok(id) => to_c_string(id).into_raw() as *const c_char,
        Err(_) => std::ptr::null::<c_char>(),
    }
}

#[no_mangle]
pub extern "C" fn focuscore_quick_add_subtask(
    parent_id: *const c_char,
    title: *const c_char,
) -> *const c_char {
    let parent_id = cstr_to_string(parent_id);
    let title = cstr_to_string(title);
    if parent_id.is_empty() || title.trim().is_empty() {
        return std::ptr::null::<c_char>();
    }
    match crate::focuscore_quick_add_subtask(parent_id, title.trim().to_string()) {
        Ok(id) => to_c_string(id).into_raw() as *const c_char,
        Err(_) => std::ptr::null::<c_char>(),
    }
}

#[no_mangle]
pub extern "C" fn focuscore_update_task_fields(
    task_id: *const c_char,
    title: *const c_char,
    notes: *const c_char,
    repeat_rule: *const c_char,
) -> c_int {
    let id = cstr_to_string(task_id);
    let title = cstr_to_string(title);
    let notes = cstr_to_string(notes);
    let repeat_rule = cstr_to_string(repeat_rule);
    match crate::focuscore_update_task_fields(id, title, notes, repeat_rule) {
        Ok(_) => 0,
        Err(_) => 1,
    }
}

#[no_mangle]
pub extern "C" fn focuscore_set_task_timebox(
    task_id: *const c_char,
    start_min: c_int,
    duration_min: c_int,
    scheduled_date: *const c_char,
) -> c_int {
    let id = cstr_to_string(task_id);
    let date = if scheduled_date.is_null() {
        None
    } else {
        let s = cstr_to_string(scheduled_date);
        if s.is_empty() {
            None
        } else {
            Some(s)
        }
    };
    match crate::focuscore_set_task_timebox(id, start_min, duration_min, date) {
        Ok(_) => 0,
        Err(_) => 1,
    }
}

/// Sets or clears a task's scheduled date, start time, and duration.
/// `scheduled_date` may be NULL or "" to clear. `scheduled_time_min < 0` clears
/// start time; `duration_min <= 0` clears duration.
#[no_mangle]
pub extern "C" fn focuscore_set_task_schedule(
    task_id: *const c_char,
    scheduled_date: *const c_char,
    scheduled_time_min: c_int,
    duration_min: c_int,
) -> c_int {
    let id = cstr_to_string(task_id);
    let date = if scheduled_date.is_null() {
        None
    } else {
        let s = cstr_to_string(scheduled_date);
        if s.is_empty() {
            None
        } else {
            Some(s)
        }
    };
    let time_min = if scheduled_time_min < 0 {
        None
    } else {
        Some(scheduled_time_min)
    };
    let dur_min = if duration_min <= 0 {
        None
    } else {
        Some(duration_min)
    };
    match crate::focuscore_set_task_schedule(id, date, time_min, dur_min) {
        Ok(_) => 0,
        Err(_) => 1,
    }
}

/// Sets or clears a task's reminder configuration. `enabled` is 0 or 1;
/// `reminder_time_min < 0` clears the reminder time.
#[no_mangle]
pub extern "C" fn focuscore_set_task_reminder(
    task_id: *const c_char,
    enabled: c_int,
    reminder_time_min: c_int,
    reminder_offset_min: c_int,
) -> c_int {
    let id = cstr_to_string(task_id);
    let time_min = if reminder_time_min < 0 {
        None
    } else {
        Some(reminder_time_min)
    };
    match crate::focuscore_set_task_reminder(id, enabled != 0, time_min, reminder_offset_min) {
        Ok(_) => 0,
        Err(_) => 1,
    }
}

/// Sets a task's repeat rule and custom recurrence fields.
#[no_mangle]
pub extern "C" fn focuscore_set_task_repeat(
    task_id: *const c_char,
    repeat_rule: *const c_char,
    repeat_interval: c_int,
    repeat_unit: *const c_char,
    repeat_weekdays: *const c_char,
) -> c_int {
    let id = cstr_to_string(task_id);
    let rule = cstr_to_string(repeat_rule);
    let unit = cstr_to_string(repeat_unit);
    let weekdays = cstr_to_string(repeat_weekdays);
    match crate::focuscore_set_task_repeat(id, rule, repeat_interval, unit, weekdays) {
        Ok(_) => 0,
        Err(_) => 1,
    }
}

/// Snoozes a task until `snoozed_until_ms` (epoch ms UTC), or clears snooze when `<= 0`.
#[no_mangle]
pub extern "C" fn focuscore_snooze_task(task_id: *const c_char, snoozed_until_ms: i64) -> c_int {
    let id = cstr_to_string(task_id);
    let until = if snoozed_until_ms <= 0 {
        None
    } else {
        Some(snoozed_until_ms)
    };
    match crate::focuscore_snooze_task(id, until) {
        Ok(_) => 0,
        Err(_) => 1,
    }
}

/// Soft-deletes a task. Returns 0 on success, non-zero when the id is unknown
/// or the write fails.
#[no_mangle]
pub extern "C" fn focuscore_delete_task(task_id: *const c_char) -> c_int {
    match crate::focuscore_delete_task(cstr_to_string(task_id)) {
        Ok(_) => 0,
        Err(_) => 1,
    }
}

/// Completes a task. Repeating tasks advance to the next occurrence instead of
/// closing; `today` is the caller's local `YYYY-MM-DD`. Returns 0 on success.
#[no_mangle]
pub extern "C" fn focuscore_complete_task(task_id: *const c_char, today: *const c_char) -> c_int {
    match crate::focuscore_complete_task(cstr_to_string(task_id), cstr_to_string(today)) {
        Ok(_) => 0,
        Err(_) => 1,
    }
}

/// Sets a task's status ("todo" / "done"). Returns 0 on success, non-zero when
/// the task id is unknown or the write fails.
#[no_mangle]
pub extern "C" fn focuscore_set_task_status(
    task_id: *const c_char,
    status: *const c_char,
) -> c_int {
    let id = cstr_to_string(task_id);
    let new_status = cstr_to_string(status);
    with_core(|core| match core.store.get_task(&id) {
        Ok(Some(mut task)) => {
            if new_status == "done" {
                task.snoozed_until_ms = None;
            }
            task.status = new_status;
            task.updated_at = time_now_ms();
            core.store.update_task(&task).map(|_| 0).unwrap_or(1)
        }
        _ => 1,
    })
}

/// Lists tasks as a JSON array (the same shape as the `Task` model).
///
/// `scheduled_date` may be NULL to list every live task, or a `YYYY-MM-DD`
/// string to list one day. Returns NULL only if serialization fails; the caller
/// owns the returned string and must release it with `focuscore_string_free`.
#[no_mangle]
pub extern "C" fn focuscore_list_tasks_json(scheduled_date: *const c_char) -> *const c_char {
    let date = cstr_to_string(scheduled_date);
    let filter = if date.is_empty() { None } else { Some(date) };
    let tasks = with_core(|core| core.store.list_tasks(filter.as_deref()).unwrap_or_default());
    match serde_json::to_string(&tasks) {
        Ok(json) => to_c_string(json).into_raw() as *const c_char,
        Err(_) => std::ptr::null::<c_char>(),
    }
}
