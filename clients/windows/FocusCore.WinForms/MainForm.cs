using System;
using System.Collections.Generic;
using System.Drawing;
using System.IO;
using System.Linq;
using System.Runtime.InteropServices;
using System.Threading.Tasks;
using System.Windows.Forms;

namespace FocusCore.WinForms;

public sealed class MainForm : Form
{
    private readonly CoreService _core = CoreService.Instance;
    private readonly System.Windows.Forms.Timer _tick = new() { Interval = 1000 };
    private readonly System.Windows.Forms.Timer _toastTimer = new() { Interval = 2600 };
    private readonly NotifyIcon _tray;
    private readonly ToolTip _toolTip = new();
    private readonly Icon _appIcon;
    private readonly bool _ownsIcon;

    private Panel _header = null!;
    private Label _date = null!;
    private SyncChip _syncChip = null!;
    private Chip _settingsChip = null!;

    private RoundedPanel _timerCard = null!;
    private StatusDot _dot = null!;
    private Label _status = null!;
    private Label _active = null!;
    private Label _clock = null!;
    private Label _startingHeadline = null!;
    private Label _startingDetail = null!;
    private RingControl _ring = null!;
    private RoundedPanel _breakTrack = null!;
    private Chip[] _breakChips = Array.Empty<Chip>();
    private FlowLayoutPanel _controlsHost = null!;
    private RoundedButton _startButton = null!;
    private RoundedButton _pauseButton = null!;
    private RoundedButton _stopButton = null!;
    private ProgressLine _progress = null!;

    private RoundedPanel _quickCard = null!;
    private TextBox _quickAdd = null!;
    private Chip _repeatChip = null!;
    private RoundedButton _addButton = null!;

    private Panel _filterBar = null!;
    private SegmentedControl _scopeControl = null!;
    private Label _openCount = null!;

    private RoundedPanel _listCard = null!;
    private Label _emptyLabel = null!;
    private readonly List<TaskRow> _rows = new();

    private Label _footer = null!;
    private Label _hint = null!;

    private string? _selectedTaskId;
    private string? _activeTaskId;
    private string _activeTaskTitle = "";
    private string _lastTimerTaskId = "";
    private string _taskSignature = "";
    private string _syncServer = "";
    private string _syncToken = "";
    private bool _syncing;
    private DateTime? _lastSyncAt;
    private SyncState _syncState = SyncState.LocalOnly;
    private TaskScope _scope = TaskScope.Today;
    private int _repeatIndex;
    private string _toast = "";
    private int _syncTicks;
    private TimerState _last;
    private string _lastPhase = "work";
    private GetReadyForm? _getReady;

    private readonly string[] _repeatRules = { "none", "daily", "weekdays", "weekly", "monthly" };
    private readonly int[] _breakSeconds = { 0, 5 * 60, 10 * 60 };

    private const int HOTKEY_ID = 1;
    private const int WM_HOTKEY = 0x0312;
    private const uint MOD_CONTROL = 0x0002;
    private const uint MOD_SHIFT = 0x0001;
    private const uint VK_SPACE = 0x20;

    private enum SyncState { LocalOnly, NotSynced, Syncing, Synced, Error }
    private enum TaskScope { Today = 0, All = 1 }

    [DllImport("user32.dll")] private static extern bool RegisterHotKey(IntPtr hWnd, int id, uint mods, uint vk);
    [DllImport("user32.dll")] private static extern bool UnregisterHotKey(IntPtr hWnd, int id);

    public MainForm()
    {
        Text = "FocusCore";
        ClientSize = new Size(760, 820);
        MinimumSize = new Size(720, 680);
        StartPosition = FormStartPosition.CenterScreen;
        BackColor = FocusTheme.Bg;
        ForeColor = FocusTheme.Text;
        Font = FocusTheme.Ui(9.5f);
        DoubleBuffered = true;
        KeyPreview = true;

        (_appIcon, _ownsIcon) = LoadAppIcon();
        Icon = _appIcon;

        BuildUi();
        LoadSyncSettings();

        _tray = new NotifyIcon
        {
            Icon = _appIcon,
            Text = "FocusCore — Idle",
            Visible = true,
            ContextMenuStrip = BuildTrayMenu(),
        };
        _tray.DoubleClick += (_, _) => ShowMain();

        _toastTimer.Tick += (_, _) =>
        {
            _toastTimer.Stop();
            _toast = "";
            UpdateFooter();
        };
        _tick.Tick += (_, _) => OnTick();
        _tick.Start();

        RefreshTasks();
        UpdateTimerUi();
        UpdateSyncUi();
    }

    // MARK: - Layout

