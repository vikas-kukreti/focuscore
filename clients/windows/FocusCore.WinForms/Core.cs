using System;
using System.Collections.Generic;
using System.Runtime.InteropServices;
using System.Text.Json;
using System.Text.Json.Serialization;

namespace FocusCore.WinForms;

public enum TimerMode { Pomodoro = 0, Stopwatch = 1 }
public enum TimerStateKind { Idle = 0, Running = 1, Paused = 2, Starting = 3 }
public enum CelebrationKind { BreakStarted, BreakEnded, SessionEnded }

public sealed record Celebration(CelebrationKind Kind, string Quote);

public sealed class TaskItem
{
    [JsonPropertyName("id")] public string Id { get; set; } = string.Empty;
    [JsonPropertyName("parent_id")] public string? ParentId { get; set; }
    [JsonPropertyName("title")] public string Title { get; set; } = string.Empty;
    [JsonPropertyName("notes")] public string Notes { get; set; } = string.Empty;
    [JsonPropertyName("status")] public string Status { get; set; } = "todo";
    [JsonPropertyName("scheduled_date")] public string? ScheduledDate { get; set; }
    [JsonPropertyName("sort_order")] public int SortOrder { get; set; }
    [JsonPropertyName("repeat_rule")] public string RepeatRule { get; set; } = "none";
    [JsonPropertyName("timebox_start_min")] public int? TimeboxStartMin { get; set; }
    [JsonPropertyName("timebox_duration_min")] public int? TimeboxDurationMin { get; set; }
    [JsonPropertyName("updated_at")] public long UpdatedAt { get; set; }

    [JsonIgnore] public bool Done => Status == "done";
    [JsonIgnore] public string StatusText => Done ? "Done" : "To do";
    [JsonIgnore] public string RepeatText => RepeatRule switch
    {
        "daily" => "↻ Daily",
        "weekdays" => "↻ Weekdays",
        "weekly" => "↻ Weekly",
        "monthly" => "↻ Monthly",
        _ => string.Empty,
    };
}

public sealed class TimeEntryItem
{
    [JsonPropertyName("id")] public string Id { get; set; } = string.Empty;
    [JsonPropertyName("task_id")] public string TaskId { get; set; } = string.Empty;
    [JsonPropertyName("mode")] public string Mode { get; set; } = "pomodoro";
    [JsonPropertyName("started_at")] public long StartedAt { get; set; }
    [JsonPropertyName("ended_at")] public long EndedAt { get; set; }
    [JsonPropertyName("duration_sec")] public int DurationSec { get; set; }
    [JsonPropertyName("created_at")] public long CreatedAt { get; set; }
    [JsonPropertyName("updated_at")] public long UpdatedAt { get; set; }
}

[StructLayout(LayoutKind.Sequential)]
public struct TimerState
{
    public int kind;
    public IntPtr task_id;
    public int mode;
    public int remaining_sec;
    public int elapsed_sec;
    public IntPtr phase;
    public int starting_sec;
    public int break_length_sec;
    public long updated_at;

    public bool IsIdle => kind == (int)TimerStateKind.Idle;
    public bool IsStarting => kind == (int)TimerStateKind.Starting;
    public bool IsRunning => kind == (int)TimerStateKind.Running;
    public bool IsPaused => kind == (int)TimerStateKind.Paused;
    public bool IsStopwatch => mode == (int)TimerMode.Stopwatch;
    public bool IsBreak => Marshal.PtrToStringUTF8(phase) == "break";
}

public sealed class CoreService
{
    public static CoreService Instance { get; } = new();

    private bool _open;

    public int BreakLengthSec { get; private set; } = 5 * 60;
    public TimerMode PreferredMode { get; private set; } = TimerMode.Pomodoro;
    public int PreferredDurationSec { get; private set; } = 25 * 60;
    public string CurrentPhase { get; private set; } = "work";
    /// <summary>Last task id seen from the native timer state, or null when idle.</summary>
    public string? TimerTaskId { get; private set; }

