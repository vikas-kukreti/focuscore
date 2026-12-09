using System;
using System.Drawing;
using System.Globalization;
using System.Windows.Forms;

namespace FocusCore.WinForms;

/// <summary>
/// Pure reminder-time calculation shared by the polling service and tests.
/// </summary>
internal static class TaskReminderClock
{
    public static DateTime? ComputeFireAt(TaskItem task, DateTime now)
    {
        if (task.Done || !task.ReminderEnabled || task.ReminderTimeMin is not int reminderMin)
        {
            return null;
        }
        if (reminderMin is < 0 or > 1439) return null;
        if (!TryParseDate(task.ScheduledDate, out var date)) return null;

        DateTime fire = date.Date
            .AddMinutes(reminderMin)
            .AddMinutes(-Math.Max(0, task.ReminderOffsetMin));
        if (task.SnoozedUntilMs is long snoozeMs &&
            snoozeMs > DateTimeOffset.UtcNow.ToUnixTimeMilliseconds())
        {
            fire = DateTimeOffset.FromUnixTimeMilliseconds(snoozeMs).LocalDateTime;
        }
        return fire;
    }

    public static bool IsDue(TaskItem task, DateTime now, out DateTime fireAt)
    {
        fireAt = default;
        var fire = ComputeFireAt(task, now);
        if (fire == null) return false;
        fireAt = fire.Value;
        return fireAt <= now && now - fireAt <= TimeSpan.FromHours(24);
    }

    public static string Describe(TaskItem task)
    {
        var parts = new System.Collections.Generic.List<string>();
        if (!string.IsNullOrWhiteSpace(task.ScheduleText)) parts.Add(task.ScheduleText);
        if (task.ReminderTimeMin is int reminderMin)
        {
            parts.Add($"Reminder {reminderMin / 60:00}:{reminderMin % 60:00}");
        }
        if (task.RepeatRule != "none") parts.Add(task.RepeatText);
        return string.Join(" · ", parts);
    }

    public static bool TryParseDate(string? value, out DateTime date)
    {
        date = DateTime.Today;
        if (string.IsNullOrWhiteSpace(value)) return false;
        return DateTime.TryParseExact(
                   value,
                   "yyyy-MM-dd",
                   CultureInfo.InvariantCulture,
                   DateTimeStyles.None,
                   out date)
               || DateTime.TryParse(value, CultureInfo.InvariantCulture, DateTimeStyles.None, out date);
    }
}

/// <summary>
/// Small topmost reminder card while FocusCore runs in the tray. Snooze actions
/// persist through the shared core and reschedule on the next poll.
/// </summary>
internal sealed class ReminderForm : Form
{
    private readonly CoreService _core = CoreService.Instance;
    private readonly TaskItem _task;
    private readonly Action _onChanged;

    public ReminderForm(TaskItem task, Action onChanged)
    {
        _task = task;
        _onChanged = onChanged;

        Text = "FocusCore reminder";
        ClientSize = new Size(460, 220);
        FormBorderStyle = FormBorderStyle.FixedToolWindow;
        MaximizeBox = false;
        MinimizeBox = false;
        ShowInTaskbar = false;
        TopMost = true;
        StartPosition = FormStartPosition.CenterScreen;
        BackColor = FocusTheme.Bg;
        ForeColor = FocusTheme.Text;
        Font = FocusTheme.Ui(9.5f);
        KeyPreview = true;
        KeyDown += (_, e) => { if (e.KeyCode == Keys.Escape) Close(); };

        Controls.Add(new Label
        {
            Text = "REMINDER",
            Location = new Point(22, 18),
            Size = new Size(200, 16),
            Font = FocusTheme.Ui(8.5f, FontStyle.Bold),
            ForeColor = FocusTheme.PauseAccent,
            BackColor = Color.Transparent,
        });

        Controls.Add(new Label
        {
            Text = task.Title,
            Location = new Point(22, 40),
            Size = new Size(416, 34),
            Font = FocusTheme.Ui(13f, FontStyle.Bold),
            ForeColor = FocusTheme.Text,
            BackColor = Color.Transparent,
            AutoEllipsis = true,
        });

        string detail = TaskReminderClock.Describe(task);
        Controls.Add(new Label
        {
            Text = string.IsNullOrWhiteSpace(detail) ? "Task reminder" : detail,
            Location = new Point(22, 78),
            Size = new Size(416, 22),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
            AutoEllipsis = true,
        });

        var snooze10 = FocusTheme.SecondaryButton("Snooze 10m");
        snooze10.Location = new Point(22, 126);
        snooze10.Size = new Size(126, 34);
        snooze10.Click += (_, _) => Snooze(TimeSpan.FromMinutes(10));
        Controls.Add(snooze10);

        var snooze60 = FocusTheme.SecondaryButton("Snooze 1h");
        snooze60.Location = new Point(158, 126);
        snooze60.Size = new Size(118, 34);
        snooze60.Click += (_, _) => Snooze(TimeSpan.FromHours(1));
        Controls.Add(snooze60);

        var complete = FocusTheme.PrimaryButton("Complete");
        complete.Location = new Point(288, 126);
        complete.Size = new Size(150, 34);
        complete.Click += (_, _) =>
        {
            _core.CompleteTask(_task.Id, CoreService.Today());
            _onChanged();
            Close();
        };
        Controls.Add(complete);

        var dismiss = FocusTheme.SecondaryButton("Dismiss");
        dismiss.Location = new Point(22, 174);
        dismiss.Size = new Size(100, 28);
        dismiss.Click += (_, _) => Close();
        Controls.Add(dismiss);
    }

    private void Snooze(TimeSpan duration)
    {
        long until = DateTimeOffset.UtcNow.Add(duration).ToUnixTimeMilliseconds();
        _core.SnoozeTask(_task.Id, until);
        _onChanged();
        Close();
    }
}
