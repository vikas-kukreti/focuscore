using System;
using System.Collections.Generic;
using System.IO;
using System.Runtime.InteropServices;
using System.Threading.Tasks;
using Microsoft.UI.Dispatching;
using Microsoft.UI.Xaml;

namespace FocusCore.WinUI;

/// <summary>
/// Mirror of the Rust `TimerState` returned by `focuscore_timer_state()`.
/// Layout must match `TimerStateAbi` in `core/src/abi.rs` (repr(C), 9 fields).
/// </summary>
[StructLayout(LayoutKind.Sequential)]
public struct TimerState
{
    public int kind;        // 0 Idle, 1 Running, 2 Paused, 3 Starting
    public IntPtr task_id;  // null-terminated UTF-8 string; IntPtr.Zero when none
    public int mode;        // -1 none, else TimerMode discriminant
    public int remaining_sec;
    public int elapsed_sec;
    public IntPtr phase;    // "work" | "break"
    public int starting_sec;
    public int break_length_sec;
    public long updated_at;
}

public enum TimerMode { Pomodoro = 0, Stopwatch = 1 }
public enum TimerStateKind { Idle = 0, Running = 1, Paused = 2, Starting = 3 }
public enum CelebrationKind { BreakStarted, BreakEnded, SessionEnded }

public sealed record Celebration(CelebrationKind Kind, string Quote);

/// <summary>
/// Singleton over the `focuscore_native.dll` C ABI.
///
/// Owns the core database at %LOCALAPPDATA%\FocusCore\focuscore.db and polls the
/// timer engine once a second on a DispatcherTimer, surfacing state changes so
/// the UI, tray tooltip and taskbar progress can stay in sync.
/// </summary>
public sealed class CoreService : IDisposable
{
    public static CoreService Instance { get; } = new CoreService();

    private readonly DispatcherTimer _poll;
    private TimerState _last;          // last polled state (task_id already copied/freed)
    private string? _selectedTaskId;
    private bool _nativeReady;
    private int _syncTick;

    public int BreakLengthSec { get; private set; } = 5 * 60;

    public event Action<TimerState>? TimerStateChanged;
    public event Action? TimerCompleted; // Raised when the timer transitions Running -> Idle.
    public event Action<Celebration>? Celebration;

    private CoreService()
    {
        BreakLengthSec = SystemIntegration.GetBreakLength();
        _poll = new DispatcherTimer { Interval = TimeSpan.FromSeconds(1) };
        _poll.Tick += (_, _) => Poll();
    }

    /// <summary>Opens the core database. Creates the parent folder if missing.</summary>
    public bool Initialize(string dbPath)
    {
        try
        {
            var dir = Path.GetDirectoryName(dbPath);
            if (!string.IsNullOrEmpty(dir)) Directory.CreateDirectory(dir);
        }
        catch { /* best effort; open will report failure if the path is unusable */ }

        IntPtr pathPtr = IntPtr.Zero;
        try
        {
            pathPtr = StringToUtf8Ptr(dbPath); // open reads the path synchronously
            int rc = Native.focuscore_open(pathPtr);
            if (rc != 0) return false;

            _nativeReady = true;
            _poll.Start();
            return true;
        }
        catch (Exception ex) when (ex is DllNotFoundException
                                      or BadImageFormatException
                                      or EntryPointNotFoundException)
        {
            // The native core is optional: keep the managed UI usable even when
            // the DLL is missing or built for a different architecture/CRT.
            _nativeReady = false;
            return false;
        }
        finally
        {
            FreeString(pathPtr);
        }
    }