    public bool Open(string path)
    {
        if (_open) return true;
        IntPtr p = ToUtf8(path);
        try
        {
            if (Native.focuscore_open(p) != 0) return false;
            _open = true;
            BreakLengthSec = SystemIntegration.GetBreakLength();
            PreferredMode = SystemIntegration.GetSessionMode() == "stopwatch"
                ? TimerMode.Stopwatch
                : TimerMode.Pomodoro;
            PreferredDurationSec = SystemIntegration.GetSessionDurationSec();
            return true;
        }
        finally { Free(p); }
    }

    public void Close()
    {
        if (!_open) return;
        try { Native.focuscore_close(); } catch { }
        _open = false;
    }

    public TimerState State()
    {
        if (!_open) return default;
        TimerState st = Native.focuscore_timer_state();
        TimerTaskId = st.task_id == IntPtr.Zero ? null : Marshal.PtrToStringUTF8(st.task_id);
        if (st.task_id != IntPtr.Zero) Native.focuscore_string_free(st.task_id);
        if (st.phase != IntPtr.Zero)
        {
            CurrentPhase = Marshal.PtrToStringUTF8(st.phase) ?? "work";
            Native.focuscore_string_free(st.phase);
        }
        if (!st.IsIdle && BreakLengthSec != st.break_length_sec)
        {
            BreakLengthSec = Math.Max(0, st.break_length_sec);
            SystemIntegration.SetBreakLength(BreakLengthSec);
        }
        st.task_id = IntPtr.Zero;
        st.phase = IntPtr.Zero;
        return st;
    }

    public string? QuickAdd(string title, string? date, string repeatRule)
    {
        if (!_open) return null;
        IntPtr t = ToUtf8(title);
        IntPtr d = date == null ? IntPtr.Zero : ToUtf8(date);
        IntPtr r = ToUtf8(repeatRule);
        try
        {
            IntPtr id = Native.focuscore_quick_add_with_repeat(t, d, r);
            string? value = Ptr(id);
            if (id != IntPtr.Zero) Native.focuscore_string_free(id);
            return value;
        }
        finally { Free(t); Free(d); Free(r); }
    }

    public string? QuickAddSubtask(string parentId, string title)
    {
        if (!_open) return null;
        IntPtr p = ToUtf8(parentId);
        IntPtr t = ToUtf8(title);
        try
        {
            IntPtr id = Native.focuscore_quick_add_subtask(p, t);
            string? value = Ptr(id);
            if (id != IntPtr.Zero) Native.focuscore_string_free(id);
            return value;
        }
        finally { Free(p); Free(t); }
    }

    public bool UpdateTaskFields(string id, string title, string notes, string repeatRule)
    {
        if (!_open) return false;
        IntPtr i = ToUtf8(id);
        IntPtr t = ToUtf8(title);
        IntPtr n = ToUtf8(notes);
        IntPtr r = ToUtf8(repeatRule);
        try { return Native.focuscore_update_task_fields(i, t, n, r) == 0; }
        finally { Free(i); Free(t); Free(n); Free(r); }
    }

    public bool SetTaskTimebox(string id, int startMin, int durationMin, string? scheduledDate)
    {
        if (!_open) return false;
        IntPtr i = ToUtf8(id);
        IntPtr d = string.IsNullOrEmpty(scheduledDate) ? IntPtr.Zero : ToUtf8(scheduledDate);
        try { return Native.focuscore_set_task_timebox(i, startMin, durationMin, d) == 0; }
        finally { Free(i); Free(d); }
    }

    public bool CompleteTask(string id, string today)
    {
        if (!_open) return false;
        IntPtr i = ToUtf8(id); IntPtr t = ToUtf8(today);
        try { return Native.focuscore_complete_task(i, t) == 0; }
        finally { Free(i); Free(t); }
    }