    private void BuildUi()
    {
        int width = ClientSize.Width;

        _header = new Panel
        {
            Location = new Point(16, 10),
            Size = new Size(width - 32, 42),
            Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right,
            BackColor = FocusTheme.Bg,
        };
        Controls.Add(_header);

        var mark = new FocusMarkControl { Location = new Point(0, 9), Size = new Size(24, 24) };
        _header.Controls.Add(mark);

        _header.Controls.Add(new Label
        {
            Text = "FocusCore",
            Location = new Point(32, 1),
            Size = new Size(250, 23),
            Font = FocusTheme.Ui(14.25f, FontStyle.Bold),
            ForeColor = FocusTheme.Text,
            BackColor = Color.Transparent,
        });

        _date = new Label
        {
            Text = DateTime.Now.ToString("ddd, MMM d"),
            Location = new Point(32, 23),
            Size = new Size(250, 17),
            Font = FocusTheme.Ui(8.5f),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
        };
        _header.Controls.Add(_date);

        _syncChip = new SyncChip
        {
            Location = new Point(_header.Width - 92 - 6 - 74, 8),
            Size = new Size(92, 26),
            Anchor = AnchorStyles.Top | AnchorStyles.Right,
        };
        _syncChip.Click += (_, _) => OpenSettings();
        _header.Controls.Add(_syncChip);

        _settingsChip = new Chip
        {
            Text = "Settings",
            Location = new Point(_header.Width - 74, 8),
            Size = new Size(74, 26),
            Anchor = AnchorStyles.Top | AnchorStyles.Right,
            Font = FocusTheme.Ui(8.75f),
        };
        _settingsChip.Click += (_, _) => OpenSettings();
        _header.Controls.Add(_settingsChip);
        _toolTip.SetToolTip(_syncChip, "Cross-device sync. Click to configure.");
        _toolTip.SetToolTip(_settingsChip, "Sync, startup and shortcuts.");

        // Hero timer card -----------------------------------------------------
        _timerCard = new RoundedPanel
        {
            Location = new Point(16, 60),
            Size = new Size(width - 32, 180),
            Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right,
            CornerRadius = 10,
        };
        Controls.Add(_timerCard);

        _dot = new StatusDot { Location = new Point(16, 17) };
        _timerCard.Controls.Add(_dot);

        _status = new Label
        {
            Text = "READY",
            Location = new Point(28, 11),
            Size = new Size(220, 20),
            Font = FocusTheme.Ui(8.5f, FontStyle.Bold),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
        };
        _timerCard.Controls.Add(_status);

        _breakTrack = new RoundedPanel
        {
            Location = new Point(_timerCard.Width - 16 - 112, 8),
            Size = new Size(112, 26),
            Anchor = AnchorStyles.Top | AnchorStyles.Right,
            CornerRadius = 6,
            BackColor = FocusTheme.SurfaceSubtle,
            DrawBorder = false,
        };
        _timerCard.Controls.Add(_breakTrack);

        _breakChips = new Chip[3];
        for (int i = 0; i < 3; i++)
        {
            int seconds = _breakSeconds[i];
            var chip = new Chip
            {
                Text = seconds == 0 ? "Off" : $"{seconds / 60}m",
                Location = new Point(2 + i * 36, 2),
                Size = new Size(34, 22),
                FillWhenUnselected = false,
                SelectedBack = FocusTheme.PrimaryContainer,
                SelectedFore = FocusTheme.OnPrimaryContainer,
                CornerRadius = 5,
            };
            chip.Click += (_, _) => SetBreakLength(seconds);
            _breakTrack.Controls.Add(chip);
            _breakChips[i] = chip;
            _toolTip.SetToolTip(chip, seconds == 0 ? "No breaks" : $"{seconds / 60}-minute break");
        }

        _active = new Label
        {
            Text = "No active task",
            Location = new Point(16, 35),
            Size = new Size(_timerCard.Width - 32, 20),
            Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right,
            Font = FocusTheme.Ui(10f),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
            AutoEllipsis = true,
        };
        _timerCard.Controls.Add(_active);

        _clock = new Label
        {
            Text = "25:00",
            Location = new Point(16, 55),
            Size = new Size(240, 58),
            Font = FocusTheme.Mono(38f, FontStyle.Bold),
            ForeColor = FocusTheme.Text,
            BackColor = Color.Transparent,
            TextAlign = ContentAlignment.MiddleLeft,
        };
        _timerCard.Controls.Add(_clock);

        _ring = new RingControl
        {
            Location = new Point(16, 57),
            Size = new Size(52, 52),
            Visible = false,
            Accent = FocusTheme.PauseAccent,
        };
        _timerCard.Controls.Add(_ring);

        _startingHeadline = new Label
        {
            Text = "Start working in a moment.",
            Location = new Point(80, 57),
            Size = new Size(280, 22),
            Font = FocusTheme.Ui(9.75f, FontStyle.Bold),
            ForeColor = FocusTheme.Text,
            BackColor = Color.Transparent,
            Visible = false,
        };
        _timerCard.Controls.Add(_startingHeadline);

        _startingDetail = new Label
        {
            Text = "The timer begins when the ring reaches zero.",
            Location = new Point(80, 78),
            Size = new Size(280, 34),
            Font = FocusTheme.Ui(8.5f),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
            Visible = false,
        };
        _timerCard.Controls.Add(_startingDetail);

        _controlsHost = new FlowLayoutPanel
        {
            Location = new Point(_timerCard.Width, 82),
            Size = new Size(10, 32),
            AutoSize = true,
            AutoSizeMode = AutoSizeMode.GrowAndShrink,
            WrapContents = false,
            FlowDirection = FlowDirection.LeftToRight,
            BackColor = FocusTheme.Surface,
            Anchor = AnchorStyles.Top | AnchorStyles.Right,
        };
        _timerCard.Controls.Add(_controlsHost);

        _startButton = FocusTheme.PrimaryButton("Start");
        _startButton.Size = new Size(80, 30);
        _startButton.Margin = new Padding(0, 0, 6, 0);
        _startButton.Click += (_, _) => StartOrResume();
        _controlsHost.Controls.Add(_startButton);

        _pauseButton = FocusTheme.SecondaryButton("Pause");
        _pauseButton.Size = new Size(74, 30);
        _pauseButton.Margin = new Padding(0, 0, 6, 0);
        _pauseButton.Click += (_, _) => PauseTimer();
        _controlsHost.Controls.Add(_pauseButton);

        _stopButton = FocusTheme.SecondaryButton("Stop");
        _stopButton.Size = new Size(62, 30);
        _stopButton.Margin = new Padding(0);
        _stopButton.Click += (_, _) => StopTimer();
        _controlsHost.Controls.Add(_stopButton);
        _controlsHost.PerformLayout();

        _progress = new ProgressLine
        {
            Location = new Point(16, 152),
            Size = new Size(_timerCard.Width - 32, 3),
            Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right,
            FillColor = FocusTheme.Primary,
        };
        _timerCard.Controls.Add(_progress);

        _timerCard.Resize += (_, _) =>
        {
            _breakTrack.Left = _timerCard.ClientSize.Width - _breakTrack.Width - 16;
            _controlsHost.Left = _timerCard.ClientSize.Width - _controlsHost.Width - 16;
            _controlsHost.Top = 82;
        };

        // Inline quick add ----------------------------------------------------
        _quickCard = new RoundedPanel
        {
            Location = new Point(16, 252),
            Size = new Size(width - 32, 40),
            Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right,
            CornerRadius = 8,
        };
        Controls.Add(_quickCard);

        _quickCard.Controls.Add(new Label
        {
            Text = "+",
            Location = new Point(12, 9),
            Size = new Size(14, 20),
            Font = FocusTheme.Ui(12f, FontStyle.Bold),
            ForeColor = FocusTheme.Primary,
            BackColor = Color.Transparent,
        });

        _quickAdd = new TextBox
        {
            BorderStyle = BorderStyle.None,
            Location = new Point(30, 10),
            Size = new Size(300, 22),
            Font = FocusTheme.Ui(9.75f),
            BackColor = FocusTheme.Surface,
            ForeColor = FocusTheme.Text,
            PlaceholderText = "What do you want to focus on?",
        };
        _quickAdd.KeyDown += (_, e) =>
        {
            if (e.KeyCode == Keys.Enter)
            {
                e.SuppressKeyPress = true;
                AddTask();
            }
        };
        _quickCard.Controls.Add(_quickAdd);

        _repeatChip = new Chip
        {
            Text = "Once",
            Location = new Point(400, 8),
            Size = new Size(84, 24),
            FillWhenUnselected = true,
            Font = FocusTheme.Ui(8.75f),
        };
        _repeatChip.Click += (_, _) => CycleRepeat();
        _quickCard.Controls.Add(_repeatChip);
        _toolTip.SetToolTip(_repeatChip, "Repeat: Once. Click to cycle.");

        _addButton = FocusTheme.PrimaryButton("Add");
        _addButton.Size = new Size(48, 26);
        _addButton.Location = new Point(490, 7);
        _addButton.Font = FocusTheme.Ui(9f, FontStyle.Bold);
        _addButton.Click += (_, _) => AddTask();
        _quickCard.Controls.Add(_addButton);

        _quickCard.Resize += (_, _) => PositionQuickChildren();
        PositionQuickChildren();
        _controlsHost.Left = _timerCard.ClientSize.Width - _controlsHost.Width - 16;
        _controlsHost.Top = 82;

        // Today | All ---------------------------------------------------------
        _filterBar = new Panel
        {
            Location = new Point(16, 304),
            Size = new Size(width - 32, 26),
            Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right,
            BackColor = FocusTheme.Bg,
        };
        Controls.Add(_filterBar);

        _scopeControl = new SegmentedControl
        {
            Location = new Point(0, 0),
            Size = new Size(120, 26),
            Items = new[] { "Today", "All" },
            SelectedIndex = 0,
        };
        _scopeControl.SelectedIndexChanged += (_, _) =>
        {
            _scope = (TaskScope)_scopeControl.SelectedIndex;
            RefreshTasks();
        };
        _filterBar.Controls.Add(_scopeControl);

        _openCount = new Label
        {
            Text = "0 open",
            Location = new Point(_filterBar.Width - 140, 3),
            Size = new Size(140, 20),
            Anchor = AnchorStyles.Top | AnchorStyles.Right,
            Font = FocusTheme.Ui(8.5f),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
            TextAlign = ContentAlignment.MiddleRight,
        };
        _filterBar.Controls.Add(_openCount);

        // Hairline task list --------------------------------------------------
        _listCard = new RoundedPanel
        {
            Location = new Point(16, 342),
            Size = new Size(width - 32, ClientSize.Height - 342 - 52),
            Anchor = AnchorStyles.Top | AnchorStyles.Bottom | AnchorStyles.Left | AnchorStyles.Right,
            CornerRadius = 8,
            BackColor = FocusTheme.Surface,
            AutoScroll = true,
        };
        Controls.Add(_listCard);

        _emptyLabel = new Label
        {
            Text = "Nothing scheduled today.\r\nType above to add a task.",
            Location = new Point(0, 40),
            Size = new Size(_listCard.Width, 100),
            Font = FocusTheme.Ui(9.5f),
            ForeColor = FocusTheme.TextMuted,
            BackColor = FocusTheme.Surface,
            TextAlign = ContentAlignment.MiddleCenter,
        };
        _listCard.Controls.Add(_emptyLabel);
        _listCard.Resize += (_, _) =>
        {
            LayoutRows();
            PositionEmptyLabel();
        };

        // Footer --------------------------------------------------------------
        _footer = new Label
        {
            Text = "Stored locally on this PC.",
            Location = new Point(16, ClientSize.Height - 30),
            Size = new Size(430, 18),
            Anchor = AnchorStyles.Bottom | AnchorStyles.Left,
            Font = FocusTheme.Ui(8.5f),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
            AutoEllipsis = true,
        };
        Controls.Add(_footer);

        _hint = new Label
        {
            Text = "Ctrl+Shift+Space opens quick add",
            Location = new Point(ClientSize.Width - 276, ClientSize.Height - 30),
            Size = new Size(260, 18),
            Anchor = AnchorStyles.Bottom | AnchorStyles.Right,
            Font = FocusTheme.Ui(8.5f),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
            TextAlign = ContentAlignment.MiddleRight,
        };
        Controls.Add(_hint);
    }

