using System;
using System.Collections.Generic;
using System.Drawing;
using System.Globalization;
using System.Linq;
using System.Windows.Forms;

namespace FocusCore.WinForms;

/// <summary>
/// Modal editor for task date/time, duration, reminder timing, and recurrence.
/// Keeps the task-detail surface uncluttered while exposing the full scheduling model.
/// </summary>
internal sealed class TaskScheduleForm : Form
{
    private static readonly string[] RepeatItems =
    {
        "None", "Daily", "Weekly", "Monthly", "Yearly", "Every Weekday", "Custom…",
    };

    private static readonly string[] UnitItems = { "Day", "Week", "Month", "Year" };
    private static readonly string[] OffsetItems =
    {
        "On the day", "1 day early", "2 days early", "3 days early", "1 week early",
    };
    private static readonly int[] OffsetMinutes = { 0, 1440, 2880, 4320, 10080 };
    private static readonly string[] WeekdayNames = { "Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun" };
    private static readonly int[] WeekdayIso = { 1, 2, 3, 4, 5, 6, 7 };

    private readonly CoreService _core = CoreService.Instance;
    private readonly TaskItem _task;

    private readonly CheckBox _dateEnabled = new();
    private readonly DateTimePicker _datePicker = new();
    private readonly CheckBox _timeEnabled = new();
    private readonly DateTimePicker _timePicker = new();
    private readonly CheckBox _durationEnabled = new();
    private readonly NumericUpDown _durationInput = new();
    private readonly CheckBox _reminderEnabled = new();
    private readonly DateTimePicker _reminderTime = new();
    private readonly ComboBox _reminderOffset = new();
    private readonly ComboBox _repeat = new();
    private readonly NumericUpDown _repeatInterval = new();
    private readonly ComboBox _repeatUnit = new();
    private readonly CheckBox[] _weekdays = new CheckBox[7];
    private readonly Panel _customPanel = new();
    private readonly Label _snoozeLabel = new();
    private readonly RoundedButton _snoozeClear;

    public TaskScheduleForm(TaskItem task)
    {
        _task = task;
        Text = "Schedule task";
        ClientSize = new Size(560, 650);
        MinimumSize = new Size(520, 620);
        FormBorderStyle = FormBorderStyle.FixedDialog;
        MaximizeBox = false;
        MinimizeBox = false;
        ShowInTaskbar = false;
        StartPosition = FormStartPosition.CenterParent;
        BackColor = FocusTheme.Bg;
        ForeColor = FocusTheme.Text;
        Font = FocusTheme.Ui(9.25f);
        KeyPreview = true;
        KeyDown += (_, e) => { if (e.KeyCode == Keys.Escape) Close(); };

        _snoozeClear = FocusTheme.SecondaryButton("Clear snooze");
        _snoozeClear.Click += (_, _) =>
        {
            _core.SnoozeTask(_task.Id, 0);
            DialogResult = DialogResult.OK;
            Close();
        };

        BuildUi();
        LoadTask();
    }

