using System;
using System.Drawing;
using System.Linq;
using System.Runtime.InteropServices;
using System.Threading.Tasks;
using System.Windows.Forms;

namespace FocusCore.WinForms;

public sealed class MainForm : Form
{
    private readonly CoreService _core = CoreService.Instance;
    private readonly System.Windows.Forms.Timer _tick = new() { Interval = 1000 };
    private readonly NotifyIcon _tray;
    private readonly ListView _tasks = new();
    private readonly Label _clock = new();
    private readonly Label _status = new();
    private readonly Label _active = new();
    private readonly Label _message = new();
    private readonly TextBox _quickAdd = new();
    private readonly ComboBox _repeat = new();
    private readonly ComboBox _breakLength = new();
    private readonly TextBox _server = new();
    private readonly TextBox _token = new();
    private readonly ProgressBar _progress = new();
    private string? _selectedTaskId;
    private string _selectedTaskTitle = "";
    private bool _refreshing;
    private int _syncTicks;
    private TimerState _last;
    private string _lastPhase = "work";
    private PopupForm? _startingPopup;

    private const int HOTKEY_ID = 1;
    private const int WM_HOTKEY = 0x0312;
    private const uint MOD_CONTROL = 0x0002;
    private const uint MOD_SHIFT = 0x0001;
    private const uint VK_SPACE = 0x20;

    [DllImport("user32.dll")] private static extern bool RegisterHotKey(IntPtr hWnd, int id, uint mods, uint vk);
    [DllImport("user32.dll")] private static extern bool UnregisterHotKey(IntPtr hWnd, int id);

    public MainForm()
    {
        Text = "FocusCore";
        ClientSize = new Size(760, 820);
        MinimumSize = new Size(720, 680);
        StartPosition = FormStartPosition.CenterScreen;
        BackColor = Color.FromArgb(24, 24, 28);
        ForeColor = Color.Gainsboro;
        Font = new Font("Segoe UI", 10f);

        BuildUi();
        LoadSyncBoxes();
        _tray = new NotifyIcon
        {
            Icon = SystemIcons.Application,
            Text = "FocusCore — Idle",
            Visible = true,
            ContextMenuStrip = BuildTrayMenu(),
        };
        _tray.DoubleClick += (_, _) => ShowMain();
        _tick.Tick += (_, _) => OnTick();
        _tick.Start();
        RefreshTasks();
        UpdateTimerUi();
    }