    // MARK: - Tasks

    private void PositionQuickChildren()
    {
        _addButton.Left = _quickCard.ClientSize.Width - _addButton.Width - 12;
        _repeatChip.Left = _addButton.Left - _repeatChip.Width - 6;
        _quickAdd.Width = Math.Max(80, _repeatChip.Left - 38);
    }

    private void RefreshTasks()
    {
        var all = _core.ListTasks();
        var today = DateTime.Today;
        IEnumerable<TaskItem> filtered = _scope == TaskScope.Today
            ? all.Where(t => string.IsNullOrWhiteSpace(t.ScheduledDate) ||
                             (DateTime.TryParse(t.ScheduledDate, out var day) && day.Date == today))
            : all;

        var ordered = filtered
            .OrderBy(t => t.Done)
            .ThenBy(t => t.SortOrder)
            .ThenBy(t => t.Title)
            .ToList();

        _openCount.Text = $"{filtered.Count(t => !t.Done)} open";

        string signature = _scope + "|" + string.Join("|", ordered.Select(t =>
            $"{t.Id}:{t.Title}:{t.Status}:{t.ScheduledDate}:{t.SortOrder}:{t.RepeatRule}:{t.UpdatedAt}"));
        if (signature == _taskSignature)
        {
            _emptyLabel.Visible = _rows.Count == 0;
            return;
        }
        _taskSignature = signature;

        foreach (var row in _rows)
        {
            _listCard.Controls.Remove(row);
            row.Dispose();
        }
        _rows.Clear();

        foreach (var task in ordered)
        {
            var row = new TaskRow(task)
            {
                ShowDate = _scope == TaskScope.All,
                IsActive = !string.IsNullOrEmpty(_activeTaskId) && task.Id == _activeTaskId,
                IsSelected = task.Id == _selectedTaskId,
            };
            row.ToggleRequested += ToggleTask;
            row.PlayRequested += StartTask;
            row.DeleteRequested += DeleteTask;
            row.Selected += SelectTask;
            _listCard.Controls.Add(row);
            _rows.Add(row);
        }

        _emptyLabel.Visible = _rows.Count == 0;
        _emptyLabel.Text = _scope == TaskScope.Today
            ? "Nothing scheduled today.\r\nType above to add a task."
            : "No tasks yet.\r\nType above to add one.";
        LayoutRows();
        PositionEmptyLabel();
    }