    private void BuildUi()
    {
        int left = 24;
        int width = ClientSize.Width - 48;
        int y = 20;

        Controls.Add(new Label
        {
            Text = "Schedule & reminder",
            Location = new Point(left, y),
            Size = new Size(width, 28),
            Font = FocusTheme.Ui(14f, FontStyle.Bold),
            ForeColor = FocusTheme.Text,
            BackColor = Color.Transparent,
        });
        y += 38;

        Controls.Add(SectionLabel("DATE & TIME", left, y, width));
        y += 24;

        AddCheck(_dateEnabled, "Date", left, y, 80);
        _datePicker.Location = new Point(left + 90, y - 2);
        _datePicker.Size = new Size(160, 26);
        _datePicker.Format = DateTimePickerFormat.Custom;
        _datePicker.CustomFormat = "ddd, MMM d, yyyy";
        _datePicker.Value = DateTime.Today;
        Controls.Add(_datePicker);
        y += 34;

        AddCheck(_timeEnabled, "Time", left, y, 80);
        _timePicker.Location = new Point(left + 90, y - 2);
        _timePicker.Size = new Size(100, 26);
        _timePicker.Format = DateTimePickerFormat.Custom;
        _timePicker.CustomFormat = "HH:mm";
        _timePicker.ShowUpDown = true;
        _timePicker.Value = DateTime.Today.AddHours(9);
        Controls.Add(_timePicker);
        y += 34;

        AddCheck(_durationEnabled, "Duration", left, y, 90);
        _durationInput.Location = new Point(left + 100, y - 2);
        _durationInput.Size = new Size(90, 26);
        _durationInput.Minimum = 1;
        _durationInput.Maximum = 1440;
        _durationInput.Value = 25;
        Controls.Add(_durationInput);
        Controls.Add(new Label
        {
            Text = "minutes",
            Location = new Point(left + 198, y + 2),
            Size = new Size(80, 20),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
        });
        y += 42;

        Controls.Add(SectionLabel("REMINDER", left, y, width));
        y += 24;

        AddCheck(_reminderEnabled, "Reminder", left, y, 100);
        _reminderTime.Location = new Point(left + 110, y - 2);
        _reminderTime.Size = new Size(90, 26);
        _reminderTime.Format = DateTimePickerFormat.Custom;
        _reminderTime.CustomFormat = "HH:mm";
        _reminderTime.ShowUpDown = true;
        _reminderTime.Value = DateTime.Today.AddHours(9);
        Controls.Add(_reminderTime);

        _reminderOffset.Location = new Point(left + 212, y - 2);
        _reminderOffset.Size = new Size(170, 26);
        _reminderOffset.DropDownStyle = ComboBoxStyle.DropDownList;
        _reminderOffset.Items.AddRange(OffsetItems);
        _reminderOffset.SelectedIndex = 0;
        Controls.Add(_reminderOffset);
        y += 34;

        _snoozeLabel.Location = new Point(left, y);
        _snoozeLabel.Size = new Size(360, 20);
        _snoozeLabel.ForeColor = FocusTheme.TextMuted;
        _snoozeLabel.BackColor = Color.Transparent;
        Controls.Add(_snoozeLabel);
        _snoozeClear.Location = new Point(left + 380, y - 4);
        _snoozeClear.Size = new Size(120, 28);
        _snoozeClear.Visible = false;
        Controls.Add(_snoozeClear);
        y += 42;

        Controls.Add(SectionLabel("REPEAT", left, y, width));
        y += 24;

        _repeat.Location = new Point(left, y);
        _repeat.Size = new Size(220, 26);
        _repeat.DropDownStyle = ComboBoxStyle.DropDownList;
        _repeat.Items.AddRange(RepeatItems);
        _repeat.SelectedIndex = 0;
        _repeat.SelectedIndexChanged += (_, _) => UpdateCustomVisibility();
        Controls.Add(_repeat);
        y += 38;

        _customPanel.Location = new Point(left, y);
        _customPanel.Size = new Size(width, 170);
        _customPanel.BackColor = FocusTheme.Bg;
        Controls.Add(_customPanel);
        y += 178;

        var intervalLabel = new Label
        {
            Text = "Every",
            Location = new Point(0, 4),
            Size = new Size(50, 20),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
        };
        _customPanel.Controls.Add(intervalLabel);

        _repeatInterval.Location = new Point(56, 1);
        _repeatInterval.Size = new Size(64, 26);
        _repeatInterval.Minimum = 1;
        _repeatInterval.Maximum = 99;
        _repeatInterval.Value = 1;
        _customPanel.Controls.Add(_repeatInterval);

        _repeatUnit.Location = new Point(132, 1);
        _repeatUnit.Size = new Size(110, 26);
        _repeatUnit.DropDownStyle = ComboBoxStyle.DropDownList;
        _repeatUnit.Items.AddRange(UnitItems);
        _repeatUnit.SelectedIndex = 0;
        _customPanel.Controls.Add(_repeatUnit);

        var weekdayCaption = new Label
        {
            Text = "On weekdays",
            Location = new Point(0, 42),
            Size = new Size(100, 20),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
        };
        _customPanel.Controls.Add(weekdayCaption);

        for (int i = 0; i < 7; i++)
        {
            var check = new CheckBox
            {
                Text = WeekdayNames[i],
                Location = new Point(104 + i * 56, 40),
                Size = new Size(54, 24),
                ForeColor = FocusTheme.Text,
                BackColor = Color.Transparent,
            };
            _weekdays[i] = check;
            _customPanel.Controls.Add(check);
        }

        _customPanel.Controls.Add(new Label
        {
            Text = "Custom weekly rules use the selected weekdays; leave all unchecked to repeat on the anchor weekday.",
            Location = new Point(0, 74),
            Size = new Size(width, 34),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
        });

        var save = FocusTheme.PrimaryButton("Save");
        save.Location = new Point(ClientSize.Width - 200, ClientSize.Height - 58);
        save.Size = new Size(80, 32);
        save.Click += (_, _) => SaveAndClose();
        Controls.Add(save);

        var cancel = FocusTheme.SecondaryButton("Cancel");
        cancel.Location = new Point(ClientSize.Width - 112, ClientSize.Height - 58);
        cancel.Size = new Size(80, 32);
        cancel.Click += (_, _) => Close();
        Controls.Add(cancel);

        _dateEnabled.CheckedChanged += (_, _) =>
        {
            _datePicker.Enabled = _dateEnabled.Checked;
            _reminderEnabled.Enabled = _dateEnabled.Checked;
            if (!_dateEnabled.Checked) _reminderEnabled.Checked = false;
        };
        _durationEnabled.CheckedChanged += (_, _) => _durationInput.Enabled = _durationEnabled.Checked;
        _reminderEnabled.CheckedChanged += (_, _) =>
        {
            _reminderTime.Enabled = _reminderEnabled.Checked;
            _reminderOffset.Enabled = _reminderEnabled.Checked;
        };
        UpdateCustomVisibility();
    }