    private void BuildUi()
    {
        var timerCard = new Panel
        {
            Location = new Point(20, 18),
            Size = new Size(720, 245),
            Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right,
            BackColor = Color.FromArgb(33, 33, 39),
        };

        _status.SetBounds(20, 14, 300, 20);
        _status.Text = "READY";
        _status.ForeColor = Color.MediumPurple;
        _status.Font = new Font("Segoe UI", 9f, FontStyle.Bold);
        _active.SetBounds(20, 36, 420, 28);
        _active.Text = "No active task";
        _active.Font = new Font("Segoe UI", 12f, FontStyle.Bold);
        _clock.SetBounds(20, 70, 260, 78);
        _clock.Text = "25:00";
        _clock.Font = new Font("Consolas", 40f, FontStyle.Bold);
        _progress.SetBounds(20, 154, 680, 8);
        _progress.Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right;
        _progress.Maximum = 1000;

        var start = MakeButton("Start", 20, 178, (_, _) => StartOrResume());
        var pause = MakeButton("Pause", 118, 178, (_, _) => { _core.TimerPause(); UpdateTimerUi(); });
        var stop = MakeButton("Stop", 216, 178, (_, _) => { _core.TimerStop(); UpdateTimerUi(); });
        var done = MakeButton("Complete", 314, 178, (_, _) => CompleteSelected());
        var delete = MakeButton("Delete", 412, 178, (_, _) => DeleteSelected());
        foreach (var b in new[] { start, pause, stop, done, delete }) timerCard.Controls.Add(b);

        var breakLabel = new Label { Text = "Break", ForeColor = Color.Silver, AutoSize = true, Location = new Point(520, 184) };
        _breakLength.SetBounds(566, 178, 130, 30);
        _breakLength.DropDownStyle = ComboBoxStyle.DropDownList;
        _breakLength.Items.AddRange(new object[] { "No breaks", "5 minutes", "10 minutes" });
        _breakLength.SelectedIndex = 1;
        _breakLength.SelectedIndexChanged += (_, _) =>
        {
            int sec = _breakLength.SelectedIndex switch { 0 => 0, 2 => 10 * 60, _ => 5 * 60 };
            _core.SetBreakLength(sec);
            _message.Text = sec == 0 ? "Breaks disabled." : $"Break set to {sec / 60} minutes.";
        };
        timerCard.Controls.Add(breakLabel);
        timerCard.Controls.Add(_breakLength);
        timerCard.Controls.Add(_status);
        timerCard.Controls.Add(_active);
        timerCard.Controls.Add(_clock);
        timerCard.Controls.Add(_progress);
        Controls.Add(timerCard);

        _tasks.SetBounds(20, 280, 720, 250);
        _tasks.Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right;
        _tasks.View = View.Details;
        _tasks.FullRowSelect = true;
        _tasks.CheckBoxes = true;
        _tasks.GridLines = false;
        _tasks.Columns.Add("Task", 400);
        _tasks.Columns.Add("Status", 90);
        _tasks.Columns.Add("Repeat", 110);
        _tasks.Columns.Add("Timebox", 100);
        _tasks.ItemCheck += TaskItemCheck;
        _tasks.SelectedIndexChanged += (_, _) =>
        {
            if (_refreshing || _tasks.SelectedItems.Count == 0) return;
            if (_tasks.SelectedItems[0].Tag is TaskItem task)
            {
                _selectedTaskId = task.Id;
                _selectedTaskTitle = task.Title;
                UpdateTimerUi();
            }
        };
        Controls.Add(_tasks);

        var quickCard = new Panel
        {
            Location = new Point(20, 545),
            Size = new Size(720, 120),
            Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right,
            BackColor = Color.FromArgb(33, 33, 39),
        };
        var quickLabel = new Label { Text = "Quick add", ForeColor = Color.Gainsboro, Font = new Font("Segoe UI", 10f, FontStyle.Bold), AutoSize = true, Location = new Point(16, 10) };
        _quickAdd.SetBounds(16, 36, 430, 30);
        _quickAdd.PlaceholderText = "What do you want to focus on?";
        _quickAdd.KeyDown += (_, e) => { if (e.KeyCode == Keys.Enter) { AddTask(); e.SuppressKeyPress = true; } };
        _repeat.SetBounds(456, 36, 130, 30);
        _repeat.DropDownStyle = ComboBoxStyle.DropDownList;
        _repeat.Items.AddRange(new object[] { "No repeat", "Daily", "Weekdays", "Weekly", "Monthly" });
        _repeat.SelectedIndex = 0;
        var add = MakeButton("Add", 596, 34, (_, _) => AddTask());
        add.Size = new Size(104, 32);
        quickCard.Controls.AddRange(new Control[] { quickLabel, _quickAdd, _repeat, add });
        Controls.Add(quickCard);

        var syncCard = new Panel
        {
            Location = new Point(20, 680),
            Size = new Size(720, 110),
            Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right,
            BackColor = Color.FromArgb(33, 33, 39),
        };
        var syncLabel = new Label { Text = "Cross-device sync (optional)", ForeColor = Color.Gainsboro, Font = new Font("Segoe UI", 10f, FontStyle.Bold), AutoSize = true, Location = new Point(16, 8) };
        _server.SetBounds(16, 34, 330, 30);
        _server.PlaceholderText = "Server URL (https://…)";
        _token.SetBounds(356, 34, 210, 30);
        _token.PlaceholderText = "Bearer token";
        var save = MakeButton("Save", 576, 32, (_, _) => SaveSync());
        save.Size = new Size(70, 32);
        var sync = MakeButton("Sync now", 650, 32, (_, _) => { SaveSync(); _ = SyncNow(); });
        sync.Size = new Size(60, 32);
        var startMenu = MakeButton("Start menu shortcut", 16, 70, (_, _) => { SystemIntegration.AddStartMenuShortcut(); _message.Text = "Start menu shortcut added."; });
        startMenu.Size = new Size(150, 28);
        var auto = new CheckBox { Text = "Start with Windows", ForeColor = Color.Silver, Location = new Point(180, 72), AutoSize = true };
        auto.Checked = SystemIntegration.IsAutostartEnabled();
        auto.CheckedChanged += (_, _) => SystemIntegration.SetAutostart(auto.Checked);
        syncCard.Controls.AddRange(new Control[] { syncLabel, _server, _token, save, sync, startMenu, auto });
        Controls.Add(syncCard);

        _message.SetBounds(20, 795, 720, 20);
        _message.Anchor = AnchorStyles.Bottom | AnchorStyles.Left | AnchorStyles.Right;
        _message.ForeColor = Color.Silver;
        Controls.Add(_message);
    }