    public void Shutdown()
    {
        _poll.Stop();
        if (_nativeReady)
        {
            try { Native.focuscore_close(); }
            catch (Exception ex) when (ex is DllNotFoundException
                                          or BadImageFormatException
                                          or EntryPointNotFoundException) { }
            _nativeReady = false;
        }
        if (_last.task_id != IntPtr.Zero)
        {
            try { Native.focuscore_string_free(_last.task_id); }
            catch (Exception ex) when (ex is DllNotFoundException
                                          or BadImageFormatException
                                          or EntryPointNotFoundException) { }
            _last.task_id = IntPtr.Zero;
        }
    }

    public void Dispose() => Shutdown();

    /// <summary>Task selected in the UI (used by tray "Complete Task" and toasts).</summary>
    public string? SelectedTaskId
    {
        get => _selectedTaskId;
        set => _selectedTaskId = value;
    }

    public TimerState TimerState => _last;

    /// <summary>True when the timer is currently running.</summary>
    public bool TimerIsRunning => _last.kind == (int)TimerStateKind.Running;

    /// <summary>True when no work/break session is active.</summary>
    public bool TimerIsIdle => _last.kind == (int)TimerStateKind.Idle;

    /// <summary>True while the current session is a break.</summary>
    public bool TimerIsBreak => PtrToString(_last.phase) == "break";

    /// <summary>True when the timer is paused.</summary>
    public bool TimerIsPaused => _last.kind == (int)TimerStateKind.Paused;

    /// <summary>Remaining seconds from the last polled state.</summary>
    public int RemainingSec => _last.remaining_sec;

    /// <summary>Quick-add a top-level task. Returns the new task id, or null on failure.</summary>
    public string? QuickAdd(string title, string? scheduledDate = null, string repeatRule = "none")
    {
        if (!_nativeReady) return null;
        IntPtr titlePtr = StringToUtf8Ptr(title ?? "");
        IntPtr datePtr = scheduledDate == null ? IntPtr.Zero : StringToUtf8Ptr(scheduledDate);
        IntPtr rulePtr = StringToUtf8Ptr(repeatRule);
        try
        {
            IntPtr idPtr = repeatRule == "none"
                ? Native.focuscore_quick_add(titlePtr, datePtr)
                : Native.focuscore_quick_add_with_repeat(titlePtr, datePtr, rulePtr);
            string? id = PtrToString(idPtr);
            if (idPtr != IntPtr.Zero) Native.focuscore_string_free(idPtr); // returned CString is owned by the caller
            return string.IsNullOrEmpty(id) ? null : id;
        }
        finally
        {
            FreeString(titlePtr);
            FreeString(datePtr);
            FreeString(rulePtr);
        }
    }

    /// <summary>Soft-deletes a task through the core.</summary>
    public bool DeleteTask(string taskId)
    {
        if (!_nativeReady) return false;
        IntPtr idPtr = StringToUtf8Ptr(taskId);
        try { return Native.focuscore_delete_task(idPtr) == 0; }
        finally { FreeString(idPtr); }
    }

    /// <summary>Sets a task status directly ("todo" / "done").</summary>
    public bool SetTaskStatus(string taskId, string status)
    {
        if (!_nativeReady) return false;
        IntPtr idPtr = StringToUtf8Ptr(taskId);
        IntPtr statusPtr = StringToUtf8Ptr(status);
        try
        {
            return Native.focuscore_set_task_status(idPtr, statusPtr) == 0;
        }
        finally
        {
            FreeString(idPtr);
            FreeString(statusPtr);
        }
    }

    /// <summary>
    /// Completes a task. Repeating tasks advance to their next occurrence and stay
    /// open; one-off tasks are marked done. `today` is the local YYYY-MM-DD.
    /// </summary>
    public bool CompleteTask(string taskId, string today)
    {
        if (!_nativeReady) return false;
        IntPtr idPtr = StringToUtf8Ptr(taskId);
        IntPtr todayPtr = StringToUtf8Ptr(today);
        try
        {
            return Native.focuscore_complete_task(idPtr, todayPtr) == 0;
        }
        finally
        {
            FreeString(idPtr);
            FreeString(todayPtr);
        }
    }