    public bool SetTaskStatus(string id, string status)
    {
        if (!_open) return false;
        IntPtr i = ToUtf8(id); IntPtr s = ToUtf8(status);
        try { return Native.focuscore_set_task_status(i, s) == 0; }
        finally { Free(i); Free(s); }
    }

    public bool DeleteTask(string id)
    {
        if (!_open) return false;
        IntPtr i = ToUtf8(id);
        try { return Native.focuscore_delete_task(i) == 0; }
        finally { Free(i); }
    }

    public List<TaskItem> ListTasks(string? date = null)
    {
        if (!_open) return new();
        IntPtr d = date == null ? IntPtr.Zero : ToUtf8(date);
        try
        {
            IntPtr json = Native.focuscore_list_tasks_json(d);
            string text = Ptr(json) ?? "[]";
            if (json != IntPtr.Zero) Native.focuscore_string_free(json);
            return JsonSerializer.Deserialize<List<TaskItem>>(text) ?? new();
        }
        catch { return new(); }
        finally { Free(d); }
    }

    public List<TimeEntryItem> ListTimeEntries(string? taskId = null)
    {
        if (!_open) return new();
        IntPtr t = string.IsNullOrEmpty(taskId) ? IntPtr.Zero : ToUtf8(taskId);
        try
        {
            IntPtr json = Native.focuscore_list_time_entries(t);
            string text = Ptr(json) ?? "[]";
            if (json != IntPtr.Zero) Native.focuscore_string_free(json);
            return JsonSerializer.Deserialize<List<TimeEntryItem>>(text) ?? new();
        }
        catch { return new(); }
        finally { Free(t); }
    }

    public int TodayLoggedSeconds()
    {
        var today = DateTime.Today;
        int total = 0;
        foreach (var e in ListTimeEntries())
        {
            var endedLocal = DateTimeOffset.FromUnixTimeMilliseconds(e.EndedAt).LocalDateTime.Date;
            if (endedLocal == today) total += Math.Max(0, e.DurationSec);
        }
        return total;
    }

    public int TaskLoggedSeconds(string taskId)
    {
        int total = 0;
        foreach (var e in ListTimeEntries(taskId))
        {
            total += Math.Max(0, e.DurationSec);
        }
        return total;
    }

    public void SetPreferredSession(TimerMode mode, int durationSec)
    {
        PreferredMode = mode;
        if (durationSec > 0) PreferredDurationSec = durationSec;
        SystemIntegration.SetSessionMode(mode == TimerMode.Stopwatch ? "stopwatch" : "pomodoro");
        SystemIntegration.SetSessionDurationSec(PreferredDurationSec);
    }

    public void TimerStart(string id, TimerMode mode, int totalSec)
    {
        if (!_open) return;
        Native.focuscore_timer_set_break_length(BreakLengthSec);
        IntPtr i = ToUtf8(id);
        try { Native.focuscore_timer_start(i, (int)mode, totalSec); }
        finally { Free(i); }
    }

    public void TimerPause() { if (_open) Native.focuscore_timer_pause(); }
    public void TimerResume() { if (_open) Native.focuscore_timer_resume(); }
    public int TimerStop() => _open ? Native.focuscore_timer_stop() : 0;
    public void TimerReset() { if (_open) Native.focuscore_timer_reset(); }

    public void SetBreakLength(int seconds)
    {
        BreakLengthSec = Math.Max(0, seconds);
        SystemIntegration.SetBreakLength(BreakLengthSec);
        if (_open) Native.focuscore_timer_set_break_length(BreakLengthSec);
    }

    public int Sync(string server, string token)
    {
        if (!_open || string.IsNullOrWhiteSpace(server) || string.IsNullOrWhiteSpace(token)) return -1;
        IntPtr s = ToUtf8(server); IntPtr t = ToUtf8(token);
        try { return Native.focuscore_sync(s, t); }
        finally { Free(s); Free(t); }
    }