    private static Button MakeButton(string text, int x, int y, EventHandler onClick)
    {
        var b = new Button
        {
            Text = text,
            Location = new Point(x, y),
            Size = new Size(90, 32),
            FlatStyle = FlatStyle.Flat,
            BackColor = Color.FromArgb(48, 48, 58),
            ForeColor = Color.Gainsboro,
        };
        b.FlatAppearance.BorderColor = Color.FromArgb(80, 80, 100);
        b.Click += onClick;
        return b;
    }

    private ContextMenuStrip BuildTrayMenu()
    {
        var menu = new ContextMenuStrip();
        menu.Items.Add("Show FocusCore", null, (_, _) => ShowMain());
        menu.Items.Add("Pause / Resume", null, (_, _) =>
        {
            var st = _core.State();
            if (st.IsRunning) _core.TimerPause(); else _core.TimerResume();
            UpdateTimerUi();
        });
        menu.Items.Add("Quick add", null, (_, _) => { ShowMain(); _quickAdd.Focus(); });
        menu.Items.Add(new ToolStripSeparator());
        menu.Items.Add("Quit", null, (_, _) => { _tray.Visible = false; Application.Exit(); });
        return menu;
    }

    private void ShowMain()
    {
        Show();
        WindowState = FormWindowState.Normal;
        Activate();
    }

    private void StartOrResume()
    {
        var st = _core.State();
        if (st.IsPaused)
        {
            _core.TimerResume();
            _message.Text = "Resumed.";
            UpdateTimerUi();
            return;
        }
        if (string.IsNullOrEmpty(_selectedTaskId))
        {
            var first = _tasks.Items.Cast<ListViewItem>().FirstOrDefault(i => i.Tag is TaskItem t && !t.Done);
            if (first?.Tag is TaskItem task)
            {
                _selectedTaskId = task.Id;
                _selectedTaskTitle = task.Title;
            }
        }
        if (string.IsNullOrEmpty(_selectedTaskId))
        {
            var title = _quickAdd.Text.Trim();
            if (title.Length == 0) { _message.Text = "Add a task first, then start the timer."; return; }
            _selectedTaskId = _core.QuickAdd(title, CoreService.Today(), "none");
            _selectedTaskTitle = title;
            _quickAdd.Text = "";
            RefreshTasks();
        }
        _core.TimerStart(_selectedTaskId!, TimerMode.Pomodoro, 25 * 60);
        _message.Text = $"Focusing on \"{_selectedTaskTitle}\".";
        UpdateTimerUi();
    }

    private void AddTask()
    {
        var title = _quickAdd.Text.Trim();
        if (title.Length == 0) return;
        string[] rules = { "none", "daily", "weekdays", "weekly", "monthly" };
        var rule = rules[Math.Clamp(_repeat.SelectedIndex, 0, rules.Length - 1)];
        if (_core.QuickAdd(title, CoreService.Today(), rule) == null)
        {
            _message.Text = "Failed to add task.";
            return;
        }
        _quickAdd.Text = "";
        _repeat.SelectedIndex = 0;
        _message.Text = $"Added \"{title}\".";
        RefreshTasks();
    }

