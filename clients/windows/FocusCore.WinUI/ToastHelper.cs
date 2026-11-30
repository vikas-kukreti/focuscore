using Microsoft.Windows.AppNotifications;
using Microsoft.Windows.AppNotifications.Builder;

namespace FocusCore.WinUI;

/// <summary>
/// Local app notifications for timer completion, using the Windows App SDK
/// app-notification APIs (no extra notification package required).
/// </summary>
public static class ToastHelper
{
    private static bool _registered;

    public static void Initialize()
    {
        if (_registered) return;
        _registered = true;
        try { AppNotificationManager.Default.Register(); }
        catch { /* notifications unavailable (e.g. disabled by policy) */ }
    }

    public static void ShowTimerComplete()
    {
        try
        {
            var notification = new AppNotificationBuilder()
                .AddText("Focus session complete")
                .AddText("Time for a break.")
                .BuildNotification();
            AppNotificationManager.Default.Show(notification);
        }
        catch
        {
            // Best-effort: notifications can be disabled by policy.
        }
    }
}