    /// <summary>
    /// Live tasks as JSON (all tasks when <paramref name="scheduledDate"/> is null,
    /// otherwise a YYYY-MM-DD filter). Null when the core is unavailable.
    /// </summary>
    public string? ListTasksJson(string? scheduledDate = null)
    {
        if (!_nativeReady) return null;
        IntPtr datePtr = scheduledDate == null ? IntPtr.Zero : StringToUtf8Ptr(scheduledDate);
        try
        {
            IntPtr jsonPtr = Native.focuscore_list_tasks_json(datePtr);
            string? json = PtrToString(jsonPtr);
            if (jsonPtr != IntPtr.Zero) Native.focuscore_string_free(jsonPtr);
            return string.IsNullOrEmpty(json) ? null : json;
        }
        finally
        {
            FreeString(datePtr);
        }
    }

    public void TimerStart(string taskId, TimerMode mode, int totalSec)
    {
        if (!_nativeReady) return;
        Native.focuscore_timer_set_break_length(BreakLengthSec);
        IntPtr ptr = StringToUtf8Ptr(taskId);
        try { Native.focuscore_timer_start(ptr, (int)mode, totalSec); }
        finally { FreeString(ptr); }
        _ = Task.Run(SyncTimer);
    }

    /// <summary>0 = no breaks, otherwise 300 (5 min) or 600 (10 min).</summary>
    public void SetBreakLength(int seconds)
    {
        BreakLengthSec = Math.Max(0, seconds);
        SystemIntegration.SetBreakLength(BreakLengthSec);
        if (!_nativeReady) return;
        try { Native.focuscore_timer_set_break_length(BreakLengthSec); }
        catch (Exception ex) when (ex is DllNotFoundException
                                      or BadImageFormatException
                                      or EntryPointNotFoundException) { }
        _ = Task.Run(SyncTimer);
    }

    /// <summary>Pushes/pulls the live timer so every device shares work and breaks.</summary>
    public int SyncTimer()
    {
        if (!_nativeReady) return -1;
        string url = SystemIntegration.GetSyncServerURL();
        string token = SystemIntegration.GetSyncToken();
        if (string.IsNullOrWhiteSpace(url) || string.IsNullOrWhiteSpace(token)) return -1;
        IntPtr urlPtr = StringToUtf8Ptr(url);
        IntPtr tokPtr = StringToUtf8Ptr(token);
        try { return Native.focuscore_timer_sync(urlPtr, tokPtr); }
        finally { FreeString(urlPtr); FreeString(tokPtr); }
    }

    public void TimerStop() { if (_nativeReady) Native.focuscore_timer_stop(); }
    public void TimerPause() { if (_nativeReady) Native.focuscore_timer_pause(); }
    public void TimerResume() { if (_nativeReady) Native.focuscore_timer_resume(); }
    public void TimerReset() { if (_nativeReady) Native.focuscore_timer_reset(); }

    /// <summary>Log a finished interval. Returns the entry id.</summary>
    public string? InsertTimeEntry(
        string id,
        string taskId,
        TimerMode mode,
        long startedAt,
        long endedAt,
        int durationSec,
        long createdAt,
        long updatedAt)
    {
        if (!_nativeReady) return null;
        IntPtr idPtr = StringToUtf8Ptr(id);
        IntPtr tidPtr = StringToUtf8Ptr(taskId);
        try
        {
            IntPtr outPtr = Native.focuscore_insert_time_entry(
                idPtr, tidPtr, (int)mode, startedAt, endedAt, durationSec, createdAt, updatedAt);
            string? idOut = PtrToString(outPtr);
            if (outPtr != IntPtr.Zero) Native.focuscore_string_free(outPtr);
            return string.IsNullOrEmpty(idOut) ? null : idOut;
        }
        finally
        {
            FreeString(idPtr);
            FreeString(tidPtr);
        }
    }

