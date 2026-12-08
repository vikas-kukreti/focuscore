using System;
using System.Collections.Generic;
using System.Drawing;
using System.IO;
using System.Linq;
using System.Runtime.InteropServices;
using System.Threading.Tasks;
using System.Windows.Forms;
using Microsoft.Win32;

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
    private Chip _modeChip = null!;
    private ContextMenuStrip _modeMenu = null!;
    private Label _startingHeadline = null!;
    private Label _startingDetail = null!;
    private RingControl _ring = null!;
    private RoundedPanel _breakTrack = null!;
    private Chip[] _breakChips = Array.Empty<Chip>();
    private FlowLayoutPanel _controlsHost = null!;
    private RoundedButton _startButton = null!;
    private RoundedButton _pauseButton = null!;
    private RoundedButton _resetButton = null!;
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
    private LinkLabel _timeboxLink = null!;
    private Label _hint = null!;

    // In-window subviews (Task Detail & Timebox) matching Android & macOS.
    private Panel _detailPanel = null!;
    private string? _detailTaskId;
    private TextBox _detailTitle = null!;
    private TextBox _detailNotes = null!;
    private Label _detailLogged = null!;
    private Label _detailTimeboxInfo = null!;
    private RoundedButton _detailClearTimebox = null!;
    private RoundedButton _detailCompleteBtn = null!;
    private RoundedButton _detailStartBtn = null!;
    private Chip[] _detailDurChips = Array.Empty<Chip>();
    private Chip[] _detailRepeatChips = Array.Empty<Chip>();
    private FlowLayoutPanel _subtaskListHost = null!;
    private TextBox _subtaskInput = null!;
    private int _detailDurationSec = 25 * 60;
    private string _detailRepeatRule = "none";

    private Panel _timeboxPanel = null!;
    private Panel _timeboxScrollHost = null!;
    private readonly List<Panel> _timeboxSlotRows = new();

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
    private string _lastNotifiedTimeboxKey = "";
    private GetReadyForm? _getReady;

    private readonly string[] _repeatRules = { "none", "daily", "weekdays", "weekly", "monthly" };
    private readonly int[] _breakSeconds = { 0, 5 * 60, 10 * 60 };
    private readonly int[] _pomodoroDurations = { 15 * 60, 25 * 60, 45 * 60, 60 * 60 };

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
        BuildDetailPanel();
        BuildTimeboxPanel();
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
        ApplyTheme();
        if (IsSyncConfigured) _ = SyncNow(fullSync: true);
        SystemEvents.UserPreferenceChanged += OnUserPreferenceChanged;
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
            Tag = ThemeRole.BgPanel,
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
            Tag = ThemeRole.PrimaryText,
        });

        _date = new Label
        {
            Text = DateTime.Now.ToString("ddd, MMM d"),
            Location = new Point(32, 23),
            Size = new Size(340, 17),
            Font = FocusTheme.Ui(8.5f),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
            Tag = ThemeRole.MutedText,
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
            AccessibleName = "Open settings",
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
            Role = RoundedPanelRole.Subtle,
            DrawBorder = FocusTheme.IsHighContrast,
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
                CornerRadius = 5,
                AccessibleName = seconds == 0 ? "No breaks" : $"{seconds / 60}-minute break",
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
            Tag = ThemeRole.MutedText,
        };
        _timerCard.Controls.Add(_active);

        _clock = new Label
        {
            Text = "25:00",
            Location = new Point(16, 55),
            Size = new Size(210, 56),
            Font = FocusTheme.Mono(38f, FontStyle.Bold),
            ForeColor = FocusTheme.Text,
            BackColor = Color.Transparent,
            TextAlign = ContentAlignment.MiddleLeft,
        };
        _timerCard.Controls.Add(_clock);

        _modeMenu = new ContextMenuStrip();
        foreach (int sec in _pomodoroDurations)
        {
            int duration = sec;
            _modeMenu.Items.Add($"{duration / 60}m Pomodoro", null, (_, _) => SelectSessionConfig(TimerMode.Pomodoro, duration));
        }
        _modeMenu.Items.Add(new ToolStripSeparator());
        _modeMenu.Items.Add("Stopwatch (open-ended)", null, (_, _) => SelectSessionConfig(TimerMode.Stopwatch, _core.PreferredDurationSec));

        _modeChip = new Chip
        {
            Text = "25m Pomodoro ▾",
            Location = new Point(16, 114),
            Size = new Size(126, 22),
            FillWhenUnselected = true,
            Font = FocusTheme.Ui(8.25f),
            AccessibleName = "Session duration and mode",
        };
        _modeChip.Click += (_, _) => _modeMenu.Show(_modeChip, new Point(0, _modeChip.Height + 2));
        _timerCard.Controls.Add(_modeChip);
        _toolTip.SetToolTip(_modeChip, "Choose Pomodoro length or Stopwatch");

        _ring = new RingControl
        {
            Location = new Point(16, 57),
            Size = new Size(52, 52),
            Visible = false,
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
            Tag = ThemeRole.PrimaryText,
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
            Tag = ThemeRole.MutedText,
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
            Tag = ThemeRole.SurfacePanel,
        };
        _timerCard.Controls.Add(_controlsHost);

        _startButton = FocusTheme.PrimaryButton("Start");
        _startButton.Size = new Size(80, 30);
        _startButton.Margin = new Padding(0, 0, 6, 0);
        _startButton.Click += (_, _) => StartOrResume();
        _controlsHost.Controls.Add(_startButton);

        _pauseButton = FocusTheme.SecondaryButton("Pause");
        _pauseButton.Size = new Size(70, 30);
        _pauseButton.Margin = new Padding(0, 0, 6, 0);
        _pauseButton.Click += (_, _) => PauseTimer();
        _controlsHost.Controls.Add(_pauseButton);

        _resetButton = FocusTheme.SecondaryButton("Reset");
        _resetButton.Size = new Size(64, 30);
        _resetButton.Margin = new Padding(0, 0, 6, 0);
        _resetButton.Visible = false;
        _resetButton.Click += (_, _) => ResetTimer();
        _controlsHost.Controls.Add(_resetButton);

        _stopButton = FocusTheme.SecondaryButton("Stop");
        _stopButton.Size = new Size(60, 30);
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
            Tag = ThemeRole.PrimaryText,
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
            AccessibleName = "Add a task",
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
            AccessibleName = "Repeat rule",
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
            Tag = ThemeRole.BgPanel,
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
            Tag = ThemeRole.MutedText,
        };
        _filterBar.Controls.Add(_openCount);

        // Hairline task list --------------------------------------------------
        _listCard = new RoundedPanel
        {
            Location = new Point(16, 342),
            Size = new Size(width - 32, ClientSize.Height - 342 - 52),
            Anchor = AnchorStyles.Top | AnchorStyles.Bottom | AnchorStyles.Left | AnchorStyles.Right,
            CornerRadius = 8,
            Role = RoundedPanelRole.Surface,
            AutoScroll = true,
        };
        Controls.Add(_listCard);

        _emptyLabel = new Label
        {
            Text = "Nothing scheduled.\r\nType above to add a task.",
            Location = new Point(0, 40),
            Size = new Size(_listCard.Width, 100),
            Font = FocusTheme.Ui(9.5f),
            ForeColor = FocusTheme.TextMuted,
            BackColor = FocusTheme.Surface,
            TextAlign = ContentAlignment.MiddleCenter,
            Tag = ThemeRole.MutedText,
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
            Size = new Size(340, 18),
            Anchor = AnchorStyles.Bottom | AnchorStyles.Left,
            Font = FocusTheme.Ui(8.5f),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
            AutoEllipsis = true,
        };
        Controls.Add(_footer);

        _timeboxLink = new LinkLabel
        {
            Text = "Timebox",
            Location = new Point(ClientSize.Width - 290, ClientSize.Height - 30),
            Size = new Size(64, 18),
            Anchor = AnchorStyles.Bottom | AnchorStyles.Right,
            Font = FocusTheme.Ui(8.5f, FontStyle.Bold),
            LinkColor = FocusTheme.LinkAccent,
            ActiveLinkColor = FocusTheme.LinkAccent,
            VisitedLinkColor = FocusTheme.LinkAccent,
            LinkBehavior = LinkBehavior.HoverUnderline,
            BackColor = Color.Transparent,
            TextAlign = ContentAlignment.MiddleRight,
        };
        _timeboxLink.LinkClicked += (_, _) => OpenTimeboxView();
        Controls.Add(_timeboxLink);

        _hint = new Label
        {
            Text = "Ctrl+Shift+Space quick add",
            Location = new Point(ClientSize.Width - 220, ClientSize.Height - 30),
            Size = new Size(204, 18),
            Anchor = AnchorStyles.Bottom | AnchorStyles.Right,
            Font = FocusTheme.Ui(8.5f),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
            TextAlign = ContentAlignment.MiddleRight,
            Tag = ThemeRole.MutedText,
        };
        Controls.Add(_hint);
    }

    // MARK: - In-window Task Detail View

    private void BuildDetailPanel()
    {
        _detailPanel = new Panel
        {
            Location = new Point(16, 60),
            Size = new Size(ClientSize.Width - 32, ClientSize.Height - 104),
            Anchor = AnchorStyles.Top | AnchorStyles.Bottom | AnchorStyles.Left | AnchorStyles.Right,
            BackColor = FocusTheme.Bg,
            Visible = false,
            AutoScroll = true,
            Tag = ThemeRole.BgPanel,
        };
        Controls.Add(_detailPanel);

        var topBar = new Panel { Location = new Point(0, 0), Size = new Size(_detailPanel.Width, 36), Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right, Tag = ThemeRole.BgPanel };
        _detailPanel.Controls.Add(topBar);

        var backBtn = FocusTheme.SecondaryButton("← Back");
        backBtn.Location = new Point(0, 3);
        backBtn.Size = new Size(76, 28);
        backBtn.Click += (_, _) => CloseSubview();
        topBar.Controls.Add(backBtn);

        topBar.Controls.Add(new Label
        {
            Text = "Task detail",
            Location = new Point(88, 6),
            Size = new Size(200, 22),
            Font = FocusTheme.Ui(11.5f, FontStyle.Bold),
            ForeColor = FocusTheme.Text,
            Tag = ThemeRole.PrimaryText,
        });

        var deleteBtn = FocusTheme.SecondaryButton("Delete");
        deleteBtn.Role = ButtonRole.Destructive;
        deleteBtn.Location = new Point(topBar.Width - 76, 3);
        deleteBtn.Size = new Size(76, 28);
        deleteBtn.Anchor = AnchorStyles.Top | AnchorStyles.Right;
        deleteBtn.Click += (_, _) =>
        {
            if (_detailTaskId == null) return;
            var task = _core.ListTasks().FirstOrDefault(t => t.Id == _detailTaskId);
            if (task != null) DeleteTask(task, fromDetail: true);
        };
        topBar.Controls.Add(deleteBtn);

        _detailCompleteBtn = FocusTheme.SecondaryButton("Complete");
        _detailCompleteBtn.Location = new Point(topBar.Width - 166, 3);
        _detailCompleteBtn.Size = new Size(82, 28);
        _detailCompleteBtn.Anchor = AnchorStyles.Top | AnchorStyles.Right;
        _detailCompleteBtn.Click += (_, _) =>
        {
            if (_detailTaskId == null) return;
            var task = _core.ListTasks().FirstOrDefault(t => t.Id == _detailTaskId);
            if (task != null)
            {
                ToggleTask(task);
                OpenDetailView(task.Id);
            }
        };
        topBar.Controls.Add(_detailCompleteBtn);

        var focusBox = new RoundedPanel
        {
            Location = new Point(0, 44),
            Size = new Size(_detailPanel.Width, 94),
            Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right,
            CornerRadius = 10,
        };
        _detailPanel.Controls.Add(focusBox);

        focusBox.Controls.Add(new Label
        {
            Text = "POMODORO LENGTH",
            Location = new Point(16, 12),
            Size = new Size(160, 16),
            Font = FocusTheme.Ui(8f, FontStyle.Bold),
            ForeColor = FocusTheme.TextMuted,
            Tag = ThemeRole.MutedText,
        });

        _detailLogged = new Label
        {
            Text = "",
            Location = new Point(focusBox.Width - 180, 12),
            Size = new Size(164, 16),
            Anchor = AnchorStyles.Top | AnchorStyles.Right,
            Font = FocusTheme.Ui(8.25f),
            ForeColor = FocusTheme.TextMuted,
            TextAlign = ContentAlignment.MiddleRight,
            Tag = ThemeRole.MutedText,
        };
        focusBox.Controls.Add(_detailLogged);

        _detailDurChips = new Chip[_pomodoroDurations.Length];
        for (int i = 0; i < _pomodoroDurations.Length; i++)
        {
            int sec = _pomodoroDurations[i];
            var chip = new Chip
            {
                Text = $"{sec / 60}m",
                Location = new Point(16 + i * 54, 38),
                Size = new Size(48, 28),
                CornerRadius = 6,
            };
            chip.Click += (_, _) =>
            {
                _detailDurationSec = sec;
                if (_detailTaskId != null) SystemIntegration.SetTaskDurationSec(_detailTaskId, sec);
                UpdateDetailChips();
            };
            focusBox.Controls.Add(chip);
            _detailDurChips[i] = chip;
        }

        _detailStartBtn = FocusTheme.PrimaryButton("Start 25m focus");
        _detailStartBtn.Location = new Point(focusBox.Width - 166, 36);
        _detailStartBtn.Size = new Size(150, 32);
        _detailStartBtn.Anchor = AnchorStyles.Top | AnchorStyles.Right;
        _detailStartBtn.Click += (_, _) =>
        {
            if (_detailTaskId == null) return;
            SaveDetailTask(silent: true);
            var task = _core.ListTasks().FirstOrDefault(t => t.Id == _detailTaskId);
            if (task != null && !task.Done)
            {
                CloseSubview();
                StartTask(task, _detailDurationSec, TimerMode.Pomodoro);
            }
        };
        focusBox.Controls.Add(_detailStartBtn);

        var fieldsBox = new RoundedPanel
        {
            Location = new Point(0, 148),
            Size = new Size(_detailPanel.Width, 270),
            Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right,
            CornerRadius = 10,
        };
        _detailPanel.Controls.Add(fieldsBox);

        fieldsBox.Controls.Add(new Label
        {
            Text = "Title",
            Location = new Point(16, 12),
            Size = new Size(200, 16),
            Font = FocusTheme.Ui(8.5f),
            ForeColor = FocusTheme.TextMuted,
            Tag = ThemeRole.MutedText,
        });
        _detailTitle = new TextBox
        {
            Location = new Point(16, 30),
            Size = new Size(fieldsBox.Width - 32, 26),
            Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right,
            BorderStyle = BorderStyle.Fixed3D,
            BackColor = FocusTheme.Surface,
            ForeColor = FocusTheme.Text,
            Font = FocusTheme.Ui(10f),
        };
        fieldsBox.Controls.Add(_detailTitle);

        fieldsBox.Controls.Add(new Label
        {
            Text = "Repeat",
            Location = new Point(16, 64),
            Size = new Size(100, 16),
            Font = FocusTheme.Ui(8.5f),
            ForeColor = FocusTheme.TextMuted,
            Tag = ThemeRole.MutedText,
        });

        _detailRepeatChips = new Chip[_repeatRules.Length];
        for (int i = 0; i < _repeatRules.Length; i++)
        {
            string rule = _repeatRules[i];
            var chip = new Chip
            {
                Text = rule == "none" ? "No repeat" : RepeatLabel(rule),
                Location = new Point(16 + i * 86, 84),
                Size = new Size(80, 24),
                CornerRadius = 5,
            };
            chip.Click += (_, _) =>
            {
                _detailRepeatRule = rule;
                UpdateDetailChips();
            };
            fieldsBox.Controls.Add(chip);
            _detailRepeatChips[i] = chip;
        }

        fieldsBox.Controls.Add(new Label
        {
            Text = "Notes",
            Location = new Point(16, 118),
            Size = new Size(200, 16),
            Font = FocusTheme.Ui(8.5f),
            ForeColor = FocusTheme.TextMuted,
            Tag = ThemeRole.MutedText,
        });
        _detailNotes = new TextBox
        {
            Location = new Point(16, 136),
            Size = new Size(fieldsBox.Width - 32, 82),
            Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right,
            Multiline = true,
            ScrollBars = ScrollBars.Vertical,
            BorderStyle = BorderStyle.Fixed3D,
            BackColor = FocusTheme.Surface,
            ForeColor = FocusTheme.Text,
            Font = FocusTheme.Ui(9.5f),
        };
        fieldsBox.Controls.Add(_detailNotes);

        var saveBtn = FocusTheme.PrimaryButton("Save changes");
        saveBtn.Location = new Point(fieldsBox.Width - 136, 226);
        saveBtn.Size = new Size(120, 30);
        saveBtn.Anchor = AnchorStyles.Top | AnchorStyles.Right;
        saveBtn.Click += (_, _) => SaveDetailTask(silent: false);
        fieldsBox.Controls.Add(saveBtn);

        _detailTimeboxInfo = new Label
        {
            Text = "Not timeboxed",
            Location = new Point(16, 232),
            Size = new Size(240, 20),
            Font = FocusTheme.Ui(8.75f),
            ForeColor = FocusTheme.TextMuted,
            Tag = ThemeRole.MutedText,
        };
        fieldsBox.Controls.Add(_detailTimeboxInfo);

        _detailClearTimebox = FocusTheme.SecondaryButton("Clear timebox");
        _detailClearTimebox.Location = new Point(260, 228);
        _detailClearTimebox.Size = new Size(106, 26);
        _detailClearTimebox.Visible = false;
        _detailClearTimebox.Click += (_, _) =>
        {
            if (_detailTaskId == null) return;
            _core.SetTaskTimebox(_detailTaskId, -1, 0, null);
            ShowToast("Timebox cleared.");
            RefreshTasks();
            OpenDetailView(_detailTaskId);
        };
        fieldsBox.Controls.Add(_detailClearTimebox);

        // Subtasks box
        var subtasksBox = new RoundedPanel
        {
            Location = new Point(0, 428),
            Size = new Size(_detailPanel.Width, 220),
            Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right,
            CornerRadius = 10,
        };
        _detailPanel.Controls.Add(subtasksBox);

        subtasksBox.Controls.Add(new Label
        {
            Text = "SUBTASKS",
            Location = new Point(16, 12),
            Size = new Size(200, 16),
            Font = FocusTheme.Ui(8f, FontStyle.Bold),
            ForeColor = FocusTheme.TextMuted,
            Tag = ThemeRole.MutedText,
        });

        _subtaskListHost = new FlowLayoutPanel
        {
            Location = new Point(14, 34),
            Size = new Size(subtasksBox.Width - 28, 134),
            Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right,
            FlowDirection = FlowDirection.TopDown,
            WrapContents = false,
            AutoScroll = true,
            BackColor = FocusTheme.Surface,
            Tag = ThemeRole.SurfacePanel,
        };
        subtasksBox.Controls.Add(_subtaskListHost);

        _subtaskInput = new TextBox
        {
            Location = new Point(16, 178),
            Size = new Size(subtasksBox.Width - 108, 24),
            Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right,
            BorderStyle = BorderStyle.Fixed3D,
            BackColor = FocusTheme.Surface,
            ForeColor = FocusTheme.Text,
            PlaceholderText = "Add a subtask…",
        };
        _subtaskInput.KeyDown += (_, e) =>
        {
            if (e.KeyCode == Keys.Enter)
            {
                e.SuppressKeyPress = true;
                AddDetailSubtask();
            }
        };
        subtasksBox.Controls.Add(_subtaskInput);

        var addSubBtn = FocusTheme.SecondaryButton("Add");
        addSubBtn.Location = new Point(subtasksBox.Width - 82, 176);
        addSubBtn.Size = new Size(66, 28);
        addSubBtn.Anchor = AnchorStyles.Top | AnchorStyles.Right;
        addSubBtn.Click += (_, _) => AddDetailSubtask();
        subtasksBox.Controls.Add(addSubBtn);
    }

    private void OpenDetailView(string taskId)
    {
        var all = _core.ListTasks();
        var task = all.FirstOrDefault(t => t.Id == taskId);
        if (task == null) return;
        _detailTaskId = taskId;
        _detailTitle.Text = task.Title;
        _detailNotes.Text = task.Notes;
        _detailRepeatRule = task.RepeatRule;
        _detailDurationSec = SystemIntegration.GetTaskDurationSec(task.Id, _core.PreferredDurationSec);
        _detailCompleteBtn.Visible = !task.Done;

        int loggedMin = _core.TaskLoggedSeconds(task.Id) / 60;
        _detailLogged.Text = loggedMin > 0 ? $"{loggedMin}m logged" : "No time logged yet";

        if (task.TimeboxStartMin is int startMin)
        {
            int dur = task.TimeboxDurationMin ?? 30;
            _detailTimeboxInfo.Text = $"Timebox: {startMin / 60:00}:{startMin % 60:00} · {dur}m";
            _detailClearTimebox.Visible = true;
        }
        else
        {
            _detailTimeboxInfo.Text = "Not timeboxed";
            _detailClearTimebox.Visible = false;
        }

        UpdateDetailChips();
        RebuildDetailSubtasks(all, task.Id);
        ShowSubview(_detailPanel);
    }

    private void UpdateDetailChips()
    {
        for (int i = 0; i < _pomodoroDurations.Length; i++)
        {
            _detailDurChips[i].Selected = _pomodoroDurations[i] == _detailDurationSec;
            _detailDurChips[i].Invalidate();
        }
        for (int i = 0; i < _repeatRules.Length; i++)
        {
            _detailRepeatChips[i].Selected = _repeatRules[i] == _detailRepeatRule;
            _detailRepeatChips[i].Invalidate();
        }
        _detailStartBtn.Text = $"Start {_detailDurationSec / 60}m focus";
    }

    private void RebuildDetailSubtasks(List<TaskItem> all, string parentId)
    {
        foreach (Control c in _subtaskListHost.Controls) c.Dispose();
        _subtaskListHost.Controls.Clear();
        var children = all.Where(t => t.ParentId == parentId).OrderBy(t => t.Done).ThenBy(t => t.SortOrder).ToList();
        if (children.Count == 0)
        {
            _subtaskListHost.Controls.Add(new Label
            {
                Text = "No subtasks yet.",
                Size = new Size(300, 24),
                Font = FocusTheme.Ui(8.75f),
                ForeColor = FocusTheme.TextMuted,
                Tag = ThemeRole.MutedText,
            });
            return;
        }

        foreach (var child in children)
        {
            var row = new Panel
            {
                Size = new Size(_subtaskListHost.ClientSize.Width - 22, 28),
                BackColor = FocusTheme.Surface,
                Tag = ThemeRole.SurfacePanel,
            };
            var cb = new CheckBox
            {
                Checked = child.Done,
                Text = child.Title,
                Location = new Point(2, 3),
                Size = new Size(row.Width - 40, 22),
                ForeColor = child.Done ? FocusTheme.TextMuted : FocusTheme.Text,
                Font = child.Done ? FocusTheme.Ui(9f, FontStyle.Strikeout) : FocusTheme.Ui(9f),
            };
            cb.CheckedChanged += (_, _) =>
            {
                _core.SetTaskStatus(child.Id, cb.Checked ? "done" : "todo");
                RefreshTasks();
                OpenDetailView(parentId);
            };
            row.Controls.Add(cb);

            var del = new Chip
            {
                Text = "×",
                Location = new Point(row.Width - 28, 3),
                Size = new Size(24, 22),
                FillWhenUnselected = false,
                AccessibleName = $"Remove subtask {child.Title}",
            };
            del.Click += (_, _) =>
            {
                _core.DeleteTask(child.Id);
                RefreshTasks();
                OpenDetailView(parentId);
            };
            row.Controls.Add(del);
            _subtaskListHost.Controls.Add(row);
        }
    }

    private void AddDetailSubtask()
    {
        if (_detailTaskId == null) return;
        string title = _subtaskInput.Text.Trim();
        if (title.Length == 0) return;
        if (_core.QuickAddSubtask(_detailTaskId, title) != null)
        {
            _subtaskInput.Text = "";
            RefreshTasks();
            OpenDetailView(_detailTaskId);
        }
    }

    private void SaveDetailTask(bool silent)
    {
        if (_detailTaskId == null) return;
        string title = _detailTitle.Text.Trim();
        if (title.Length == 0) return;
        _core.UpdateTaskFields(_detailTaskId, title, _detailNotes.Text, _detailRepeatRule);
        SystemIntegration.SetTaskDurationSec(_detailTaskId, _detailDurationSec);
        RefreshTasks();
        if (!silent) ShowToast("Saved changes.");
    }

    // MARK: - In-window Timebox View (06:00–23:00, 30m slots)

    private void BuildTimeboxPanel()
    {
        _timeboxPanel = new Panel
        {
            Location = new Point(16, 60),
            Size = new Size(ClientSize.Width - 32, ClientSize.Height - 104),
            Anchor = AnchorStyles.Top | AnchorStyles.Bottom | AnchorStyles.Left | AnchorStyles.Right,
            BackColor = FocusTheme.Bg,
            Visible = false,
            Tag = ThemeRole.BgPanel,
        };
        Controls.Add(_timeboxPanel);

        var topBar = new Panel { Location = new Point(0, 0), Size = new Size(_timeboxPanel.Width, 44), Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right, Tag = ThemeRole.BgPanel };
        _timeboxPanel.Controls.Add(topBar);

        var backBtn = FocusTheme.SecondaryButton("← Back");
        backBtn.Location = new Point(0, 6);
        backBtn.Size = new Size(76, 28);
        backBtn.Click += (_, _) => CloseSubview();
        topBar.Controls.Add(backBtn);

        topBar.Controls.Add(new Label
        {
            Text = "Timebox",
            Location = new Point(88, 2),
            Size = new Size(160, 22),
            Font = FocusTheme.Ui(12f, FontStyle.Bold),
            ForeColor = FocusTheme.Text,
            Tag = ThemeRole.PrimaryText,
        });
        topBar.Controls.Add(new Label
        {
            Text = "30-minute blocks · Click a slot to assign a task",
            Location = new Point(88, 23),
            Size = new Size(340, 16),
            Font = FocusTheme.Ui(8.5f),
            ForeColor = FocusTheme.TextMuted,
            Tag = ThemeRole.MutedText,
        });
        topBar.Controls.Add(new Label
        {
            Text = "06:00–23:00",
            Location = new Point(topBar.Width - 110, 10),
            Size = new Size(110, 20),
            Anchor = AnchorStyles.Top | AnchorStyles.Right,
            Font = FocusTheme.Mono(9f),
            ForeColor = FocusTheme.TextMuted,
            TextAlign = ContentAlignment.MiddleRight,
            Tag = ThemeRole.MutedText,
        });

        _timeboxScrollHost = new RoundedPanel
        {
            Location = new Point(0, 52),
            Size = new Size(_timeboxPanel.Width, _timeboxPanel.Height - 52),
            Anchor = AnchorStyles.Top | AnchorStyles.Bottom | AnchorStyles.Left | AnchorStyles.Right,
            CornerRadius = 10,
            Role = RoundedPanelRole.Surface,
            AutoScroll = true,
        };
        _timeboxPanel.Controls.Add(_timeboxScrollHost);
    }

    private void OpenTimeboxView()
    {
        RebuildTimeboxRows();
        ShowSubview(_timeboxPanel);
    }

    private void RebuildTimeboxRows()
    {
        foreach (var p in _timeboxSlotRows)
        {
            _timeboxScrollHost.Controls.Remove(p);
            p.Dispose();
        }
        _timeboxSlotRows.Clear();

        var all = _core.ListTasks().Where(t => string.IsNullOrEmpty(t.ParentId)).ToList();
        var today = CoreService.Today();
        var scheduledToday = all
            .Where(t => t.TimeboxStartMin != null && (string.IsNullOrEmpty(t.ScheduledDate) || t.ScheduledDate == today))
            .ToList();
        var openTasks = all.Where(t => !t.Done).OrderBy(t => t.SortOrder).ThenBy(t => t.Title).ToList();

        int nowMin = DateTime.Now.Hour * 60 + DateTime.Now.Minute;
        int rowWidth = Math.Max(200, _timeboxScrollHost.ClientSize.Width - SystemInformation.VerticalScrollBarWidth - 4);
        int y = 0;

        for (int min = 6 * 60; min <= 23 * 60; min += 30)
        {
            int slotMin = min;
            bool isNow = nowMin >= slotMin && nowMin < slotMin + 30;
            var owner = scheduledToday.FirstOrDefault(t => t.TimeboxStartMin == slotMin);

            var row = new Panel
            {
                Location = new Point(0, y),
                Size = new Size(rowWidth, 42),
                BackColor = isNow ? FocusTheme.PrimaryContainer : FocusTheme.Surface,
                Cursor = Cursors.Hand,
            };

            if (isNow)
            {
                row.Controls.Add(new Panel
                {
                    Location = new Point(0, 8),
                    Size = new Size(3, 26),
                    BackColor = FocusTheme.IsHighContrast ? SystemColors.HighlightText : FocusTheme.Primary,
                });
            }

            row.Controls.Add(new Label
            {
                Text = $"{slotMin / 60:00}:{slotMin % 60:00}",
                Location = new Point(14, 11),
                Size = new Size(54, 20),
                Font = FocusTheme.Mono(9f, isNow ? FontStyle.Bold : FontStyle.Regular),
                ForeColor = isNow ? FocusTheme.OnPrimaryContainer : FocusTheme.TextMuted,
                BackColor = Color.Transparent,
            });

            var titleLbl = new Label
            {
                Text = owner != null ? owner.Title : "Free",
                Location = new Point(74, 11),
                Size = new Size(rowWidth - 170, 20),
                Font = FocusTheme.Ui(9.5f, owner != null ? FontStyle.Bold : FontStyle.Regular),
                ForeColor = isNow ? FocusTheme.OnPrimaryContainer : owner != null ? FocusTheme.Text : FocusTheme.TextMuted,
                BackColor = Color.Transparent,
                AutoEllipsis = true,
            };
            row.Controls.Add(titleLbl);

            row.Controls.Add(new Label
            {
                Text = isNow ? "Now · 30m" : owner != null ? "30m" : "",
                Location = new Point(rowWidth - 92, 11),
                Size = new Size(78, 20),
                Font = FocusTheme.Ui(8.25f),
                ForeColor = isNow ? FocusTheme.OnPrimaryContainer : FocusTheme.TextMuted,
                BackColor = Color.Transparent,
                TextAlign = ContentAlignment.MiddleRight,
            });

            row.Controls.Add(new Panel
            {
                Location = new Point(14, 41),
                Size = new Size(rowWidth - 28, 1),
                BackColor = FocusTheme.Outline,
            });

            EventHandler clickHandler = (_, _) =>
            {
                var menu = new ContextMenuStrip();
                if (owner != null)
                {
                    menu.Items.Add($"Clear “{owner.Title}”", null, (_, _) =>
                    {
                        _core.SetTaskTimebox(owner.Id, -1, 0, null);
                        ShowToast($"Cleared {slotMin / 60:00}:{slotMin % 60:00}.");
                        RefreshTasks();
                        RebuildTimeboxRows();
                    });
                    menu.Items.Add(new ToolStripSeparator());
                }
                if (openTasks.Count == 0)
                {
                    var emptyItem = new ToolStripMenuItem("Add a task first to assign") { Enabled = false };
                    menu.Items.Add(emptyItem);
                }
                else
                {
                    foreach (var candidate in openTasks.Take(12))
                    {
                        var task = candidate;
                        menu.Items.Add(task.Title, null, (_, _) =>
                        {
                            _core.SetTaskTimebox(task.Id, slotMin, 30, CoreService.Today());
                            ShowToast($"Scheduled at {slotMin / 60:00}:{slotMin % 60:00}.");
                            RefreshTasks();
                            RebuildTimeboxRows();
                        });
                    }
                }
                menu.Show(row, new Point(74, row.Height));
            };
            row.Click += clickHandler;
            titleLbl.Click += clickHandler;

            _timeboxScrollHost.Controls.Add(row);
            _timeboxSlotRows.Add(row);
            y += 42;
        }
        _timeboxScrollHost.AutoScrollMinSize = new Size(0, y);
    }

    private void ShowSubview(Panel panel)
    {
        _timerCard.Visible = false;
        _quickCard.Visible = false;
        _filterBar.Visible = false;
        _listCard.Visible = false;
        _detailPanel.Visible = panel == _detailPanel;
        _timeboxPanel.Visible = panel == _timeboxPanel;
        panel.BringToFront();
    }

    private void CloseSubview()
    {
        _detailPanel.Visible = false;
        _timeboxPanel.Visible = false;
        _detailTaskId = null;
        _timerCard.Visible = true;
        _quickCard.Visible = true;
        _filterBar.Visible = true;
        _listCard.Visible = true;
        RefreshTasks();
        UpdateTimerUi();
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
        var topLevel = all.Where(t => string.IsNullOrEmpty(t.ParentId)).ToList();
        var subtaskLookup = all
            .Where(t => !string.IsNullOrEmpty(t.ParentId))
            .GroupBy(t => t.ParentId!)
            .ToDictionary(g => g.Key, g => (Done: g.Count(x => x.Done), Total: g.Count()));

        var today = DateTime.Today;
        IEnumerable<TaskItem> filtered = _scope == TaskScope.Today
            ? topLevel.Where(t => string.IsNullOrWhiteSpace(t.ScheduledDate) ||
                                  (DateTime.TryParse(t.ScheduledDate, out var day) && day.Date == today))
            : topLevel;

        var ordered = filtered
            .OrderBy(t => t.Done)
            .ThenBy(t => t.SortOrder)
            .ThenBy(t => t.Title)
            .ToList();

        _openCount.Text = $"{filtered.Count(t => !t.Done)} open";

        int todayFocusedMin = _core.TodayLoggedSeconds() / 60;
        string dateBase = DateTime.Now.ToString("ddd, MMM d");
        _date.Text = todayFocusedMin > 0 ? $"{dateBase} · {todayFocusedMin}m focused" : dateBase;

        string subSig = string.Join(",", subtaskLookup.Select(kv => $"{kv.Key}:{kv.Value.Done}/{kv.Value.Total}"));
        string signature = _scope + "|" + subSig + "|" + string.Join("|", ordered.Select(t =>
            $"{t.Id}:{t.Title}:{t.Status}:{t.ScheduledDate}:{t.TimeboxStartMin}:{t.SortOrder}:{t.RepeatRule}:{t.UpdatedAt}"));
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
            subtaskLookup.TryGetValue(task.Id, out var counts);
            var row = new TaskRow(task)
            {
                ShowDate = _scope == TaskScope.All,
                IsActive = !string.IsNullOrEmpty(_activeTaskId) && task.Id == _activeTaskId,
                IsSelected = task.Id == _selectedTaskId,
                SubtaskDone = counts.Done,
                SubtaskTotal = counts.Total,
            };
            row.ToggleRequested += ToggleTask;
            row.PlayRequested += t => StartTask(t);
            row.EditRequested += t => OpenDetailView(t.Id);
            row.DeleteRequested += t => DeleteTask(t);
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
        var row = _rows.FirstOrDefault(r => r.Task.Id == task.Id);
        if (task.Done)
        {
            _core.SetTaskStatus(task.Id, "todo");
            row?.AnimateCompletion(false);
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
            else
            {
                row?.AnimateCompletion(true);
            }
        }
        RefreshTasks();
        UpdateTimerUi();
        if (IsSyncConfigured) _ = SyncNow(fullSync: true);
    }

    private void StartTask(TaskItem task, int? overrideSeconds = null, TimerMode? overrideMode = null)
    {
        if (task.Done) return;
        var mode = overrideMode ?? _core.PreferredMode;
        int dur = mode == TimerMode.Stopwatch
            ? 0
            : (overrideSeconds ?? SystemIntegration.GetTaskDurationSec(task.Id, _core.PreferredDurationSec));
        _selectedTaskId = task.Id;
        _activeTaskId = task.Id;
        _activeTaskTitle = task.Title;
        _lastTimerTaskId = task.Id;
        _core.TimerStart(task.Id, mode, dur);
        ShowToast($"Focusing on \"{task.Title}\".");
        var st = _core.State();
        if (st.IsStarting) ShowGetReady(st.starting_sec);
        RefreshTasks();
        UpdateTimerUi();
        if (IsSyncConfigured) _ = SyncNow(fullSync: false);
    }

    private void SelectSessionConfig(TimerMode mode, int durationSec)
    {
        _core.SetPreferredSession(mode, durationSec);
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
            if (IsSyncConfigured) _ = SyncNow(fullSync: false);
            return;
        }
        if (st.IsRunning || st.IsStarting) return;

        var all = _core.ListTasks().Where(t => string.IsNullOrEmpty(t.ParentId)).ToList();
        TaskItem? target = null;
        if (!string.IsNullOrEmpty(_selectedTaskId))
        {
            target = all.FirstOrDefault(t => t.Id == _selectedTaskId && !t.Done);
        }
        target ??= _rows.Select(r => r.Task).FirstOrDefault(t => !t.Done);
        target ??= all.FirstOrDefault(t => !t.Done);

        if (target != null)
        {
            StartTask(target);
            return;
        }

        string typedTitle = _quickAdd.Text.Trim();
        if (typedTitle.Length > 0)
        {
            var id = _core.QuickAdd(typedTitle, CoreService.Today(), "none");
            if (id != null)
            {
                _quickAdd.Text = "";
                _repeatIndex = 0;
                UpdateRepeatChip();
                target = _core.ListTasks().FirstOrDefault(t => t.Id == id);
                RefreshTasks();
                if (target != null)
                {
                    StartTask(target);
                    return;
                }
            }
        }

        // Ad-hoc focus session when no tasks exist (parity with macOS/Android).
        var mode = _core.PreferredMode;
        int dur = mode == TimerMode.Stopwatch ? 0 : _core.PreferredDurationSec;
        _activeTaskId = null;
        _activeTaskTitle = "Focus session";
        _core.TimerStart(Guid.NewGuid().ToString(), mode, dur);
        var started = _core.State();
        if (started.IsStarting) ShowGetReady(started.starting_sec);
        UpdateTimerUi();
        if (IsSyncConfigured) _ = SyncNow(fullSync: false);
    }

    private void PauseTimer()
    {
        _core.TimerPause();
        ShowToast("Paused.");
        UpdateTimerUi();
        if (IsSyncConfigured) _ = SyncNow(fullSync: false);
    }

    private void ResetTimer()
    {
        CloseGetReady();
        _core.TimerReset();
        _activeTaskId = null;
        _activeTaskTitle = "";
        _lastTimerTaskId = "";
        _last = _core.State();
        _lastPhase = _core.CurrentPhase;
        ShowToast("Timer reset.");
        RefreshTasks();
        UpdateTimerUi();
        if (IsSyncConfigured) _ = SyncNow(fullSync: false);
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
        if (IsSyncConfigured) _ = SyncNow(fullSync: true);
    }

    private void AddTask()
    {
        string title = _quickAdd.Text.Trim();
        if (title.Length == 0) return;
        string rule = _repeatRules[Math.Clamp(_repeatIndex, 0, _repeatRules.Length - 1)];
        string? sched = _scope == TaskScope.Today ? CoreService.Today() : null;
        string? newId = _core.QuickAdd(title, sched, rule);
        if (newId == null)
        {
            ShowToast("Failed to add task.");
            return;
        }
        _selectedTaskId = newId;
        _quickAdd.Text = "";
        _repeatIndex = 0;
        UpdateRepeatChip();
        ShowToast($"Added \"{title}\".");
        RefreshTasks();
        if (IsSyncConfigured) _ = SyncNow(fullSync: true);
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

    private void DeleteTask(TaskItem task, bool fromDetail = false)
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
        if (fromDetail) CloseSubview();
        RefreshTasks();
        ShowToast("Task deleted.");
        if (IsSyncConfigured) _ = SyncNow(fullSync: true);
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

        if (_last.IsRunning && st.IsIdle)
        {
            ShowCelebration(
                _lastPhase == "break" ? CelebrationKind.BreakEnded : CelebrationKind.SessionEnded);
            RefreshTasks();
        }
        else if (_last.IsRunning && _lastPhase != "break" && st.IsRunning && phase == "break")
        {
            ShowCelebration(CelebrationKind.BreakStarted);
            RefreshTasks();
        }

        _last = st;
        _lastPhase = phase;

        if (st.IsStarting) ShowGetReady(st.starting_sec);
        else CloseGetReady();

        CheckTimeboxReminders();

        _syncTicks++;
        if (IsSyncConfigured)
        {
            if (_syncTicks % 20 == 0) _ = SyncNow(fullSync: true);
            else if (_syncTicks % 3 == 0) _ = SyncNow(fullSync: false);
        }

        UpdateTimerUi();
    }

    private void CheckTimeboxReminders()
    {
        var now = DateTime.Now;
        int nowMin = now.Hour * 60 + now.Minute;
        string today = CoreService.Today();
        string keyPrefix = $"{today}:{nowMin}:";
        if (_lastNotifiedTimeboxKey.StartsWith(keyPrefix, StringComparison.Ordinal)) return;

        var hit = _core.ListTasks()
            .FirstOrDefault(t => string.IsNullOrEmpty(t.ParentId) &&
                                 !t.Done &&
                                 t.TimeboxStartMin == nowMin &&
                                 (string.IsNullOrEmpty(t.ScheduledDate) || t.ScheduledDate == today));
        if (hit != null)
        {
            _lastNotifiedTimeboxKey = keyPrefix + hit.Id;
            _tray.BalloonTipTitle = "Timebox starting";
            _tray.BalloonTipText = $"Your timebox for “{hit.Title}” begins now.";
            _tray.ShowBalloonTip(4000);
        }
    }

    private void UpdateTimerUi()
    {
        var st = _core.State();
        bool isBreak = _core.CurrentPhase == "break" && !st.IsIdle;
        bool isStopwatch = st.IsIdle ? _core.PreferredMode == TimerMode.Stopwatch : st.IsStopwatch;

        int shownSec;
        if (st.IsStarting)
        {
            shownSec = Math.Max(1, st.starting_sec);
        }
        else if (isStopwatch)
        {
            shownSec = st.IsIdle ? 0 : st.elapsed_sec;
        }
        else if (st.IsIdle)
        {
            shownSec = _core.PreferredDurationSec;
        }
        else
        {
            shownSec = st.remaining_sec;
        }

        _clock.Text = st.IsStarting ? shownSec.ToString() : $"{shownSec / 60:00}:{shownSec % 60:00}";
        _clock.Visible = !st.IsStarting;
        _clock.ForeColor = st.IsIdle ? FocusTheme.TextMuted : FocusTheme.Text;

        _modeChip.Visible = st.IsIdle;
        _modeChip.Text = _core.PreferredMode == TimerMode.Stopwatch
            ? "Stopwatch ▾"
            : $"{_core.PreferredDurationSec / 60}m Pomodoro ▾";

        _ring.Visible = st.IsStarting;
        _startingHeadline.Visible = st.IsStarting;
        _startingDetail.Visible = st.IsStarting;
        if (st.IsStarting) _ring.Seconds = Math.Max(1, shownSec);

        _status.Text = st.IsStarting ? "GET READY"
            : st.IsRunning && isBreak ? "BREAK"
            : st.IsRunning && isStopwatch ? "STOPWATCH"
            : st.IsRunning ? "FOCUSING"
            : st.IsPaused && isBreak ? "BREAK PAUSED"
            : st.IsPaused ? "PAUSED"
            : "READY";

        Color statusColor = st.IsStarting ? FocusTheme.PauseAccent
            : st.IsRunning && isBreak ? FocusTheme.BreakAccent
            : st.IsRunning ? FocusTheme.Primary
            : st.IsPaused ? FocusTheme.PauseAccent
            : FocusTheme.TextMuted;
        _status.ForeColor = FocusTheme.IsHighContrast && !st.IsIdle
            ? FocusTheme.LinkAccent
            : statusColor;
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
        _progress.Fraction = st.IsIdle || isStopwatch ? 0 : Math.Clamp((double)st.elapsed_sec / total, 0, 1);
        _progress.FillColor = st.IsStarting ? FocusTheme.PauseAccent
            : isBreak ? FocusTheme.BreakAccent
            : FocusTheme.Primary;

        _startButton.Text = st.IsPaused ? "Resume" : st.IsStarting ? "Get ready" : "Start";
        _startButton.Enabled = st.IsIdle || st.IsPaused;
        _pauseButton.Enabled = st.IsRunning;
        _resetButton.Visible = st.IsPaused;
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
        int loggedMin = Math.Max(1, (_last.elapsed_sec + 30) / 60);
        string subtitle = kind switch
        {
            CelebrationKind.BreakStarted => $"{Math.Max(1, _core.BreakLengthSec / 60)}-minute break begins now.",
            CelebrationKind.BreakEnded => "Ready when you are.",
            _ => $"{loggedMin}m logged · " +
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
        // Show floating card only when MainForm is minimized/inactive so we don't
        // cover the inline get-ready ring when the user is looking at MainForm.
        bool mainInBackground = !Visible || WindowState == FormWindowState.Minimized || Form.ActiveForm == null;
        if (!mainInBackground)
        {
            CloseGetReady();
            return;
        }
        if (_getReady == null || _getReady.IsDisposed)
        {
            _getReady = new GetReadyForm();
            _getReady.FormClosed += (_, _) => _getReady = null;
            _getReady.CancelRequested += () =>
            {
                CloseGetReady();
                ResetTimer();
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
        RefreshTasks();
        UpdateSyncUi();
        UpdateTimerUi();
    }

    private async Task SyncNow(bool fullSync)
    {
        if (!IsSyncConfigured || _syncing) return;
        _syncing = true;
        if (fullSync) SetSyncState(SyncState.Syncing);
        string server = _syncServer;
        string token = _syncToken;
        bool ok = await Task.Run(() =>
        {
            if (fullSync && _core.Sync(server, token) != 0) return false;
            return _core.SyncTimer(server, token) == 0;
        });
        _syncing = false;
        if (ok)
        {
            _lastSyncAt = DateTime.Now;
            SetSyncState(SyncState.Synced);
            if (fullSync) RefreshTasks();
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
            CloseSubview();
            _quickAdd.Focus();
        });
        menu.Items.Add("Timebox", null, (_, _) =>
        {
            ShowMain();
            OpenTimeboxView();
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
        if (e.KeyCode == Keys.Escape)
        {
            if (st.IsStarting)
            {
                ResetTimer();
                e.Handled = true;
                e.SuppressKeyPress = true;
                return;
            }
            if (_detailPanel.Visible || _timeboxPanel.Visible)
            {
                CloseSubview();
                e.Handled = true;
                e.SuppressKeyPress = true;
                return;
            }
        }

        if (e.KeyCode == Keys.Space && !e.Control && !e.Alt && !e.Shift &&
            ActiveControl is not TextBoxBase &&
            ActiveControl is not ButtonBase &&
            ActiveControl is not TaskRow &&
            ActiveControl is not Chip &&
            ActiveControl is not SegmentedControl)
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
        FocusTheme.ApplyWindowChrome(this);
        RegisterHotKey(Handle, HOTKEY_ID, MOD_CONTROL | MOD_SHIFT, VK_SPACE);
    }

    protected override void OnSystemColorsChanged(EventArgs e)
    {
        base.OnSystemColorsChanged(e);
        ApplyTheme();
    }

    private void OnUserPreferenceChanged(object? sender, UserPreferenceChangedEventArgs e)
    {
        if (IsDisposed) return;
        BeginInvoke(ApplyTheme);
    }

    private void ApplyTheme()
    {
        FocusTheme.Refresh();
        _breakTrack.DrawBorder = FocusTheme.IsHighContrast;
        FocusTheme.ApplyThemeTree(this);
        _emptyLabel.BackColor = FocusTheme.Surface;
        if (_timeboxPanel.Visible) RebuildTimeboxRows();
        if (_detailPanel.Visible && _detailTaskId != null)
        {
            RebuildDetailSubtasks(_core.ListTasks(), _detailTaskId);
        }
        UpdateSyncUi();
        UpdateTimerUi();
    }

    protected override void OnFormClosed(FormClosedEventArgs e)
    {
        SystemEvents.UserPreferenceChanged -= OnUserPreferenceChanged;
        UnregisterHotKey(Handle, HOTKEY_ID);
        _tick.Stop();
        _toastTimer.Stop();
        _tray.Visible = false;
        _tray.Dispose();
        _toolTip.Dispose();
        _modeMenu.Dispose();
        if (_ownsIcon) _appIcon.Dispose();
        _core.Close();
        base.OnFormClosed(e);
    }

    protected override void WndProc(ref Message m)
    {
        if (m.Msg == WM_HOTKEY && m.WParam.ToInt32() == HOTKEY_ID)
        {
            ShowMain();
            CloseSubview();
            _quickAdd.Focus();
            _quickAdd.SelectAll();
            return;
        }
        base.WndProc(ref m);
    }
}