    public int SyncTimer(string server, string token)
    {
        if (!_open || string.IsNullOrWhiteSpace(server) || string.IsNullOrWhiteSpace(token)) return -1;
        IntPtr s = ToUtf8(server); IntPtr t = ToUtf8(token);
        try { return Native.focuscore_timer_sync(s, t); }
        finally { Free(s); Free(t); }
    }

    public static string Today() => DateTime.Now.ToString("yyyy-MM-dd");

    private static IntPtr ToUtf8(string value) => Marshal.StringToCoTaskMemUTF8(value);
    private static string? Ptr(IntPtr p) => p == IntPtr.Zero ? null : Marshal.PtrToStringUTF8(p);
    private static void Free(IntPtr p) { if (p != IntPtr.Zero) Marshal.FreeCoTaskMem(p); }
}

internal static class Native
{
    private const string Lib = "focuscore_native.dll";

    [DllImport(Lib, CallingConvention = CallingConvention.Cdecl)] public static extern int focuscore_open(IntPtr path);
    [DllImport(Lib, CallingConvention = CallingConvention.Cdecl)] public static extern void focuscore_close();
    [DllImport(Lib, CallingConvention = CallingConvention.Cdecl)] public static extern IntPtr focuscore_list_tasks_json(IntPtr date);
    [DllImport(Lib, CallingConvention = CallingConvention.Cdecl)] public static extern IntPtr focuscore_quick_add_with_repeat(IntPtr title, IntPtr date, IntPtr repeat);
    [DllImport(Lib, CallingConvention = CallingConvention.Cdecl)] public static extern IntPtr focuscore_quick_add_subtask(IntPtr parentId, IntPtr title);
    [DllImport(Lib, CallingConvention = CallingConvention.Cdecl)] public static extern int focuscore_update_task_fields(IntPtr taskId, IntPtr title, IntPtr notes, IntPtr repeatRule);
    [DllImport(Lib, CallingConvention = CallingConvention.Cdecl)] public static extern int focuscore_set_task_timebox(IntPtr taskId, int startMin, int durationMin, IntPtr scheduledDate);
    [DllImport(Lib, CallingConvention = CallingConvention.Cdecl)] public static extern IntPtr focuscore_list_time_entries(IntPtr taskId);
    [DllImport(Lib, CallingConvention = CallingConvention.Cdecl)] public static extern int focuscore_complete_task(IntPtr id, IntPtr today);
    [DllImport(Lib, CallingConvention = CallingConvention.Cdecl)] public static extern int focuscore_set_task_status(IntPtr id, IntPtr status);
    [DllImport(Lib, CallingConvention = CallingConvention.Cdecl)] public static extern int focuscore_delete_task(IntPtr id);
    [DllImport(Lib, CallingConvention = CallingConvention.Cdecl)] public static extern TimerState focuscore_timer_state();
    [DllImport(Lib, CallingConvention = CallingConvention.Cdecl)] public static extern void focuscore_timer_start(IntPtr id, int mode, int totalSec);
    [DllImport(Lib, CallingConvention = CallingConvention.Cdecl)] public static extern void focuscore_timer_pause();
    [DllImport(Lib, CallingConvention = CallingConvention.Cdecl)] public static extern void focuscore_timer_resume();
    [DllImport(Lib, CallingConvention = CallingConvention.Cdecl)] public static extern int focuscore_timer_stop();
    [DllImport(Lib, CallingConvention = CallingConvention.Cdecl)] public static extern void focuscore_timer_reset();
    [DllImport(Lib, CallingConvention = CallingConvention.Cdecl)] public static extern void focuscore_timer_set_break_length(int seconds);
    [DllImport(Lib, CallingConvention = CallingConvention.Cdecl)] public static extern int focuscore_sync(IntPtr server, IntPtr token);
    [DllImport(Lib, CallingConvention = CallingConvention.Cdecl)] public static extern int focuscore_timer_sync(IntPtr server, IntPtr token);
    [DllImport(Lib, CallingConvention = CallingConvention.Cdecl)] public static extern void focuscore_string_free(IntPtr ptr);
}