    private void LayoutRows()
    {
        int width = Math.Max(120, _listCard.ClientSize.Width - SystemInformation.VerticalScrollBarWidth - 2);
        int y = 0;
        foreach (var row in _rows)
        {
            row.SetBounds(0, y, width, 52);
            y += 52;
        }
        _listCard.AutoScrollMinSize = _rows.Count == 0 ? new Size(0, 0) : new Size(0, y);
    }

    private void PositionEmptyLabel()
    {
        if (_emptyLabel == null) return;
        _emptyLabel.SetBounds(
            0,
            Math.Max(0, (_listCard.ClientSize.Height - _emptyLabel.Height) / 2),
            _listCard.ClientSize.Width,
            _emptyLabel.Height);
    }

    private void SelectTask(TaskItem task)
    {
        if (task.Done) return;
        _selectedTaskId = task.Id;
        foreach (var row in _rows)
        {
            row.IsSelected = row.Task.Id == task.Id;
            row.Invalidate();
        }
        UpdateTimerUi();
    }

    private void ToggleTask(TaskItem task)
    {
        if (task.Done)
        {
            _core.SetTaskStatus(task.Id, "todo");
        }
        else
        {
            _core.CompleteTask(task.Id, CoreService.Today());
            if (task.RepeatRule != "none")
            {
                string? next = _core.ListTasks()
                    .FirstOrDefault(t => t.Id == task.Id)?.ScheduledDate;
                ShowToast(AdvanceLabel(next));
            }
        }
        RefreshTasks();
        UpdateTimerUi();
    }