    private void CompleteSelected()
    {
        if (SelectedTask() is not TaskItem task) { _message.Text = "Select a task first."; return; }
        _core.CompleteTask(task.Id, CoreService.Today());
        RefreshTasks();
    }

    private void DeleteSelected()
    {
        if (SelectedTask() is not TaskItem task) { _message.Text = "Select a task first."; return; }
        if (MessageBox.Show(this, $"Delete “{task.Title}”?", "Delete task", MessageBoxButtons.YesNo, MessageBoxIcon.Warning) != DialogResult.Yes) return;
        _core.DeleteTask(task.Id);
        RefreshTasks();
    }

    private TaskItem? SelectedTask() =>
        _tasks.SelectedItems.Count > 0 && _tasks.SelectedItems[0].Tag is TaskItem t ? t : null;

    private void TaskItemCheck(object? sender, ItemCheckEventArgs e)
    {
        if (_refreshing) return;
        if (_tasks.Items[e.Index].Tag is not TaskItem task) return;
        bool done = e.NewValue == CheckState.Checked;
        BeginInvoke(new Action(() =>
        {
            if (done) _core.CompleteTask(task.Id, CoreService.Today());
            else _core.SetTaskStatus(task.Id, "todo");
            RefreshTasks();
        }));
    }

    private void RefreshTasks()
    {
        _refreshing = true;
        _tasks.BeginUpdate();
        _tasks.Items.Clear();
        foreach (var task in _core.ListTasks().OrderBy(t => t.Done).ThenBy(t => t.SortOrder).ThenBy(t => t.Title))
        {
            var item = new ListViewItem(task.Title) { Tag = task, Checked = task.Done };
            item.SubItems.Add(task.StatusText);
            item.SubItems.Add(task.RepeatText);
            item.SubItems.Add(task.TimeboxStartMin is int start
                ? $"{start / 60}:{start % 60:00}"
                : "");
            _tasks.Items.Add(item);
        }
        _tasks.EndUpdate();
        _refreshing = false;
        if (_selectedTaskId != null)
        {
            var match = _tasks.Items.Cast<ListViewItem>().FirstOrDefault(i => (i.Tag as TaskItem)?.Id == _selectedTaskId);
            if (match != null) match.Selected = true;
        }
    }

    private void OnTick()
    {
        var st = _core.State();
        string phase = _core.CurrentPhase;

        if (_last.IsRunning && !st.IsRunning)
        {
            ShowCelebration(_lastPhase == "break" ? "Break complete" : "Session complete", Quotes.EndQuote());
        }
        else if (_last.IsRunning && _lastPhase != "break" && st.IsRunning && phase == "break")
        {
            ShowCelebration("Break time", Quotes.BreakQuote());
        }
        _last = st;
        _lastPhase = phase;

        if (st.IsStarting)
        {
            ShowStarting(st.starting_sec);
        }
        else if (_startingPopup != null)
        {
            _startingPopup.Close();
            _startingPopup = null;
        }

        _syncTicks++;
        if (_syncTicks % 3 == 0) _ = SyncNow();

        UpdateTimerUi();
    }

    private void ShowStarting(int seconds)
    {
        if (_startingPopup == null || _startingPopup.IsDisposed)
        {
            _startingPopup = new PopupForm("GET READY", "Start working in a moment.", null);
            _startingPopup.Show();
        }
        _startingPopup!.SetContent("GET READY", $"Starting in {Math.Max(1, seconds)}…", null);
    }

    private void ShowCelebration(string title, string quote)
    {
        var popup = new PopupForm(title, quote, "Got it");
        popup.Show();
        _tray.BalloonTipTitle = title;
        _tray.BalloonTipText = quote;
        _tray.ShowBalloonTip(4000);
    }