    /// <summary>JSON list of time entries for a task (raw string from the core).</summary>
    public string? ListTimeEntriesJson(string taskId)
    {
        if (!_nativeReady) return null;
        IntPtr tidPtr = StringToUtf8Ptr(taskId);
        try
        {
            IntPtr jsonPtr = Native.focuscore_list_time_entries(tidPtr);
            string? json = PtrToString(jsonPtr);
            if (jsonPtr != IntPtr.Zero) Native.focuscore_string_free(jsonPtr);
            return json;
        }
        finally { FreeString(tidPtr); }
    }

    /// <summary>One delta-sync round-trip. 0 = ok, non-zero = failure.</summary>
    public int Sync(string baseUrl, string token)
    {
        if (!_nativeReady) return -1;
        IntPtr urlPtr = StringToUtf8Ptr(baseUrl);
        IntPtr tokPtr = StringToUtf8Ptr(token);
        try { return Native.focuscore_sync(urlPtr, tokPtr); }
        finally { FreeString(urlPtr); FreeString(tokPtr); }
    }

    // ------------------------------------------------------------------
    // Internal: poll the timer engine once per second.
    // ------------------------------------------------------------------
    private void Poll()
    {
        if (!_nativeReady) return;

        TimerState st;
        try
        {
            st = Native.focuscore_timer_state();
        }
        catch (Exception ex) when (ex is DllNotFoundException
                                      or BadImageFormatException
                                      or EntryPointNotFoundException)
        {
            _nativeReady = false;
            _poll.Stop();
            return;
        }

        // Copy owned strings out of the struct before releasing them.
        string previousPhase = PtrToString(_last.phase);
        string phase = PtrToString(st.phase);
        bool previousRunning = _last.kind == (int)TimerStateKind.Running;
        bool wasWork = previousRunning && previousPhase == "work";
        bool wasBreak = previousRunning && previousPhase == "break";

        if (st.task_id != IntPtr.Zero)
        {
            Native.focuscore_string_free(st.task_id);
            st.task_id = IntPtr.Zero;
        }
        if (st.phase != IntPtr.Zero)
        {
            Native.focuscore_string_free(st.phase);
            st.phase = IntPtr.Zero;
        }

        bool completed = wasWork && st.kind == (int)TimerStateKind.Idle
            && _last.remaining_sec > 0 && st.remaining_sec == 0;

        // Release the previous state's owned strings before overwriting.
        if (_last.task_id != IntPtr.Zero) Native.focuscore_string_free(_last.task_id);
        if (_last.phase != IntPtr.Zero) Native.focuscore_string_free(_last.phase);
        _last = st;

        TimerStateChanged?.Invoke(st);

        if (wasWork && st.kind == (int)TimerStateKind.Running && phase == "break")
        {
            Celebration?.Invoke(new Celebration(CelebrationKind.BreakStarted, Quotes.BreakQuote()));
        }
        else if (wasBreak && st.kind == (int)TimerStateKind.Idle)
        {
            Celebration?.Invoke(new Celebration(CelebrationKind.BreakEnded, Quotes.EndQuote()));
        }
        else if (completed)
        {
            TimerCompleted?.Invoke();
            Celebration?.Invoke(new Celebration(CelebrationKind.SessionEnded, Quotes.EndQuote()));
        }

        // Heartbeat the server every three seconds while the app is open.
        _syncTick += 1;
        if (_syncTick % 3 == 0) _ = Task.Run(SyncTimer);
    }

    // ------------------------------------------------------------------
    // String marshaling helpers (C ABI = null-terminated ANSI/UTF-8 strings).
    // ------------------------------------------------------------------
    private static IntPtr StringToUtf8Ptr(string s) => Marshal.StringToCoTaskMemUTF8(s);
    private static void FreeString(IntPtr ptr)
    {
        if (ptr != IntPtr.Zero) Marshal.FreeCoTaskMem(ptr);
    }