    private void StartTask(TaskItem task)
    {
        if (task.Done) return;
        _selectedTaskId = task.Id;
        _activeTaskId = task.Id;
        _activeTaskTitle = task.Title;
        _lastTimerTaskId = task.Id;
        _core.TimerStart(task.Id, TimerMode.Pomodoro, 25 * 60);
        ShowToast($"Focusing on \"{task.Title}\".");
        var st = _core.State();
        if (st.IsStarting) ShowGetReady(st.starting_sec);
        RefreshTasks();
        UpdateTimerUi();
    }

    private void StartOrResume()
    {
        var st = _core.State();
        if (st.IsPaused)
        {
            _core.TimerResume();
            ShowToast("Resumed.");
            UpdateTimerUi();
            return;
        }
        if (st.IsRunning || st.IsStarting) return;

        var all = _core.ListTasks();
        TaskItem? target = null;
        if (!string.IsNullOrEmpty(_selectedTaskId))
        {
            target = all.FirstOrDefault(t => t.Id == _selectedTaskId && !t.Done);
        }
        target ??= _rows.Select(r => r.Task).FirstOrDefault(t => !t.Done);
        target ??= all.FirstOrDefault(t => !t.Done);

        if (target == null)
        {
            string title = _quickAdd.Text.Trim();
            if (title.Length == 0)
            {
                ShowToast("Add a task first, then start the timer.");
                return;
            }
            var id = _core.QuickAdd(title, CoreService.Today(), "none");
            if (id == null)
            {
                ShowToast("Failed to add task.");
                return;
            }
            _quickAdd.Text = "";
            _repeatIndex = 0;
            UpdateRepeatChip();
            all = _core.ListTasks();
            target = all.FirstOrDefault(t => t.Id == id);
            RefreshTasks();
        }
        if (target != null) StartTask(target);
    }

    private void PauseTimer()
    {
        _core.TimerPause();
        ShowToast("Paused.");
        UpdateTimerUi();
    }

    private void StopTimer()
    {
        CloseGetReady();
        _core.TimerStop();
        _activeTaskId = null;
        _activeTaskTitle = "";
        _lastTimerTaskId = "";
        _last = _core.State();
        _lastPhase = _core.CurrentPhase;
        ShowToast("Stopped.");
        RefreshTasks();
        UpdateTimerUi();
    }

    private void AddTask()
    {
        string title = _quickAdd.Text.Trim();
        if (title.Length == 0) return;
        string rule = _repeatRules[Math.Clamp(_repeatIndex, 0, _repeatRules.Length - 1)];
        if (_core.QuickAdd(title, CoreService.Today(), rule) == null)
        {
            ShowToast("Failed to add task.");
            return;
        }
        _quickAdd.Text = "";
        _repeatIndex = 0;
        UpdateRepeatChip();
        ShowToast($"Added \"{title}\".");
        RefreshTasks();
    }

    private void CycleRepeat()
    {
        _repeatIndex = (_repeatIndex + 1) % _repeatRules.Length;
        UpdateRepeatChip();
    }

    private void UpdateRepeatChip()
    {
        string rule = _repeatRules[_repeatIndex];
        _repeatChip.Text = rule == "none" ? "Once" : RepeatLabel(rule);
        _repeatChip.Selected = rule != "none";
        _repeatChip.Invalidate();
        _toolTip.SetToolTip(
            _repeatChip,
            rule == "none" ? "Repeat: Once. Click to cycle." : $"Repeat: {RepeatLabel(rule)}. Click to cycle.");
    }