    private static Label SectionLabel(string text, int left, int y, int width) => new()
    {
        Text = text,
        Location = new Point(left, y),
        Size = new Size(width, 18),
        Font = FocusTheme.Ui(8.5f, FontStyle.Bold),
        ForeColor = FocusTheme.TextMuted,
        BackColor = Color.Transparent,
    };

    private static void AddCheck(CheckBox box, string text, int left, int y, int width)
    {
        box.Text = text;
        box.Location = new Point(left, y);
        box.Size = new Size(width, 24);
        box.ForeColor = FocusTheme.Text;
        box.BackColor = Color.Transparent;
    }

    private void LoadTask()
    {
        bool hasDate = TryParseDate(_task.ScheduledDate, out var date);
        _dateEnabled.Checked = hasDate;
        _datePicker.Value = hasDate ? date : DateTime.Today;
        _datePicker.Enabled = hasDate;

        int timeMin = _task.ScheduledTimeMin ?? 9 * 60;
        bool hasTime = _task.ScheduledTimeMin is >= 0 and <= 1439;
        _timeEnabled.Checked = hasTime;
        _timePicker.Value = DateTime.Today.AddMinutes(hasTime ? timeMin : 9 * 60);
        _timePicker.Enabled = hasTime;

        int duration = _task.DurationMin ?? 25;
        bool hasDuration = _task.DurationMin is > 0;
        _durationEnabled.Checked = hasDuration;
        _durationInput.Value = hasDuration ? Math.Clamp(duration, 1, 1440) : 25;
        _durationInput.Enabled = hasDuration;

        int reminderMin = _task.ReminderTimeMin ?? 9 * 60;
        bool hasReminder = _task.ReminderEnabled && _task.ReminderTimeMin is not null;
        _reminderEnabled.Checked = hasReminder && hasDate;
        _reminderEnabled.Enabled = hasDate;
        _reminderTime.Value = DateTime.Today.AddMinutes(hasReminder ? reminderMin : 9 * 60);
        _reminderTime.Enabled = hasReminder && hasDate;
        _reminderOffset.SelectedIndex = Math.Clamp(
            Array.IndexOf(OffsetMinutes, _task.ReminderOffsetMin), 0, OffsetItems.Length - 1);
        _reminderOffset.Enabled = hasReminder && hasDate;

        _repeat.SelectedIndex = _task.RepeatRule switch
        {
            "daily" => 1,
            "weekly" => 2,
            "monthly" => 3,
            "yearly" => 4,
            "weekdays" => 5,
            "custom" => 6,
            _ => 0,
        };
        _repeatInterval.Value = Math.Clamp(_task.RepeatInterval, 1, 99);
        _repeatUnit.SelectedIndex = _task.RepeatUnit switch
        {
            "week" => 1,
            "month" => 2,
            "year" => 3,
            _ => 0,
        };
        var selected = _task.RepeatWeekdays
            .Split(',', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries)
            .Select(s => int.TryParse(s, out var iso) ? iso : -1)
            .ToHashSet();
        for (int i = 0; i < _weekdays.Length; i++)
        {
            _weekdays[i].Checked = selected.Contains(WeekdayIso[i]);
        }

        if (_task.SnoozedUntilMs is long snoozeMs &&
            snoozeMs > DateTimeOffset.UtcNow.ToUnixTimeMilliseconds())
        {
            var local = DateTimeOffset.FromUnixTimeMilliseconds(snoozeMs).LocalDateTime;
            _snoozeLabel.Text = $"Snoozed until {local:ddd, MMM d HH:mm}";
            _snoozeClear.Visible = true;
        }

        UpdateCustomVisibility();
    }