    private static string PtrToString(IntPtr ptr) => ptr == IntPtr.Zero ? string.Empty : Marshal.PtrToStringUTF8(ptr)!;
}

internal static class Native
{
    // The managed app assembly is FocusCore.dll; Windows paths are
    // case-insensitive, so the native core must use a distinct file name.
    private const string LibraryName = "focuscore_native.dll";

    [DllImport(LibraryName, CallingConvention = CallingConvention.Cdecl)]
    public static extern IntPtr focuscore_version();

    [DllImport(LibraryName, CallingConvention = CallingConvention.Cdecl)]
    public static extern int focuscore_open(IntPtr dbPath);

    [DllImport(LibraryName, CallingConvention = CallingConvention.Cdecl)]
    public static extern void focuscore_close();

    [DllImport(LibraryName, CallingConvention = CallingConvention.Cdecl)]
    public static extern IntPtr focuscore_quick_add(IntPtr title, IntPtr scheduledDate);

    [DllImport(LibraryName, CallingConvention = CallingConvention.Cdecl)]
    public static extern IntPtr focuscore_list_tasks_json(IntPtr scheduledDate);

    [DllImport(LibraryName, CallingConvention = CallingConvention.Cdecl)]
    public static extern IntPtr focuscore_quick_add_with_repeat(
        IntPtr title, IntPtr scheduledDate, IntPtr repeatRule);

    [DllImport(LibraryName, CallingConvention = CallingConvention.Cdecl)]
    public static extern int focuscore_complete_task(IntPtr taskId, IntPtr today);

    [DllImport(LibraryName, CallingConvention = CallingConvention.Cdecl)]
    public static extern int focuscore_set_task_status(IntPtr taskId, IntPtr status);

    [DllImport(LibraryName, CallingConvention = CallingConvention.Cdecl)]
    public static extern int focuscore_delete_task(IntPtr taskId);

    [DllImport(LibraryName, CallingConvention = CallingConvention.Cdecl)]
    public static extern TimerState focuscore_timer_state();

    [DllImport(LibraryName, CallingConvention = CallingConvention.Cdecl)]
    public static extern void focuscore_timer_start(IntPtr taskId, int mode, int totalSec);

    [DllImport(LibraryName, CallingConvention = CallingConvention.Cdecl)]
    public static extern void focuscore_timer_pause();

    [DllImport(LibraryName, CallingConvention = CallingConvention.Cdecl)]
    public static extern void focuscore_timer_resume();

    [DllImport(LibraryName, CallingConvention = CallingConvention.Cdecl)]
    public static extern int focuscore_timer_stop();

    [DllImport(LibraryName, CallingConvention = CallingConvention.Cdecl)]
    public static extern void focuscore_timer_reset();

    [DllImport(LibraryName, CallingConvention = CallingConvention.Cdecl)]
    public static extern void focuscore_timer_set_break_length(int seconds);

    [DllImport(LibraryName, CallingConvention = CallingConvention.Cdecl)]
    public static extern int focuscore_timer_sync(IntPtr baseUrl, IntPtr token);

    [DllImport(LibraryName, CallingConvention = CallingConvention.Cdecl)]
    public static extern IntPtr focuscore_insert_time_entry(
        IntPtr id, IntPtr taskId, int mode,
        long startedAt, long endedAt, int durationSec, long createdAt, long updatedAt);

    [DllImport(LibraryName, CallingConvention = CallingConvention.Cdecl)]
    public static extern IntPtr focuscore_list_time_entries(IntPtr taskId);

    [DllImport(LibraryName, CallingConvention = CallingConvention.Cdecl)]
    public static extern int focuscore_sync(IntPtr baseUrl, IntPtr token);

    [DllImport(LibraryName, CallingConvention = CallingConvention.Cdecl)]
    public static extern void focuscore_string_free(IntPtr ptr);
}