    private static string RepeatLabel(string rule) => rule switch
    {
        "daily" => "Daily",
        "weekdays" => "Weekdays",
        "weekly" => "Weekly",
        "monthly" => "Monthly",
        _ => "Once",
    };

    private static string AdvanceLabel(string? scheduledDate)
    {
        if (DateTime.TryParse(scheduledDate, out var day))
        {
            int days = (day.Date - DateTime.Today).Days;
            if (days == 1) return "Advanced to Tomorrow";
            if (days > 1) return $"Advanced to {day:ddd, MMM d}";
        }
        return "Advanced to Tomorrow";
    }

    private void DeleteTask(TaskItem task)
    {
        if (MessageBox.Show(
                this,
                $"Delete \u201c{task.Title}\u201d?",
                "Delete task",
                MessageBoxButtons.YesNo,
                MessageBoxIcon.Warning) != DialogResult.Yes)
        {
            return;
        }
        _core.DeleteTask(task.Id);
        if (_activeTaskId == task.Id) StopTimer();
        if (_selectedTaskId == task.Id) _selectedTaskId = null;
        RefreshTasks();
        ShowToast("Task deleted.");
    }

    // MARK: - Timer

    private void SetBreakLength(int seconds)
    {
        var st = _core.State();
        if (st.IsRunning || st.IsStarting) return;
        _core.SetBreakLength(seconds);
        ShowToast(seconds == 0 ? "Breaks disabled." : $"Break set to {seconds / 60} minutes.");
        UpdateTimerUi();
    }

    private void OnTick()
    {
        var st = _core.State();
        string phase = _core.CurrentPhase;

        // Only a natural finish (idle) is a celebration. A pause is also
        // "not running" but must stay silent.
        if (_last.IsRunning && st.IsIdle)
        {
            ShowCelebration(
                _lastPhase == "break" ? CelebrationKind.BreakEnded : CelebrationKind.SessionEnded);
        }
        else if (_last.IsRunning && _lastPhase != "break" && st.IsRunning && phase == "break")
        {
            ShowCelebration(CelebrationKind.BreakStarted);
        }

        _last = st;
        _lastPhase = phase;

        if (st.IsStarting) ShowGetReady(st.starting_sec);
        else CloseGetReady();

        _syncTicks++;
        if (_syncTicks % 3 == 0 && IsSyncConfigured) _ = SyncNow();

        UpdateTimerUi();
    }

    private void UpdateTimerUi()
    {
        var st = _core.State();
        bool isBreak = _core.CurrentPhase == "break" && !st.IsIdle;
        int safe = st.IsStarting ? st.starting_sec : st.remaining_sec;
        if (st.IsIdle && safe == 0) safe = 25 * 60;

        _clock.Text = st.IsStarting ? Math.Max(1, safe).ToString() : $"{safe / 60:00}:{safe % 60:00}";
        _clock.Visible = !st.IsStarting;
        _clock.ForeColor = st.IsIdle ? FocusTheme.TextMuted : FocusTheme.Text;

        _ring.Visible = st.IsStarting;
        _startingHeadline.Visible = st.IsStarting;
        _startingDetail.Visible = st.IsStarting;
        if (st.IsStarting) _ring.Seconds = Math.Max(1, safe);

        _status.Text = st.IsStarting ? "GET READY"
            : st.IsRunning && isBreak ? "BREAK"
            : st.IsRunning ? "FOCUSING"
            : st.IsPaused && isBreak ? "BREAK PAUSED"
            : st.IsPaused ? "PAUSED"
            : "READY";

        Color statusColor = st.IsStarting ? FocusTheme.PauseAccent
            : st.IsRunning && isBreak ? FocusTheme.BreakAccent
            : st.IsRunning ? FocusTheme.Primary
            : st.IsPaused ? FocusTheme.PauseAccent
            : FocusTheme.TextMuted;
        _status.ForeColor = statusColor;
        _dot.DotColor = statusColor;
        _dot.Breathing = st.IsRunning;

        if (st.IsIdle)
        {
            _activeTaskId = null;
            _lastTimerTaskId = "";
            foreach (var row in _rows)
            {
                if (row.IsActive)
                {
                    row.IsActive = false;
                    row.Invalidate();
                }
            }
        }
        else if (!string.IsNullOrEmpty(_core.TimerTaskId) && _core.TimerTaskId != _lastTimerTaskId)
        {
            _lastTimerTaskId = _core.TimerTaskId!;
            _activeTaskId = _core.TimerTaskId;
            _activeTaskTitle = _core.ListTasks().FirstOrDefault(t => t.Id == _activeTaskId)?.Title
                               ?? "Focus session";
            foreach (var row in _rows)
            {
                row.IsActive = row.Task.Id == _activeTaskId;
                row.Invalidate();
            }
        }

        _active.Text = isBreak ? "Take a break"
            : st.IsIdle ? "No active task"
            : string.IsNullOrEmpty(_activeTaskTitle) ? "Focus session" : _activeTaskTitle;

        int total = Math.Max(1, st.remaining_sec + st.elapsed_sec);
        _progress.Fraction = st.IsIdle ? 0 : Math.Clamp((double)st.elapsed_sec / total, 0, 1);
        _progress.FillColor = st.IsStarting ? FocusTheme.PauseAccent
            : isBreak ? FocusTheme.BreakAccent
            : FocusTheme.Primary;

        _startButton.Text = st.IsPaused ? "Resume" : st.IsStarting ? "Get ready" : "Start";
        _startButton.Enabled = st.IsIdle || st.IsPaused;
        _pauseButton.Enabled = st.IsRunning;
        _stopButton.Enabled = !st.IsIdle;

        int breakLength = _core.BreakLengthSec;
        for (int i = 0; i < _breakChips.Length; i++)
        {
            _breakChips[i].Selected = _breakSeconds[i] == breakLength;
            _breakChips[i].Enabled = !(st.IsRunning || st.IsStarting);
            _breakChips[i].Invalidate();
        }

        string trayText = st.IsRunning ? $"FocusCore — {_status.Text} {_clock.Text}" : "FocusCore — Idle";
        _tray.Text = trayText.Length > 63 ? trayText[..63] : trayText;
    }