    private void UpdateTimerUi()
    {
        var st = _core.State();
        bool isBreak = _core.CurrentPhase == "break" && !st.IsIdle;
        int safe = st.IsStarting ? st.starting_sec : st.remaining_sec;
        if (st.IsIdle && safe == 0) safe = 25 * 60;
        _clock.Text = st.IsStarting ? Math.Max(1, safe).ToString() : $"{safe / 60:00}:{safe % 60:00}";
        _status.Text = st.IsStarting ? "GET READY" : st.IsRunning && isBreak ? "BREAK" : st.IsRunning ? "FOCUSING" : st.IsPaused ? "PAUSED" : "READY";
        _status.ForeColor = st.IsRunning && isBreak ? Color.Teal : st.IsPaused ? Color.Orange : Color.MediumPurple;
        _active.Text = isBreak ? "Take a break" : string.IsNullOrEmpty(_selectedTaskTitle) ? "No active task" : _selectedTaskTitle;
        int total = Math.Max(1, st.remaining_sec + st.elapsed_sec);
        _progress.Value = st.IsIdle ? 0 : Math.Clamp((int)(1000.0 * st.elapsed_sec / total), 0, 1000);
        _tray.Text = st.IsRunning ? $"FocusCore — {_status.Text} {_clock.Text}" : "FocusCore — Idle";
    }

    private void LoadSyncBoxes()
    {
        _server.Text = SystemIntegration.GetSyncServerURL();
        _token.Text = SystemIntegration.GetSyncToken();
    }

    private void SaveSync()
    {
        SystemIntegration.SaveSyncSettings(_server.Text, _token.Text);
        _message.Text = "Sync settings saved.";
        _ = SyncNow();
    }

    private async Task SyncNow()
    {
        var (server, token) = (_server.Text.Trim(), _token.Text.Trim());
        if (server.Length == 0 || token.Length == 0) return;
        await Task.Run(() =>
        {
            _core.Sync(server, token);
            _core.SyncTimer(server, token);
        });
    }

    protected override void OnHandleCreated(EventArgs e)
    {
        base.OnHandleCreated(e);
        RegisterHotKey(Handle, HOTKEY_ID, MOD_CONTROL | MOD_SHIFT, VK_SPACE);
    }

    protected override void OnFormClosed(FormClosedEventArgs e)
    {
        UnregisterHotKey(Handle, HOTKEY_ID);
        _tick.Stop();
        _tray.Visible = false;
        _tray.Dispose();
        _core.Close();
        base.OnFormClosed(e);
    }

    protected override void WndProc(ref Message m)
    {
        if (m.Msg == WM_HOTKEY && m.WParam.ToInt32() == HOTKEY_ID)
        {
            ShowMain();
            _quickAdd.Focus();
            return;
        }
        base.WndProc(ref m);
    }
}

internal sealed class PopupForm : Form
{
    private readonly Label _title = new();
    private readonly Label _quote = new();
    private readonly Button _close = new();

    public PopupForm(string title, string quote, string? buttonText)
    {
        Text = title;
        ClientSize = new Size(560, 320);
        StartPosition = FormStartPosition.CenterScreen;
        TopMost = true;
        BackColor = Color.FromArgb(28, 28, 34);
        ForeColor = Color.Gainsboro;
        FormBorderStyle = FormBorderStyle.FixedToolWindow;
        Font = new Font("Segoe UI", 11f);

        _title.SetBounds(28, 28, 504, 42);
        _title.Text = title;
        _title.Font = new Font("Segoe UI", 22f, FontStyle.Bold);
        _title.ForeColor = Color.MediumPurple;
        _quote.SetBounds(28, 84, 504, 140);
        _quote.Text = quote;
        _quote.Font = new Font("Segoe UI", 14f);
        _quote.TextAlign = ContentAlignment.MiddleCenter;
        _close.SetBounds(210, 244, 140, 36);
        _close.Text = buttonText ?? "Got it";
        _close.Visible = buttonText != null;
        _close.FlatStyle = FlatStyle.Flat;
        _close.BackColor = Color.FromArgb(48, 48, 58);
        _close.ForeColor = Color.Gainsboro;
        _close.Click += (_, _) => Close();
        Controls.AddRange(new Control[] { _title, _quote, _close });
    }

    public void SetContent(string title, string quote, string? buttonText)
    {
        _title.Text = title;
        _quote.Text = quote;
        _close.Visible = buttonText != null;
    }
}
