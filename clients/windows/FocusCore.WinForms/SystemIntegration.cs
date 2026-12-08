using System;
using System.Diagnostics;
using System.IO;
using Microsoft.Win32;

namespace FocusCore.WinForms;

/// <summary>
/// Per-user Windows integration. Everything here writes only under HKCU or
/// %APPDATA%, so it never needs admin rights.
/// </summary>
public static class SystemIntegration
{
    private const string RunKeyPath = @"Software\Microsoft\Windows\CurrentVersion\Run";
    private const string SettingsKeyPath = @"Software\FocusCore";
    private const string ValueName = "FocusCore";

    public static int GetBreakLength()
    {
        using var key = Registry.CurrentUser.OpenSubKey(SettingsKeyPath);
        return key?.GetValue("BreakLengthSec") is int value ? Math.Max(0, value) : 5 * 60;
    }

    public static void SetBreakLength(int seconds)
    {
        using var key = Registry.CurrentUser.CreateSubKey(SettingsKeyPath, writable: true);
        key?.SetValue("BreakLengthSec", Math.Max(0, seconds));
    }

    public static string GetSyncServerURL()
    {
        using var key = Registry.CurrentUser.OpenSubKey(SettingsKeyPath);
        return key?.GetValue("SyncServerURL") as string ?? string.Empty;
    }

    public static string GetSyncToken()
    {
        using var key = Registry.CurrentUser.OpenSubKey(SettingsKeyPath);
        return key?.GetValue("SyncToken") as string ?? string.Empty;
    }

    public static void SaveSyncSettings(string serverURL, string token)
    {
        using var key = Registry.CurrentUser.CreateSubKey(SettingsKeyPath, writable: true);
        key?.SetValue("SyncServerURL", serverURL.Trim());
        key?.SetValue("SyncToken", token.Trim());
    }

    public static string GetSessionMode()
    {
        using var key = Registry.CurrentUser.OpenSubKey(SettingsKeyPath);
        return (key?.GetValue("SessionMode") as string) == "stopwatch" ? "stopwatch" : "pomodoro";
    }

    public static void SetSessionMode(string mode)
    {
        using var key = Registry.CurrentUser.CreateSubKey(SettingsKeyPath, writable: true);
        key?.SetValue("SessionMode", mode == "stopwatch" ? "stopwatch" : "pomodoro");
    }

    public static int GetSessionDurationSec()
    {
        using var key = Registry.CurrentUser.OpenSubKey(SettingsKeyPath);
        return key?.GetValue("SessionDurationSec") is int value && value >= 60 ? value : 25 * 60;
    }

    public static void SetSessionDurationSec(int seconds)
    {
        using var key = Registry.CurrentUser.CreateSubKey(SettingsKeyPath, writable: true);
        key?.SetValue("SessionDurationSec", Math.Max(60, seconds));
    }

    public static int GetTaskDurationSec(string taskId, int fallback = 25 * 60)
    {
        if (string.IsNullOrEmpty(taskId)) return fallback;
        using var key = Registry.CurrentUser.OpenSubKey($@"{SettingsKeyPath}\TaskDurations");
        return key?.GetValue(taskId) is int value && value >= 60 ? value : fallback;
    }

    public static void SetTaskDurationSec(string taskId, int seconds)
    {
        if (string.IsNullOrEmpty(taskId)) return;
        using var key = Registry.CurrentUser.CreateSubKey($@"{SettingsKeyPath}\TaskDurations", writable: true);
        key?.SetValue(taskId, Math.Max(60, seconds));
    }

    public static string ExecutablePath =>
        Environment.ProcessPath
        ?? Process.GetCurrentProcess().MainModule?.FileName
        ?? string.Empty;

    public static string StartMenuShortcutPath => Path.Combine(
        Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData),
        "Microsoft",
        "Windows",
        "Start Menu",
        "Programs",
        "FocusCore.lnk"
    );

    // MARK: - Autostart (HKCU\...\Run)

    public static bool IsAutostartEnabled()
    {
        using var key = Registry.CurrentUser.OpenSubKey(RunKeyPath);
        var value = key?.GetValue(ValueName) as string;
        if (string.IsNullOrEmpty(value)) return false;
        return string.Equals(
            value.Trim('"'),
            ExecutablePath,
            StringComparison.OrdinalIgnoreCase
        );
    }

    public static void SetAutostart(bool enabled)
    {
        using var key = Registry.CurrentUser.CreateSubKey(RunKeyPath, writable: true);
        if (key == null) return;
        if (enabled)
        {
            key.SetValue(ValueName, $"\"{ExecutablePath}\"");
        }
        else
        {
            key.DeleteValue(ValueName, throwOnMissingValue: false);
        }
    }

    // MARK: - Start menu shortcut

    public static bool HasStartMenuShortcut() =>
        File.Exists(StartMenuShortcutPath);

    public static bool AddStartMenuShortcut()
    {
        if (string.IsNullOrEmpty(ExecutablePath)) return false;
        try
        {
            Directory.CreateDirectory(Path.GetDirectoryName(StartMenuShortcutPath)!);
            var workingDir = Path.GetDirectoryName(ExecutablePath)!;
            var script =
                "$s=(New-Object -ComObject WScript.Shell).CreateShortcut('" +
                StartMenuShortcutPath.Replace("'", "''") + "');" +
                "$s.TargetPath='" + ExecutablePath.Replace("'", "''") + "';" +
                "$s.WorkingDirectory='" + workingDir.Replace("'", "''") + "';" +
                "$s.IconLocation='" + ExecutablePath.Replace("'", "''") + ",0';" +
                "$s.Save()";
            RunProcess(
                "powershell.exe",
                "-NoProfile -NonInteractive -ExecutionPolicy Bypass -Command \"" + script + "\""
            );
            return HasStartMenuShortcut();
        }
        catch
        {
            return false;
        }
    }

    public static void RemoveStartMenuShortcut()
    {
        try
        {
            if (HasStartMenuShortcut()) File.Delete(StartMenuShortcutPath);
        }
        catch
        {
            // A locked shortcut is not worth crashing the app over.
        }
    }

    /// <summary>Adds the Start menu shortcut once, unless the user removed it before.</summary>
    public static void EnsureStartMenuShortcut()
    {
        if (HasStartMenuShortcut()) return;
        using var key = Registry.CurrentUser.OpenSubKey(SettingsKeyPath);
        if (key?.GetValue("StartMenuShortcutDisabled") is int disabled && disabled != 0) return;
        AddStartMenuShortcut();
    }

    public static void SetStartMenuShortcutDisabled(bool disabled)
    {
        using var key = Registry.CurrentUser.CreateSubKey(SettingsKeyPath, writable: true);
        key?.SetValue("StartMenuShortcutDisabled", disabled ? 1 : 0);
    }

    public static bool GetSidebarCollapsed()
    {
        using var key = Registry.CurrentUser.OpenSubKey(SettingsKeyPath);
        return key?.GetValue("SidebarCollapsed") is int collapsed && collapsed != 0;
    }

    public static void SetSidebarCollapsed(bool collapsed)
    {
        using var key = Registry.CurrentUser.CreateSubKey(SettingsKeyPath, writable: true);
        key?.SetValue("SidebarCollapsed", collapsed ? 1 : 0);
    }

    private static void RunProcess(string fileName, string arguments)
    {
        var info = new ProcessStartInfo(fileName, arguments)
        {
            UseShellExecute = false,
            CreateNoWindow = true,
        };
        using var process = Process.Start(info);
        process?.WaitForExit(15_000);
    }
}