    private void ShowCelebration(CelebrationKind kind)
    {
        string subtitle = kind switch
        {
            CelebrationKind.BreakStarted => $"{Math.Max(1, _core.BreakLengthSec / 60)}-minute break begins now.",
            CelebrationKind.BreakEnded => "Ready when you are.",
            _ => $"{Math.Max(1, _last.elapsed_sec / 60)}m logged · " +
                 (string.IsNullOrEmpty(_activeTaskTitle) ? "Focus session" : _activeTaskTitle),
        };
        string quote = kind == CelebrationKind.BreakStarted ? Quotes.BreakQuote() : Quotes.EndQuote();
        var popup = new CelebrationForm(kind, subtitle, quote);
        popup.FormClosed += (_, _) => popup.Dispose();
        popup.Show();

        _tray.BalloonTipTitle = kind switch
        {
            CelebrationKind.BreakStarted => "Break time",
            CelebrationKind.BreakEnded => "Break complete",
            _ => "Session complete",
        };
        _tray.BalloonTipText = quote;
        _tray.ShowBalloonTip(4000);
    }

    private void ShowGetReady(int seconds)
    {
        if (_getReady == null || _getReady.IsDisposed)
        {
            _getReady = new GetReadyForm();
            _getReady.FormClosed += (_, _) => _getReady = null;
            _getReady.CancelRequested += () =>
            {
                CloseGetReady();
                StopTimer();
            };
            _getReady.Show();
        }
        _getReady.SetSeconds(Math.Max(1, seconds));
    }

    private void CloseGetReady()
    {
        var popup = _getReady;
        _getReady = null;
        if (popup != null && !popup.IsDisposed) popup.Close();
    }

    // MARK: - Sync

    private bool IsSyncConfigured =>
        !string.IsNullOrWhiteSpace(_syncServer) && !string.IsNullOrWhiteSpace(_syncToken);

    private void LoadSyncSettings()
    {
        _syncServer = SystemIntegration.GetSyncServerURL();
        _syncToken = SystemIntegration.GetSyncToken();
        _syncState = IsSyncConfigured ? SyncState.NotSynced : SyncState.LocalOnly;
    }

    private void OpenSettings()
    {
        using var dialog = new SettingsForm();
        dialog.ShowDialog(this);
        _syncServer = SystemIntegration.GetSyncServerURL();
        _syncToken = SystemIntegration.GetSyncToken();
        if (dialog.SyncSucceeded)
        {
            _lastSyncAt = DateTime.Now;
            _syncState = SyncState.Synced;
        }
        else if (dialog.SettingsChanged)
        {
            _syncState = IsSyncConfigured ? SyncState.NotSynced : SyncState.LocalOnly;
        }
        UpdateSyncUi();
        UpdateTimerUi();
    }

    private async Task SyncNow()
    {
        if (!IsSyncConfigured || _syncing) return;
        _syncing = true;
        SetSyncState(SyncState.Syncing);
        string server = _syncServer;
        string token = _syncToken;
        bool ok = await Task.Run(() =>
            _core.Sync(server, token) == 0 && _core.SyncTimer(server, token) == 0);
        _syncing = false;
        if (ok)
        {
            _lastSyncAt = DateTime.Now;
            SetSyncState(SyncState.Synced);
            RefreshTasks();
            UpdateTimerUi();
        }
        else
        {
            SetSyncState(SyncState.Error);
        }
    }

    private void SetSyncState(SyncState state)
    {
        _syncState = state;
        UpdateSyncUi();
    }