    private void UpdateCustomVisibility()
    {
        _customPanel.Visible = _repeat.SelectedIndex == 6;
        if (_repeat.SelectedIndex == 6) return;
        _repeatInterval.Value = 1;
        _repeatUnit.SelectedIndex = 0;
        foreach (var check in _weekdays) check.Checked = false;
    }

    private void SaveAndClose()
    {
        string? date = _dateEnabled.Checked
            ? _datePicker.Value.ToString("yyyy-MM-dd", CultureInfo.InvariantCulture)
            : null;
        int? time = _timeEnabled.Checked
            ? _timePicker.Value.Hour * 60 + _timePicker.Value.Minute
            : null;
        int? duration = _durationEnabled.Checked ? (int)_durationInput.Value : null;
        bool reminder = _reminderEnabled.Checked && date != null;
        int? reminderTime = reminder
            ? _reminderTime.Value.Hour * 60 + _reminderTime.Value.Minute
            : null;
        int offset = OffsetMinutes[Math.Clamp(_reminderOffset.SelectedIndex, 0, OffsetMinutes.Length - 1)];

        int repeatIndex = Math.Clamp(_repeat.SelectedIndex, 0, RepeatItems.Length - 1);
        string rule = repeatIndex switch
        {
            1 => "daily",
            2 => "weekly",
            3 => "monthly",
            4 => "yearly",
            5 => "weekdays",
            6 => "custom",
            _ => "none",
        };
        int interval = repeatIndex == 6 ? (int)_repeatInterval.Value : 1;
        string unit = repeatIndex == 6
            ? (_repeatUnit.SelectedIndex switch { 1 => "week", 2 => "month", 3 => "year", _ => "day" })
            : "day";
        string weekdays = repeatIndex == 6
            ? string.Join(",", Enumerable.Range(0, 7).Where(i => _weekdays[i].Checked).Select(i => WeekdayIso[i]))
            : string.Empty;

        bool ok = _core.SetTaskSchedule(_task.Id, date, time, duration)
                  && _core.SetTaskReminder(_task.Id, reminder, reminderTime, offset)
                  && _core.SetTaskRepeat(_task.Id, rule, interval, unit, weekdays);
        if (!ok)
        {
            MessageBox.Show(this, "Could not save the task schedule.", "FocusCore",
                MessageBoxButtons.OK, MessageBoxIcon.Error);
            return;
        }

        DialogResult = DialogResult.OK;
        Close();
    }

    private static bool TryParseDate(string? value, out DateTime date)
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

    protected override void Dispose(bool disposing)
    {
        if (disposing)
        {
            _snoozeClear.Dispose();
            Font.Dispose();
        }
        base.Dispose(disposing);
    }
}