    private void UpdateSyncUi()
    {
        string label;
        Color dot;
        switch (_syncState)
        {
            case SyncState.Synced:
                label = "Synced";
                dot = FocusTheme.SuccessAccent;
                break;
            case SyncState.Syncing:
                label = "Syncing…";
                dot = FocusTheme.PauseAccent;
                break;
            case SyncState.Error:
                label = "Sync error";
                dot = FocusTheme.ErrorAccent;
                break;
            case SyncState.NotSynced:
                label = "Not synced";
                dot = FocusTheme.PauseAccent;
                break;
            default:
                label = "Local only";
                dot = FocusTheme.TextMuted;
                break;
        }
        _syncChip.Label = label;
        _syncChip.DotColor = dot;
        UpdateFooter();
    }

    private void UpdateFooter()
    {
        if (!string.IsNullOrEmpty(_toast))
        {
            _footer.Text = _toast;
            _footer.ForeColor = FocusTheme.Text;
            return;
        }

        switch (_syncState)
        {
            case SyncState.Synced:
                _footer.Text = _lastSyncAt is DateTime at
                    ? $"Synced {Relative(at)}."
                    : "Synced just now.";
                _footer.ForeColor = FocusTheme.TextMuted;
                break;
            case SyncState.Syncing:
                _footer.Text = "Syncing…";
                _footer.ForeColor = FocusTheme.TextMuted;
                break;
            case SyncState.Error:
                _footer.Text = "Sync error · tasks stay local.";
                _footer.ForeColor = FocusTheme.ErrorAccent;
                break;
            case SyncState.NotSynced:
                _footer.Text = "Sync configured · not synced yet.";
                _footer.ForeColor = FocusTheme.TextMuted;
                break;
            default:
                _footer.Text = "Stored locally on this PC.";
                _footer.ForeColor = FocusTheme.TextMuted;
                break;
        }
    }

    private static string Relative(DateTime when)
    {
        var delta = DateTime.Now - when;
        if (delta.TotalSeconds < 45) return "just now";
        if (delta.TotalMinutes < 60) return $"{Math.Max(1, (int)delta.TotalMinutes)}m ago";
        if (delta.TotalHours < 24) return $"{(int)delta.TotalHours}h ago";
        return $"{(int)delta.TotalDays}d ago";
    }

    private void ShowToast(string message)
    {
        _toast = message;
        _toastTimer.Stop();
        _toastTimer.Start();
        UpdateFooter();
    }

    // MARK: - Tray, hotkey, lifecycle

    private ContextMenuStrip BuildTrayMenu()
    {
        var menu = new ContextMenuStrip();
        menu.Items.Add("Show FocusCore", null, (_, _) => ShowMain());
        menu.Items.Add("Pause / Resume", null, (_, _) =>
        {
            var st = _core.State();
            if (st.IsRunning) PauseTimer();
            else if (st.IsPaused) StartOrResume();
        });
        menu.Items.Add("Quick add", null, (_, _) =>
        {
            ShowMain();
            _quickAdd.Focus();
        });
        menu.Items.Add("Settings…", null, (_, _) => OpenSettings());
        menu.Items.Add(new ToolStripSeparator());
        menu.Items.Add("Quit", null, (_, _) =>
        {
            _tray.Visible = false;
            Application.Exit();
        });
        return menu;
    }

    private void ShowMain()
    {
        Show();
        WindowState = FormWindowState.Normal;
        Activate();
    }

    private static (Icon icon, bool owned) LoadAppIcon()
    {
        try
        {
            string path = Path.Combine(AppContext.BaseDirectory, "FocusCore.ico");
            if (File.Exists(path)) return (new Icon(path), true);
        }
        catch
        {
            // Fall back to the stock icon below.
        }
        return (SystemIcons.Application, false);
    }

    protected override void OnKeyDown(KeyEventArgs e)
    {
        var st = _core.State();
        if (e.KeyCode == Keys.Escape && st.IsStarting)
        {
            StopTimer();
            e.Handled = true;
            e.SuppressKeyPress = true;
            return;
        }

        // Space is the desktop pause/resume shortcut, but text fields,
        // buttons and task rows keep their native Space behavior.
        if (e.KeyCode == Keys.Space && !e.Control && !e.Alt && !e.Shift &&
            ActiveControl is not TextBoxBase &&
            ActiveControl is not ButtonBase &&
            ActiveControl is not TaskRow)
        {
            if (st.IsRunning) PauseTimer();
            else if (st.IsPaused) StartOrResume();
            e.Handled = true;
            e.SuppressKeyPress = true;
            return;
        }

        base.OnKeyDown(e);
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
        _toastTimer.Stop();
        _tray.Visible = false;
        _tray.Dispose();
        _toolTip.Dispose();
        if (_ownsIcon) _appIcon.Dispose();
        _core.Close();
        base.OnFormClosed(e);
    }

    protected override void WndProc(ref Message m)
    {
        if (m.Msg == WM_HOTKEY && m.WParam.ToInt32() == HOTKEY_ID)
        {
            ShowMain();
            _quickAdd.Focus();
            _quickAdd.SelectAll();
            return;
        }
        base.WndProc(ref m);
    }
}
