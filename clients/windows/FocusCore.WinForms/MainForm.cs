using System;
using System.Collections.Generic;
using System.Drawing;
using System.Globalization;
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
    private readonly System.Windows.Forms.Timer _reminderTimer = new() { Interval = 30_000 };
    private readonly HashSet<string> _firedReminders = new(StringComparer.Ordinal);
    private readonly NotifyIcon _tray;
    private readonly ToolTip _toolTip = new();
    private readonly Icon _appIcon;
    private readonly bool _ownsIcon;

    // Permanent left sidebar
    private Panel _sidebar = null!;
    private Panel _sidebarDivider = null!;
    private Panel _sidebarTop = null!;
    private FocusMarkControl _brandMark = null!;
    private Label _brandTitle = null!;
    private RoundedPanel _brandBadge = null!;
    private Label _brandBadgeLabel = null!;
    private SidebarCollapseButton _collapseBtn = null!;
    private Panel _sidebarNav = null!;
    private readonly Dictionary<SidebarDestination, SidebarNavButton> _navButtons = new();
    private Panel _sidebarBottom = null!;
    private SidebarTimerCard _sidebarTimerCard = null!;
    private SidebarSyncButton _sidebarSyncBtn = null!;
    private bool _sidebarCollapsed;

    // Main content root & footer
    private Panel _contentRoot = null!;
    private Panel _workspaceHost = null!;
    private Panel _footerBar = null!;
    private Panel _footerDivider = null!;
    private Label _footer = null!;
    private Label _hint = null!;

    // Today & Inbox view
    private Panel _tasksPage = null!;
    private Panel _tasksHeader = null!;
    private Panel _tasksHeaderDivider = null!;
    private Label _tasksTitle = null!;
    private Label _tasksSubtitle = null!;
    private Label _openCount = null!;
    private SearchBoxControl _tasksSearchBox = null!;
    private Chip _showCompletedChip = null!;
    private RoundedButton _tasksFocusBtn = null!;
    private Panel _tasksBody = null!;
    private QuickAddBar _tasksQuickBar = null!;
    private Panel _tasksQuickSpacer = null!;
    private RoundedPanel _listCard = null!;
    private Label _emptyLabel = null!;

    // Calendar view
    private Panel _calendarPage = null!;
    private Panel _calHeader = null!;
    private Panel _calHeaderDivider = null!;
    private Label _calTitle = null!;
    private Label _calMonthSubtitle = null!;
    private SearchBoxControl _calSearchBox = null!;
    private RoundedButton _calTodayBtn = null!;
    private RoundedButton _calFocusBtn = null!;
    private Panel _calBody = null!;
    private Panel _calLeftCol = null!;
    private RoundedPanel _calCard = null!;
    private MonthCalendar _monthCalendar = null!;
    private RoundedButton _calJumpTodayBtn = null!;
    private Label _calBoldLegend = null!;
    private Panel _calColSpacer = null!;
    private Panel _calRightCol = null!;
    private Panel _calDayHeader = null!;
    private Label _calDayTitle = null!;
    private Chip _calTodayBadge = null!;
    private Label _calDayCount = null!;
    private QuickAddBar _calQuickBar = null!;
    private Panel _calQuickSpacer = null!;
    private RoundedPanel _calListCard = null!;
    private Label _calEmptyLabel = null!;

    // Pomodoro view & shared timer card controls
    private Panel _pomodoroPage = null!;
    private Panel _pomoHeader = null!;
    private Panel _pomoHeaderDivider = null!;
    private Label _pomoTitle = null!;
    private Label _pomoSubtitle = null!;
    private RoundedButton _pomoViewTodayBtn = null!;
    private Panel _pomoScroll = null!;
    private Panel _pomoInner = null!;

    private RoundedPanel _timerCard = null!;
    private StatusDot _dot = null!;
    private Label _status = null!;
    private Label _active = null!;
    private Label _clock = null!;
    private Chip _modeChip = null!;
    private ContextMenuStrip _modeMenu = null!;
    private RingControl _ring = null!;
    private Label _startingHeadline = null!;
    private Label _startingDetail = null!;
    private RoundedPanel _breakTrack = null!;
    private Chip[] _breakChips = Array.Empty<Chip>();
    private FlowLayoutPanel _controlsHost = null!;
    private RoundedButton _startButton = null!;
    private RoundedButton _pauseButton = null!;
    private RoundedButton _resetButton = null!;
    private RoundedButton _stopButton = null!;
    private ProgressLine _progress = null!;

    private RoundedPanel _pomoSummaryCard = null!;
    private Label _pomoFocusedCap = null!;
    private Label _pomoFocusedVal = null!;
    private Panel _pomoSumDiv1 = null!;
    private Label _pomoSessionsCap = null!;
    private Label _pomoSessionsVal = null!;
    private Panel _pomoSumDiv2 = null!;
    private Label _pomoConfigCap = null!;
    private Label _pomoConfigVal = null!;
    private Label _pomoUpNextTitle = null!;
    private RoundedPanel _pomoUpNextCard = null!;
    private Label _pomoEmptyLabel = null!;

    // Embedded Settings view
    private SettingsPanel _settingsPage = null!;

    // In-window Task Detail subview (hosted inside _workspaceHost so sidebar stays visible)
    private Panel _detailPanel = null!;
    private Panel _detailInner = null!;
    private Panel _detailTopBar = null!;
    private RoundedButton _detailBackBtn = null!;
    private Label _detailHeading = null!;
    private RoundedButton _detailCompleteBtn = null!;
    private RoundedButton _detailDeleteBtn = null!;
    private RoundedButton _detailScheduleBtn = null!;
    private RoundedPanel _detailFocusBox = null!;
    private Label _detailFocusCap = null!;
    private Label _detailLogged = null!;
    private Chip[] _detailDurChips = Array.Empty<Chip>();
    private RoundedButton _detailStartBtn = null!;
    private RoundedPanel _detailFieldsBox = null!;
    private Label _detailTitleCap = null!;
    private TextBox _detailTitle = null!;
    private Label _detailRepeatCap = null!;
    private Chip[] _detailRepeatChips = Array.Empty<Chip>();
    private Label _detailNotesCap = null!;
    private TextBox _detailNotes = null!;
    private RoundedButton _detailSaveBtn = null!;
    private RoundedPanel _detailSubtasksBox = null!;
    private Label _detailSubtasksCap = null!;
    private FlowLayoutPanel _subtaskListHost = null!;
    private TextBox _subtaskInput = null!;
    private RoundedButton _addSubtaskBtn = null!;

    private string? _detailTaskId;
    private int _detailDurationSec = 25 * 60;
    private string _detailRepeatRule = "none";

    private readonly List<TaskRow> _rows = new();
    private string? _selectedTaskId;
    private string? _activeTaskId;
    private string _activeTaskTitle = "";
    private string _lastTimerTaskId = "";
    private string _taskSignature = "";
    private string _boldedDatesSignature = "";
    private string _syncServer = "";
    private string _syncToken = "";
    private bool _syncing;
    private DateTime? _lastSyncAt;
    private SyncState _syncState = SyncState.LocalOnly;
    private SidebarDestination _destination = SidebarDestination.Today;
    private DateTime _selectedCalendarDate = DateTime.Today;
    private string _searchText = "";
    private bool _showCompleted;
    private bool _suppressCalendarEvents;
    private string _toast = "";
    private int _syncTicks;
    private TimerState _last;
    private string _lastPhase = "work";
    private GetReadyForm? _getReady;
    private bool _getReadyHiddenForStart;
    private CelebrationForm? _celebration;
    private ReminderForm? _reminderForm;

    private readonly string[] _repeatRules = { "none", "daily", "weekdays", "weekly", "monthly" };
    private readonly int[] _breakSeconds = { 0, 5 * 60, 10 * 60 };
    private readonly int[] _pomodoroDurations = { 15 * 60, 25 * 60, 45 * 60, 60 * 60 };

    private const int HOTKEY_ID = 1;
    private const int WM_HOTKEY = 0x0312;
    private const uint MOD_CONTROL = 0x0002;
    private const uint MOD_SHIFT = 0x0001;
    private const uint VK_SPACE = 0x20;

    private enum SyncState { LocalOnly, NotSynced, Syncing, Synced, Error }

    [DllImport("user32.dll")] private static extern bool RegisterHotKey(IntPtr hWnd, int id, uint mods, uint vk);
    [DllImport("user32.dll")] private static extern bool UnregisterHotKey(IntPtr hWnd, int id);

    public MainForm()
    {
        SuspendLayout();
        Text = "FocusCore";
        AutoScaleDimensions = new SizeF(96F, 96F);
        AutoScaleMode = AutoScaleMode.Dpi;
        ClientSize = new Size(1120, 780);
        MinimumSize = new Size(980, 680);
        StartPosition = FormStartPosition.CenterScreen;
        BackColor = FocusTheme.Bg;
        ForeColor = FocusTheme.Text;
        Font = FocusTheme.Ui(9.5f);
        DoubleBuffered = true;
        KeyPreview = true;

        (_appIcon, _ownsIcon) = LoadAppIcon();
        Icon = _appIcon;

        _sidebarCollapsed = SystemIntegration.GetSidebarCollapsed();

        BuildUi();
        BuildDetailPanel();
        ResumeLayout(false);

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
        _reminderTimer.Tick += (_, _) => CheckTaskReminders();
        _reminderTimer.Start();

        SelectDestination(SidebarDestination.Today);
        CheckTaskReminders();
        ApplyTheme();
        if (IsSyncConfigured) _ = SyncNow(fullSync: true);
        SystemEvents.UserPreferenceChanged += OnUserPreferenceChanged;
    }

    private int S(int px) => LogicalToDeviceUnits(px);

    // MARK: - Layout Construction

    private void BuildUi()
    {
        _contentRoot = new Panel
        {
            Dock = DockStyle.Fill,
            BackColor = FocusTheme.Bg,
            Tag = ThemeRole.BgPanel,
        };
        Controls.Add(_contentRoot);

        _sidebar = new Panel
        {
            Dock = DockStyle.Left,
            Width = _sidebarCollapsed ? 68 : 220,
            BackColor = FocusTheme.Bg,
            Tag = ThemeRole.BgPanel,
        };
        Controls.Add(_sidebar);

        BuildSidebar();
        BuildFooterBar();

        _workspaceHost = new Panel
        {
            Dock = DockStyle.Fill,
            BackColor = FocusTheme.Bg,
            Tag = ThemeRole.BgPanel,
        };
        _contentRoot.Controls.Add(_workspaceHost);
        _workspaceHost.BringToFront();

        BuildTasksPage();
        BuildCalendarPage();
        BuildPomodoroPage();
        BuildSettingsPage();
    }

    private void BuildSidebar()
    {
        _sidebarDivider = new Panel
        {
            Dock = DockStyle.Right,
            Width = 1,
            BackColor = FocusTheme.Outline,
            Tag = ThemeRole.Hairline,
        };
        _sidebar.Controls.Add(_sidebarDivider);

        _sidebarTop = new Panel
        {
            Dock = DockStyle.Top,
            Height = 58,
            BackColor = FocusTheme.Bg,
            Tag = ThemeRole.BgPanel,
        };
        _sidebar.Controls.Add(_sidebarTop);

        _brandMark = new FocusMarkControl { Size = new Size(24, 24) };
        _sidebarTop.Controls.Add(_brandMark);

        _brandTitle = new Label
        {
            Text = "FocusCore",
            Font = FocusTheme.Ui(12.5f, FontStyle.Bold),
            ForeColor = FocusTheme.Text,
            BackColor = Color.Transparent,
            AutoEllipsis = true,
            Tag = ThemeRole.PrimaryText,
        };
        _sidebarTop.Controls.Add(_brandTitle);

        _brandBadge = new RoundedPanel
        {
            CornerRadius = 5,
            Role = RoundedPanelRole.Subtle,
            DrawBorder = false,
            Size = new Size(56, 18),
        };
        _brandBadgeLabel = new Label
        {
            Text = "Personal",
            Dock = DockStyle.Fill,
            Font = FocusTheme.Ui(7.75f),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
            TextAlign = ContentAlignment.MiddleCenter,
            Tag = ThemeRole.MutedText,
        };
        _brandBadge.Controls.Add(_brandBadgeLabel);
        _sidebarTop.Controls.Add(_brandBadge);

        _collapseBtn = new SidebarCollapseButton();
        _collapseBtn.Click += (_, _) => ToggleSidebarCollapsed();
        _sidebarTop.Controls.Add(_collapseBtn);

        _sidebarBottom = new Panel
        {
            Dock = DockStyle.Bottom,
            Height = 104,
            BackColor = FocusTheme.Bg,
            Tag = ThemeRole.BgPanel,
        };
        _sidebar.Controls.Add(_sidebarBottom);

        _sidebarTimerCard = new SidebarTimerCard();
        _sidebarTimerCard.Click += (_, _) => SelectDestination(SidebarDestination.Pomodoro);
        _sidebarBottom.Controls.Add(_sidebarTimerCard);
        _toolTip.SetToolTip(_sidebarTimerCard, "Open Pomodoro timer (Ctrl+4)");

        _sidebarSyncBtn = new SidebarSyncButton();
        _sidebarSyncBtn.Click += (_, _) => SelectDestination(SidebarDestination.Settings);
        _sidebarBottom.Controls.Add(_sidebarSyncBtn);
        _toolTip.SetToolTip(_sidebarSyncBtn, "Cross-device sync. Click to open Settings.");

        _sidebarNav = new Panel
        {
            Dock = DockStyle.Fill,
            AutoScroll = true,
            BackColor = FocusTheme.Bg,
            Tag = ThemeRole.BgPanel,
        };
        _sidebar.Controls.Add(_sidebarNav);
        _sidebarNav.BringToFront();

        (SidebarDestination dest, string title, string shortcut)[] items =
        {
            (SidebarDestination.Today, "Today", "Ctrl+1"),
            (SidebarDestination.Inbox, "Inbox", "Ctrl+2"),
            (SidebarDestination.Calendar, "Calendar", "Ctrl+3"),
            (SidebarDestination.Pomodoro, "Pomodoro", "Ctrl+4"),
            (SidebarDestination.Settings, "Settings", "Ctrl+,"),
        };

        foreach (var (dest, title, shortcut) in items)
        {
            var btn = new SidebarNavButton(dest, title);
            btn.Click += (_, _) => SelectDestination(dest);
            _sidebarNav.Controls.Add(btn);
            _navButtons[dest] = btn;
            _toolTip.SetToolTip(btn, $"{title} ({shortcut})");
        }

        _sidebar.Resize += (_, _) => LayoutSidebar();
        LayoutSidebar();
    }

    private void BuildFooterBar()
    {
        _footerBar = new Panel
        {
            Dock = DockStyle.Bottom,
            Height = 32,
            BackColor = FocusTheme.Bg,
            Tag = ThemeRole.BgPanel,
        };
        _contentRoot.Controls.Add(_footerBar);

        _footerDivider = new Panel
        {
            Dock = DockStyle.Top,
            Height = 1,
            BackColor = FocusTheme.Outline,
            Tag = ThemeRole.Hairline,
        };
        _footerBar.Controls.Add(_footerDivider);

        _footer = new Label
        {
            Text = "Stored locally on this PC.",
            Font = FocusTheme.Ui(8.5f),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
            AutoEllipsis = true,
            UseMnemonic = false,
        };
        _footerBar.Controls.Add(_footer);

        _hint = new Label
        {
            Text = "Ctrl+Shift+Space quick add",
            Font = FocusTheme.Ui(8.5f),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
            TextAlign = ContentAlignment.MiddleRight,
            Tag = ThemeRole.MutedText,
        };
        _footerBar.Controls.Add(_hint);

        _footerBar.Resize += (_, _) => LayoutFooterBar();
        LayoutFooterBar();
    }

    private void BuildTasksPage()
    {
        _tasksPage = new Panel
        {
            Dock = DockStyle.Fill,
            BackColor = FocusTheme.Bg,
            Tag = ThemeRole.BgPanel,
        };
        _workspaceHost.Controls.Add(_tasksPage);

        _tasksHeader = new Panel
        {
            Dock = DockStyle.Top,
            Height = 68,
            BackColor = FocusTheme.Bg,
            Tag = ThemeRole.BgPanel,
        };
        _tasksPage.Controls.Add(_tasksHeader);

        _tasksHeaderDivider = new Panel
        {
            Dock = DockStyle.Bottom,
            Height = 1,
            BackColor = FocusTheme.Outline,
            Tag = ThemeRole.Hairline,
        };
        _tasksHeader.Controls.Add(_tasksHeaderDivider);

        _tasksTitle = new Label
        {
            Text = "Today",
            Font = FocusTheme.Ui(20f, FontStyle.Bold),
            ForeColor = FocusTheme.Text,
            BackColor = Color.Transparent,
            Tag = ThemeRole.PrimaryText,
        };
        _tasksHeader.Controls.Add(_tasksTitle);

        _tasksSubtitle = new Label
        {
            Text = DateTime.Now.ToString("ddd, MMM d"),
            Font = FocusTheme.Ui(9.5f),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
            AutoEllipsis = true,
            Tag = ThemeRole.MutedText,
        };
        _tasksHeader.Controls.Add(_tasksSubtitle);

        _openCount = new Label
        {
            Text = "0 open",
            Font = FocusTheme.Ui(9.5f),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
            AutoEllipsis = true,
            UseMnemonic = false,
            Tag = ThemeRole.MutedText,
        };
        _tasksHeader.Controls.Add(_openCount);

        _tasksSearchBox = new SearchBoxControl();
        _tasksSearchBox.QueryChanged += (_, _) => OnSearchQueryChanged(_tasksSearchBox.Query);
        _tasksHeader.Controls.Add(_tasksSearchBox);
        _toolTip.SetToolTip(_tasksSearchBox, "Filter tasks by title and notes (Ctrl+F)");

        _showCompletedChip = new Chip
        {
            Text = "Show completed",
            FillWhenUnselected = true,
            Font = FocusTheme.Ui(8.5f),
            AccessibleName = "Show completed tasks",
        };
        _showCompletedChip.Click += (_, _) =>
        {
            _showCompleted = !_showCompleted;
            _showCompletedChip.Selected = _showCompleted;
            _showCompletedChip.Invalidate();
            RefreshTasks();
        };
        _tasksHeader.Controls.Add(_showCompletedChip);

        _tasksFocusBtn = FocusTheme.SecondaryButton("Start focus");
        _tasksFocusBtn.Font = FocusTheme.Ui(8.75f, FontStyle.Bold);
        _tasksFocusBtn.Click += (_, _) => OnHeaderFocusButtonClick();
        _tasksHeader.Controls.Add(_tasksFocusBtn);

        _tasksHeader.Resize += (_, _) => LayoutTasksHeader();

        _tasksBody = new Panel
        {
            Dock = DockStyle.Fill,
            BackColor = FocusTheme.Bg,
            Padding = new Padding(20, 14, 20, 14),
            Tag = ThemeRole.BgPanel,
        };
        _tasksPage.Controls.Add(_tasksBody);
        _tasksBody.BringToFront();

        _listCard = new RoundedPanel
        {
            Dock = DockStyle.Fill,
            CornerRadius = 14,
            Role = RoundedPanelRole.Surface,
            AutoScroll = true,
        };
        _tasksBody.Controls.Add(_listCard);

        _emptyLabel = new Label
        {
            Text = "Nothing scheduled today.\r\nType above to add a task.",
            Size = new Size(340, 80),
            Font = FocusTheme.Ui(9.5f),
            ForeColor = FocusTheme.TextMuted,
            BackColor = FocusTheme.Surface,
            TextAlign = ContentAlignment.MiddleCenter,
            UseMnemonic = false,
            Tag = ThemeRole.MutedText,
        };
        _listCard.Controls.Add(_emptyLabel);
        _listCard.Resize += (_, _) =>
        {
            if (_destination is SidebarDestination.Today or SidebarDestination.Inbox)
            {
                LayoutRows(_listCard);
                PositionEmptyLabel(_listCard, _emptyLabel);
            }
        };

        _tasksQuickSpacer = new Panel
        {
            Dock = DockStyle.Top,
            Height = 12,
            BackColor = FocusTheme.Bg,
            Tag = ThemeRole.BgPanel,
        };
        _tasksBody.Controls.Add(_tasksQuickSpacer);

        _tasksQuickBar = new QuickAddBar { Dock = DockStyle.Top };
        _tasksQuickBar.TaskSubmitted += (title, rule) => AddTaskFromQuickBar(title, rule, _tasksQuickBar);
        _tasksBody.Controls.Add(_tasksQuickBar);

        LayoutTasksHeader();
    }

    private void BuildCalendarPage()
    {
        _calendarPage = new Panel
        {
            Dock = DockStyle.Fill,
            BackColor = FocusTheme.Bg,
            Visible = false,
            Tag = ThemeRole.BgPanel,
        };
        _workspaceHost.Controls.Add(_calendarPage);

        _calHeader = new Panel
        {
            Dock = DockStyle.Top,
            Height = 68,
            BackColor = FocusTheme.Bg,
            Tag = ThemeRole.BgPanel,
        };
        _calendarPage.Controls.Add(_calHeader);

        _calHeaderDivider = new Panel
        {
            Dock = DockStyle.Bottom,
            Height = 1,
            BackColor = FocusTheme.Outline,
            Tag = ThemeRole.Hairline,
        };
        _calHeader.Controls.Add(_calHeaderDivider);

        _calTitle = new Label
        {
            Text = "Calendar",
            Font = FocusTheme.Ui(15f, FontStyle.Bold),
            ForeColor = FocusTheme.Text,
            BackColor = Color.Transparent,
            Tag = ThemeRole.PrimaryText,
        };
        _calHeader.Controls.Add(_calTitle);

        _calMonthSubtitle = new Label
        {
            Text = _selectedCalendarDate.ToString("MMMM yyyy"),
            Font = FocusTheme.Ui(8.75f),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
            Tag = ThemeRole.MutedText,
        };
        _calHeader.Controls.Add(_calMonthSubtitle);

        _calSearchBox = new SearchBoxControl();
        _calSearchBox.QueryChanged += (_, _) => OnSearchQueryChanged(_calSearchBox.Query);
        _calHeader.Controls.Add(_calSearchBox);
        _toolTip.SetToolTip(_calSearchBox, "Filter calendar tasks by title and notes (Ctrl+F)");

        _calTodayBtn = FocusTheme.SecondaryButton("Today");
        _calTodayBtn.Font = FocusTheme.Ui(8.75f);
        _calTodayBtn.Click += (_, _) => JumpCalendarToToday();
        _calHeader.Controls.Add(_calTodayBtn);

        _calFocusBtn = FocusTheme.SecondaryButton("Start focus");
        _calFocusBtn.Font = FocusTheme.Ui(8.75f, FontStyle.Bold);
        _calFocusBtn.Click += (_, _) => OnHeaderFocusButtonClick();
        _calHeader.Controls.Add(_calFocusBtn);

        _calHeader.Resize += (_, _) => LayoutCalendarHeader();

        _calBody = new Panel
        {
            Dock = DockStyle.Fill,
            BackColor = FocusTheme.Bg,
            Padding = new Padding(20, 14, 20, 14),
            Tag = ThemeRole.BgPanel,
        };
        _calendarPage.Controls.Add(_calBody);
        _calBody.BringToFront();

        _calRightCol = new Panel
        {
            Dock = DockStyle.Fill,
            BackColor = FocusTheme.Bg,
            Tag = ThemeRole.BgPanel,
        };
        _calBody.Controls.Add(_calRightCol);

        _calColSpacer = new Panel
        {
            Dock = DockStyle.Left,
            Width = 16,
            BackColor = FocusTheme.Bg,
            Tag = ThemeRole.BgPanel,
        };
        _calBody.Controls.Add(_calColSpacer);

        _calLeftCol = new Panel
        {
            Dock = DockStyle.Left,
            Width = 264,
            BackColor = FocusTheme.Bg,
            Tag = ThemeRole.BgPanel,
        };
        _calBody.Controls.Add(_calLeftCol);

        _calCard = new RoundedPanel
        {
            Location = new Point(0, 0),
            Size = new Size(264, 260),
            CornerRadius = 10,
            Role = RoundedPanelRole.Surface,
        };
        _calLeftCol.Controls.Add(_calCard);

        _monthCalendar = new MonthCalendar
        {
            MaxSelectionCount = 1,
            ShowToday = true,
            ShowTodayCircle = true,
            ShowWeekNumbers = false,
            Font = FocusTheme.Ui(9f),
        };
        _monthCalendar.DateChanged += OnMonthCalendarDateChanged;
        _calCard.Controls.Add(_monthCalendar);

        _calJumpTodayBtn = FocusTheme.SecondaryButton("Jump to today");
        _calJumpTodayBtn.Font = FocusTheme.Ui(8.75f);
        _calJumpTodayBtn.Click += (_, _) => JumpCalendarToToday();
        _calCard.Controls.Add(_calJumpTodayBtn);

        _calBoldLegend = new Label
        {
            Text = "Bold dates have scheduled tasks.",
            Font = FocusTheme.Ui(8.25f),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
            TextAlign = ContentAlignment.MiddleCenter,
            Tag = ThemeRole.MutedText,
        };
        _calCard.Controls.Add(_calBoldLegend);

        _calListCard = new RoundedPanel
        {
            Dock = DockStyle.Fill,
            CornerRadius = 8,
            Role = RoundedPanelRole.Surface,
            AutoScroll = true,
        };
        _calRightCol.Controls.Add(_calListCard);

        _calEmptyLabel = new Label
        {
            Text = "Nothing scheduled for this day.\r\nType above to add a task.",
            Size = new Size(340, 80),
            Font = FocusTheme.Ui(9.5f),
            ForeColor = FocusTheme.TextMuted,
            BackColor = FocusTheme.Surface,
            TextAlign = ContentAlignment.MiddleCenter,
            UseMnemonic = false,
            Tag = ThemeRole.MutedText,
        };
        _calListCard.Controls.Add(_calEmptyLabel);
        _calListCard.Resize += (_, _) =>
        {
            if (_destination == SidebarDestination.Calendar)
            {
                LayoutRows(_calListCard);
                PositionEmptyLabel(_calListCard, _calEmptyLabel);
            }
        };

        _calQuickSpacer = new Panel
        {
            Dock = DockStyle.Top,
            Height = 12,
            BackColor = FocusTheme.Bg,
            Tag = ThemeRole.BgPanel,
        };
        _calRightCol.Controls.Add(_calQuickSpacer);

        _calQuickBar = new QuickAddBar { Dock = DockStyle.Top };
        _calQuickBar.TaskSubmitted += (title, rule) => AddTaskFromQuickBar(title, rule, _calQuickBar);
        _calRightCol.Controls.Add(_calQuickBar);

        _calDayHeader = new Panel
        {
            Dock = DockStyle.Top,
            Height = 32,
            BackColor = FocusTheme.Bg,
            Tag = ThemeRole.BgPanel,
        };
        _calRightCol.Controls.Add(_calDayHeader);

        _calDayTitle = new Label
        {
            Text = _selectedCalendarDate.ToString("dddd, MMM d, yyyy"),
            Font = FocusTheme.Ui(10.75f, FontStyle.Bold),
            ForeColor = FocusTheme.Text,
            BackColor = Color.Transparent,
            AutoSize = true,
            Tag = ThemeRole.PrimaryText,
        };
        _calDayHeader.Controls.Add(_calDayTitle);

        _calTodayBadge = new Chip
        {
            Text = "Today",
            Selected = true,
            TabStop = false,
            Font = FocusTheme.Ui(8f, FontStyle.Bold),
        };
        _calDayHeader.Controls.Add(_calTodayBadge);

        _calDayCount = new Label
        {
            Text = "0 tasks",
            Font = FocusTheme.Ui(8.75f),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
            TextAlign = ContentAlignment.MiddleRight,
            UseMnemonic = false,
            Tag = ThemeRole.MutedText,
        };
        _calDayHeader.Controls.Add(_calDayCount);

        _calDayHeader.Resize += (_, _) => LayoutCalendarDayHeader();
        LayoutCalendarHeader();
        LayoutCalendarColumn();
    }

    private void BuildPomodoroPage()
    {
        _pomodoroPage = new Panel
        {
            Dock = DockStyle.Fill,
            BackColor = FocusTheme.Bg,
            Visible = false,
            Tag = ThemeRole.BgPanel,
        };
        _workspaceHost.Controls.Add(_pomodoroPage);

        _pomoHeader = new Panel
        {
            Dock = DockStyle.Top,
            Height = 68,
            BackColor = FocusTheme.Bg,
            Tag = ThemeRole.BgPanel,
        };
        _pomodoroPage.Controls.Add(_pomoHeader);

        _pomoHeaderDivider = new Panel
        {
            Dock = DockStyle.Bottom,
            Height = 1,
            BackColor = FocusTheme.Outline,
            Tag = ThemeRole.Hairline,
        };
        _pomoHeader.Controls.Add(_pomoHeaderDivider);

        _pomoTitle = new Label
        {
            Text = "Pomodoro",
            Font = FocusTheme.Ui(15f, FontStyle.Bold),
            ForeColor = FocusTheme.Text,
            BackColor = Color.Transparent,
            Tag = ThemeRole.PrimaryText,
        };
        _pomoHeader.Controls.Add(_pomoTitle);

        _pomoSubtitle = new Label
        {
            Text = "One thing at a time.",
            Font = FocusTheme.Ui(9f),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
            Tag = ThemeRole.MutedText,
        };
        _pomoHeader.Controls.Add(_pomoSubtitle);

        _pomoViewTodayBtn = FocusTheme.SecondaryButton("View Today");
        _pomoViewTodayBtn.Font = FocusTheme.Ui(8.75f);
        _pomoViewTodayBtn.Click += (_, _) => SelectDestination(SidebarDestination.Today);
        _pomoHeader.Controls.Add(_pomoViewTodayBtn);
        _pomoHeader.Resize += (_, _) => LayoutPomodoroHeader();

        _pomoScroll = new Panel
        {
            Dock = DockStyle.Fill,
            AutoScroll = true,
            BackColor = FocusTheme.Bg,
            Tag = ThemeRole.BgPanel,
        };
        _pomodoroPage.Controls.Add(_pomoScroll);
        _pomoScroll.BringToFront();

        _pomoInner = new Panel
        {
            BackColor = FocusTheme.Bg,
            Tag = ThemeRole.BgPanel,
        };
        _pomoScroll.Controls.Add(_pomoInner);

        // Hero timer card (single shared instance, no duplicated timer logic)
        _timerCard = new RoundedPanel
        {
            CornerRadius = 10,
            Role = RoundedPanelRole.Surface,
        };
        _pomoInner.Controls.Add(_timerCard);

        _dot = new StatusDot();
        _timerCard.Controls.Add(_dot);

        _status = new Label
        {
            Text = "READY",
            Font = FocusTheme.Ui(8.5f, FontStyle.Bold),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
        };
        _timerCard.Controls.Add(_status);

        _breakTrack = new RoundedPanel
        {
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
            FillWhenUnselected = true,
            Font = FocusTheme.Ui(8.25f),
            AccessibleName = "Session duration and mode",
        };
        _modeChip.Click += (_, _) => _modeMenu.Show(_modeChip, new Point(0, _modeChip.Height + 2));
        _timerCard.Controls.Add(_modeChip);
        _toolTip.SetToolTip(_modeChip, "Choose Pomodoro length or Stopwatch");

        _ring = new RingControl { Visible = false };
        _timerCard.Controls.Add(_ring);

        _startingHeadline = new Label
        {
            Text = "Start working in a moment.",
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
            Font = FocusTheme.Ui(8.5f),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
            Visible = false,
            Tag = ThemeRole.MutedText,
        };
        _timerCard.Controls.Add(_startingDetail);

        _controlsHost = new FlowLayoutPanel
        {
            AutoSize = true,
            AutoSizeMode = AutoSizeMode.GrowAndShrink,
            WrapContents = false,
            FlowDirection = FlowDirection.LeftToRight,
            BackColor = FocusTheme.Surface,
            Tag = ThemeRole.SurfacePanel,
        };
        _timerCard.Controls.Add(_controlsHost);

        _startButton = FocusTheme.PrimaryButton("Start");
        _startButton.Size = new Size(84, 30);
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

        _progress = new ProgressLine { FillColor = FocusTheme.Primary };
        _timerCard.Controls.Add(_progress);
        _timerCard.Resize += (_, _) => LayoutTimerCardChildren();

        // Focused-time summary card
        _pomoSummaryCard = new RoundedPanel
        {
            CornerRadius = 10,
            Role = RoundedPanelRole.Surface,
        };
        _pomoInner.Controls.Add(_pomoSummaryCard);

        _pomoFocusedCap = new Label
        {
            Text = "TODAY'S FOCUS",
            Font = FocusTheme.Ui(8f, FontStyle.Bold),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
            Tag = ThemeRole.MutedText,
        };
        _pomoSummaryCard.Controls.Add(_pomoFocusedCap);

        _pomoFocusedVal = new Label
        {
            Text = "0m",
            Font = FocusTheme.Mono(16f, FontStyle.Bold),
            ForeColor = FocusTheme.Text,
            BackColor = Color.Transparent,
            Tag = ThemeRole.PrimaryText,
        };
        _pomoSummaryCard.Controls.Add(_pomoFocusedVal);

        _pomoSumDiv1 = new Panel { BackColor = FocusTheme.Outline, Tag = ThemeRole.Hairline };
        _pomoSummaryCard.Controls.Add(_pomoSumDiv1);

        _pomoSessionsCap = new Label
        {
            Text = "SESSIONS LOGGED",
            Font = FocusTheme.Ui(8f, FontStyle.Bold),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
            Tag = ThemeRole.MutedText,
        };
        _pomoSummaryCard.Controls.Add(_pomoSessionsCap);

        _pomoSessionsVal = new Label
        {
            Text = "0",
            Font = FocusTheme.Mono(16f, FontStyle.Bold),
            ForeColor = FocusTheme.Text,
            BackColor = Color.Transparent,
            Tag = ThemeRole.PrimaryText,
        };
        _pomoSummaryCard.Controls.Add(_pomoSessionsVal);

        _pomoSumDiv2 = new Panel { BackColor = FocusTheme.Outline, Tag = ThemeRole.Hairline };
        _pomoSummaryCard.Controls.Add(_pomoSumDiv2);

        _pomoConfigCap = new Label
        {
            Text = "SESSION & BREAKS",
            Font = FocusTheme.Ui(8f, FontStyle.Bold),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
            Tag = ThemeRole.MutedText,
        };
        _pomoSummaryCard.Controls.Add(_pomoConfigCap);

        _pomoConfigVal = new Label
        {
            Text = "25m Pomodoro · 5m breaks",
            Font = FocusTheme.Ui(9.5f, FontStyle.Bold),
            ForeColor = FocusTheme.Text,
            BackColor = Color.Transparent,
            AutoEllipsis = true,
            Tag = ThemeRole.PrimaryText,
        };
        _pomoSummaryCard.Controls.Add(_pomoConfigVal);

        // Up Next task picker card
        _pomoUpNextTitle = new Label
        {
            Text = "CHOOSE A TASK TO FOCUS ON",
            Font = FocusTheme.Ui(8f, FontStyle.Bold),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
            Tag = ThemeRole.MutedText,
        };
        _pomoInner.Controls.Add(_pomoUpNextTitle);

        _pomoUpNextCard = new RoundedPanel
        {
            CornerRadius = 8,
            Role = RoundedPanelRole.Surface,
        };
        _pomoInner.Controls.Add(_pomoUpNextCard);

        _pomoEmptyLabel = new Label
        {
            Text = "No open tasks in Today or Inbox.\r\nPress Start above for an ad-hoc focus session.",
            Size = new Size(360, 64),
            Font = FocusTheme.Ui(9f),
            ForeColor = FocusTheme.TextMuted,
            BackColor = FocusTheme.Surface,
            TextAlign = ContentAlignment.MiddleCenter,
            Tag = ThemeRole.MutedText,
        };
        _pomoUpNextCard.Controls.Add(_pomoEmptyLabel);

        _pomoScroll.Resize += (_, _) => LayoutPomodoroContent();
        LayoutPomodoroHeader();
        LayoutPomodoroContent();
    }

    private void BuildSettingsPage()
    {
        _settingsPage = new SettingsPanel
        {
            Dock = DockStyle.Fill,
            Visible = false,
        };
        _settingsPage.SyncSettingsApplied += syncSucceeded =>
        {
            LoadSyncSettings();
            if (syncSucceeded)
            {
                _lastSyncAt = DateTime.Now;
                _syncState = SyncState.Synced;
            }
            else if (IsSyncConfigured)
            {
                _syncState = SyncState.NotSynced;
            }
            else
            {
                _lastSyncAt = null;
                _syncState = SyncState.LocalOnly;
            }
            RefreshTasks();
            UpdateSyncUi();
            UpdateTimerUi();
        };
        _workspaceHost.Controls.Add(_settingsPage);
    }

    // MARK: - In-window Task Detail View (preserves sidebar)

    private void BuildDetailPanel()
    {
        _detailPanel = new Panel
        {
            Dock = DockStyle.Fill,
            BackColor = FocusTheme.Bg,
            Visible = false,
            AutoScroll = true,
            Tag = ThemeRole.BgPanel,
        };
        _workspaceHost.Controls.Add(_detailPanel);

        _detailInner = new Panel
        {
            BackColor = FocusTheme.Bg,
            Tag = ThemeRole.BgPanel,
        };
        _detailPanel.Controls.Add(_detailInner);

        _detailTopBar = new Panel { BackColor = FocusTheme.Bg, Tag = ThemeRole.BgPanel };
        _detailInner.Controls.Add(_detailTopBar);

        _detailBackBtn = FocusTheme.SecondaryButton("← Back");
        _detailBackBtn.Click += (_, _) => CloseSubview();
        _detailTopBar.Controls.Add(_detailBackBtn);

        _detailHeading = new Label
        {
            Text = "Task detail",
            Font = FocusTheme.Ui(12f, FontStyle.Bold),
            ForeColor = FocusTheme.Text,
            BackColor = Color.Transparent,
            Tag = ThemeRole.PrimaryText,
        };
        _detailTopBar.Controls.Add(_detailHeading);

        _detailScheduleBtn = FocusTheme.SecondaryButton("Schedule…");
        _detailScheduleBtn.Click += (_, _) => OpenScheduleEditor();
        _detailTopBar.Controls.Add(_detailScheduleBtn);

        _detailDeleteBtn = FocusTheme.SecondaryButton("Delete");
        _detailDeleteBtn.Role = ButtonRole.Destructive;
        _detailDeleteBtn.Click += (_, _) =>
        {
            if (_detailTaskId == null) return;
            var task = _core.ListTasks().FirstOrDefault(t => t.Id == _detailTaskId);
            if (task != null) DeleteTask(task, fromDetail: true);
        };
        _detailTopBar.Controls.Add(_detailDeleteBtn);

        _detailCompleteBtn = FocusTheme.SecondaryButton("Complete");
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
        _detailTopBar.Controls.Add(_detailCompleteBtn);

        _detailFocusBox = new RoundedPanel
        {
            CornerRadius = 10,
            Role = RoundedPanelRole.Surface,
        };
        _detailInner.Controls.Add(_detailFocusBox);

        _detailFocusCap = new Label
        {
            Text = "POMODORO LENGTH",
            Font = FocusTheme.Ui(8f, FontStyle.Bold),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
            Tag = ThemeRole.MutedText,
        };
        _detailFocusBox.Controls.Add(_detailFocusCap);

        _detailLogged = new Label
        {
            Text = "",
            Font = FocusTheme.Ui(8.25f),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
            TextAlign = ContentAlignment.MiddleRight,
            Tag = ThemeRole.MutedText,
        };
        _detailFocusBox.Controls.Add(_detailLogged);

        _detailDurChips = new Chip[_pomodoroDurations.Length];
        for (int i = 0; i < _pomodoroDurations.Length; i++)
        {
            int sec = _pomodoroDurations[i];
            var chip = new Chip
            {
                Text = $"{sec / 60}m",
                CornerRadius = 6,
            };
            chip.Click += (_, _) =>
            {
                _detailDurationSec = sec;
                if (_detailTaskId != null)
                {
                    SystemIntegration.SetTaskDurationSec(_detailTaskId, sec);
                    var current = _core.ListTasks().FirstOrDefault(t => t.Id == _detailTaskId);
                    if (current != null)
                    {
                        _core.SetTaskSchedule(
                            current.Id,
                            current.ScheduledDate,
                            current.ScheduledTimeMin,
                            Math.Max(1, sec / 60));
                    }
                    RefreshTasks();
                }
                UpdateDetailChips();
            };
            _detailFocusBox.Controls.Add(chip);
            _detailDurChips[i] = chip;
        }

        _detailStartBtn = FocusTheme.PrimaryButton("Start 25m focus");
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
        _detailFocusBox.Controls.Add(_detailStartBtn);

        _detailFieldsBox = new RoundedPanel
        {
            CornerRadius = 10,
            Role = RoundedPanelRole.Surface,
        };
        _detailInner.Controls.Add(_detailFieldsBox);

        _detailTitleCap = new Label
        {
            Text = "Title",
            Font = FocusTheme.Ui(8.5f),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
            Tag = ThemeRole.MutedText,
        };
        _detailFieldsBox.Controls.Add(_detailTitleCap);

        _detailTitle = new TextBox
        {
            BorderStyle = BorderStyle.Fixed3D,
            BackColor = FocusTheme.Surface,
            ForeColor = FocusTheme.Text,
            Font = FocusTheme.Ui(10f),
        };
        _detailFieldsBox.Controls.Add(_detailTitle);

        _detailRepeatCap = new Label
        {
            Text = "Repeat",
            Font = FocusTheme.Ui(8.5f),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
            Tag = ThemeRole.MutedText,
        };
        _detailFieldsBox.Controls.Add(_detailRepeatCap);

        _detailRepeatChips = new Chip[_repeatRules.Length];
        for (int i = 0; i < _repeatRules.Length; i++)
        {
            string rule = _repeatRules[i];
            var chip = new Chip
            {
                Text = rule == "none" ? "No repeat" : QuickAddBar.RepeatLabel(rule),
                CornerRadius = 5,
            };
            chip.Click += (_, _) =>
            {
                _detailRepeatRule = rule;
                UpdateDetailChips();
            };
            _detailFieldsBox.Controls.Add(chip);
            _detailRepeatChips[i] = chip;
        }

        _detailNotesCap = new Label
        {
            Text = "Notes",
            Font = FocusTheme.Ui(8.5f),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
            Tag = ThemeRole.MutedText,
        };
        _detailFieldsBox.Controls.Add(_detailNotesCap);

        _detailNotes = new TextBox
        {
            Multiline = true,
            ScrollBars = ScrollBars.Vertical,
            BorderStyle = BorderStyle.Fixed3D,
            BackColor = FocusTheme.Surface,
            ForeColor = FocusTheme.Text,
            Font = FocusTheme.Ui(9.5f),
        };
        _detailFieldsBox.Controls.Add(_detailNotes);

        _detailSaveBtn = FocusTheme.PrimaryButton("Save changes");
        _detailSaveBtn.Click += (_, _) => SaveDetailTask(silent: false);
        _detailFieldsBox.Controls.Add(_detailSaveBtn);

        _detailSubtasksBox = new RoundedPanel
        {
            CornerRadius = 10,
            Role = RoundedPanelRole.Surface,
        };
        _detailInner.Controls.Add(_detailSubtasksBox);

        _detailSubtasksCap = new Label
        {
            Text = "SUBTASKS",
            Font = FocusTheme.Ui(8f, FontStyle.Bold),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
            Tag = ThemeRole.MutedText,
        };
        _detailSubtasksBox.Controls.Add(_detailSubtasksCap);

        _subtaskListHost = new FlowLayoutPanel
        {
            FlowDirection = FlowDirection.TopDown,
            WrapContents = false,
            AutoScroll = true,
            BackColor = FocusTheme.Surface,
            Tag = ThemeRole.SurfacePanel,
        };
        _detailSubtasksBox.Controls.Add(_subtaskListHost);

        _subtaskInput = new TextBox
        {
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
        _detailSubtasksBox.Controls.Add(_subtaskInput);

        _addSubtaskBtn = FocusTheme.SecondaryButton("Add");
        _addSubtaskBtn.Click += (_, _) => AddDetailSubtask();
        _detailSubtasksBox.Controls.Add(_addSubtaskBtn);

        _detailPanel.Resize += (_, _) => LayoutDetailPanel();
        LayoutDetailPanel();
    }

    // MARK: - Responsive & DPI-aware Layout Helpers

    private void LayoutAll()
    {
        LayoutSidebar();
        LayoutFooterBar();
        LayoutTasksHeader();
        LayoutCalendarHeader();
        LayoutCalendarColumn();
        LayoutPomodoroHeader();
        LayoutPomodoroContent();
        LayoutDetailPanel();
        _settingsPage.LayoutContent();
        _tasksSearchBox.LayoutChildren();
        _calSearchBox.LayoutChildren();
        _tasksQuickBar.LayoutChildren();
        _calQuickBar.LayoutChildren();
    }

    private void LayoutSidebar()
    {
        int sidebarW = S(_sidebarCollapsed ? 68 : 228);
        if (_sidebar.Width != sidebarW) _sidebar.Width = sidebarW;

        int contentW = Math.Max(S(40), _sidebar.ClientSize.Width - 1);
        _sidebarTop.Height = S(_sidebarCollapsed ? 76 : 62);

        int btnSize = S(28);
        _collapseBtn.Collapsed = _sidebarCollapsed;
        if (_sidebarCollapsed)
        {
            _collapseBtn.SetBounds((contentW - btnSize) / 2, S(10), btnSize, btnSize);
            int markSize = S(24);
            _brandMark.SetBounds((contentW - markSize) / 2, _collapseBtn.Bottom + S(8), markSize, markSize);
            _brandTitle.Visible = false;
            _brandBadge.Visible = false;
            _toolTip.SetToolTip(_collapseBtn, "Expand sidebar (Ctrl+B)");
        }
        else
        {
            int padX = S(14);
            int markSize = S(24);
            _collapseBtn.SetBounds(contentW - padX - btnSize, S(15), btnSize, btnSize);
            _brandMark.SetBounds(padX, S(17), markSize, markSize);

            int titleLeft = _brandMark.Right + S(8);
            int titleW = Math.Max(S(40), _collapseBtn.Left - titleLeft - S(8));
            _brandTitle.Visible = true;
            _brandTitle.SetBounds(titleLeft, S(18), titleW, S(24));

            _brandBadge.Visible = false;
            _toolTip.SetToolTip(_collapseBtn, "Collapse sidebar (Ctrl+B)");
        }

        int navPadX = S(12);
        int navH = S(38);
        int navGap = S(4);
        int navY = S(8);
        int navW = Math.Max(S(40), contentW - navPadX * 2);
        SidebarDestination[] order =
        {
            SidebarDestination.Today,
            SidebarDestination.Inbox,
            SidebarDestination.Calendar,
            SidebarDestination.Pomodoro,
            SidebarDestination.Settings,
        };
        foreach (var dest in order)
        {
            var btn = _navButtons[dest];
            btn.Collapsed = _sidebarCollapsed;
            btn.SetBounds(navPadX, navY, navW, navH);
            navY += navH + navGap;
        }

        int bottomPadX = S(_sidebarCollapsed ? 10 : 12);
        int bottomW = Math.Max(S(40), contentW - bottomPadX * 2);
        int cardH = S(_sidebarCollapsed ? 42 : 56);
        int syncH = S(26);
        int bottomPadBottom = S(10);
        int bottomGap = S(6);
        _sidebarBottom.Height = cardH + syncH + bottomGap + bottomPadBottom + S(4);
        _sidebarTimerCard.Collapsed = _sidebarCollapsed;
        _sidebarSyncBtn.Collapsed = _sidebarCollapsed;
        _sidebarTimerCard.SetBounds(bottomPadX, S(4), bottomW, cardH);
        _sidebarSyncBtn.SetBounds(bottomPadX, _sidebarTimerCard.Bottom + bottomGap, bottomW, syncH);
    }

    private void LayoutFooterBar()
    {
        _footerBar.Height = S(32);
        int padX = S(20);
        int hintW = S(200);
        int y = S(6);
        int h = S(20);
        _hint.SetBounds(_footerBar.ClientSize.Width - padX - hintW, y, hintW, h);
        _footer.SetBounds(padX, y, Math.Max(S(120), _hint.Left - padX - S(12)), h);
    }

    private void LayoutTasksHeader()
    {
        _tasksHeader.Height = S(74);
        int padX = S(28);
        int w = _tasksHeader.ClientSize.Width;

        int focusW = S(112);
        int focusH = S(32);
        int compW = S(118);
        int compH = S(30);
        int searchW = Math.Clamp(w / 4, S(170), S(240));
        int searchH = S(32);
        int gap = S(8);
        int ctrlY = S(21);

        _tasksFocusBtn.SetBounds(w - padX - focusW, ctrlY, focusW, focusH);
        _showCompletedChip.SetBounds(_tasksFocusBtn.Left - compW - gap, ctrlY + S(1), compW, compH);
        _tasksSearchBox.SetBounds(_showCompletedChip.Left - searchW - gap, ctrlY, searchW, searchH);
        _tasksSearchBox.LayoutChildren();

        int leftAvail = Math.Max(S(140), _tasksSearchBox.Left - padX - S(12));
        _tasksTitle.SetBounds(padX, S(9), leftAvail, S(32));
        int subDesired = _tasksSubtitle.PreferredWidth + S(4);
        int subW = Math.Clamp(subDesired, Math.Min(leftAvail, S(60)), Math.Max(S(60), leftAvail - S(110)));
        _tasksSubtitle.SetBounds(padX, S(44), subW, S(18));
        int countLeft = padX + subW + S(8);
        int countW = Math.Max(0, padX + leftAvail - countLeft);
        _openCount.SetBounds(countLeft, S(44), countW, S(18));

        _tasksBody.Padding = new Padding(S(28), S(16), S(28), S(16));
        _tasksQuickBar.Height = S(46);
        _tasksQuickSpacer.Height = S(14);
    }

    private void LayoutCalendarHeader()
    {
        _calHeader.Height = S(68);
        int padX = S(20);
        int w = _calHeader.ClientSize.Width;

        int focusW = S(108);
        int focusH = S(30);
        int todayW = S(72);
        int todayH = S(30);
        int searchW = Math.Clamp(w / 4, S(170), S(240));
        int searchH = S(30);
        int gap = S(8);
        int ctrlY = S(19);

        _calFocusBtn.SetBounds(w - padX - focusW, ctrlY, focusW, focusH);
        _calTodayBtn.SetBounds(_calFocusBtn.Left - todayW - gap, ctrlY, todayW, todayH);
        _calSearchBox.SetBounds(_calTodayBtn.Left - searchW - gap, ctrlY, searchW, searchH);
        _calSearchBox.LayoutChildren();

        int leftAvail = Math.Max(S(140), _calSearchBox.Left - padX - S(12));
        _calTitle.SetBounds(padX, S(10), leftAvail, S(28));
        _calMonthSubtitle.SetBounds(padX, S(40), leftAvail, S(18));

        _calBody.Padding = new Padding(S(20), S(14), S(20), S(14));
        _calColSpacer.Width = S(16);
        _calQuickBar.Height = S(42);
        _calQuickSpacer.Height = S(12);
    }

    private void LayoutCalendarColumn()
    {
        Size calSize = _monthCalendar.PreferredSize;
        int pad = S(14);
        int cardW = Math.Max(S(250), calSize.Width + pad * 2);
        _calLeftCol.Width = cardW;
        _monthCalendar.Location = new Point(Math.Max(pad, (cardW - calSize.Width) / 2), pad);
        _calJumpTodayBtn.SetBounds(pad, _monthCalendar.Bottom + S(10), cardW - pad * 2, S(28));
        _calBoldLegend.SetBounds(pad, _calJumpTodayBtn.Bottom + S(8), cardW - pad * 2, S(18));
        _calCard.SetBounds(0, 0, cardW, _calBoldLegend.Bottom + pad);
        LayoutCalendarDayHeader();
    }

    private void LayoutCalendarDayHeader()
    {
        _calDayHeader.Height = S(34);
        int w = _calDayHeader.ClientSize.Width;
        int countW = Math.Clamp(w / 3, S(120), S(220));
        _calDayCount.SetBounds(w - countW, S(4), countW, S(22));
        _calDayTitle.Location = new Point(0, S(3));

        int badgeW = S(48);
        int badgeH = S(20);
        int maxTitleW = Math.Max(S(120), _calDayCount.Left - (_calTodayBadge.Visible ? badgeW + S(16) : S(8)));
        if (_calDayTitle.PreferredWidth > maxTitleW)
        {
            _calDayTitle.AutoSize = false;
            _calDayTitle.Size = new Size(maxTitleW, S(24));
        }
        else
        {
            _calDayTitle.AutoSize = true;
        }
        _calTodayBadge.SetBounds(_calDayTitle.Right + S(8), S(5), badgeW, badgeH);
    }

    private void LayoutPomodoroHeader()
    {
        _pomoHeader.Height = S(68);
        int padX = S(22);
        int w = _pomoHeader.ClientSize.Width;
        int btnW = S(104);
        int btnH = S(30);
        _pomoViewTodayBtn.SetBounds(w - padX - btnW, S(19), btnW, btnH);
        int leftAvail = Math.Max(S(160), _pomoViewTodayBtn.Left - padX - S(12));
        _pomoTitle.SetBounds(padX, S(10), leftAvail, S(28));
        _pomoSubtitle.SetBounds(padX, S(40), leftAvail, S(18));
    }

    private void LayoutPomodoroContent()
    {
        int padX = S(22);
        int availW = Math.Max(S(480), _pomoScroll.ClientSize.Width);
        int colW = Math.Min(S(640), availW - padX * 2);
        int colX = Math.Max(padX, (availW - colW) / 2);

        _timerCard.SetBounds(0, 0, colW, S(184));
        LayoutTimerCardChildren();

        int sumY = _timerCard.Bottom + S(14);
        int sumH = S(78);
        _pomoSummaryCard.SetBounds(0, sumY, colW, sumH);

        int sumPad = S(16);
        int col3W = (colW - sumPad * 2 - S(24)) / 3;
        _pomoFocusedCap.SetBounds(sumPad, S(14), col3W, S(16));
        _pomoFocusedVal.SetBounds(sumPad, S(34), col3W, S(28));

        int div1X = sumPad + col3W + S(6);
        _pomoSumDiv1.SetBounds(div1X, S(16), 1, sumH - S(32));

        int col2X = div1X + S(12);
        _pomoSessionsCap.SetBounds(col2X, S(14), col3W, S(16));
        _pomoSessionsVal.SetBounds(col2X, S(34), col3W, S(28));

        int div2X = col2X + col3W + S(6);
        _pomoSumDiv2.SetBounds(div2X, S(16), 1, sumH - S(32));

        int col3X = div2X + S(12);
        int col3Avail = Math.Max(S(110), colW - col3X - sumPad);
        _pomoConfigCap.SetBounds(col3X, S(14), col3Avail, S(16));
        _pomoConfigVal.SetBounds(col3X, S(38), col3Avail, S(24));

        int upTitleY = _pomoSummaryCard.Bottom + S(18);
        _pomoUpNextTitle.SetBounds(0, upTitleY, colW, S(18));

        int upCardY = _pomoUpNextTitle.Bottom + S(8);
        int rowH = _rows.Count > 0 ? _rows[0].PreferredRowHeight : S(52);
        int upCardH = _destination == SidebarDestination.Pomodoro && _rows.Count > 0
            ? _rows.Count * rowH
            : S(84);
        _pomoUpNextCard.SetBounds(0, upCardY, colW, upCardH);

        if (_destination == SidebarDestination.Pomodoro)
        {
            LayoutRows(_pomoUpNextCard);
            PositionEmptyLabel(_pomoUpNextCard, _pomoEmptyLabel);
        }

        _pomoInner.SetBounds(colX, S(20), colW, _pomoUpNextCard.Bottom + S(20));
    }

    private void LayoutTimerCardChildren()
    {
        int w = _timerCard.ClientSize.Width;
        int pad = S(16);
        int dotSize = S(7);
        _dot.SetBounds(pad, S(17), dotSize, dotSize);
        _status.SetBounds(pad + dotSize + S(6), S(11), S(220), S(20));

        int trackW = S(112);
        int trackH = S(26);
        _breakTrack.SetBounds(w - pad - trackW, S(8), trackW, trackH);
        int chipW = S(34);
        int chipH = S(22);
        for (int i = 0; i < _breakChips.Length; i++)
        {
            _breakChips[i].SetBounds(S(2) + i * S(36), S(2), chipW, chipH);
        }

        _active.SetBounds(pad, S(36), Math.Max(S(120), w - pad * 2), S(22));
        _clock.SetBounds(pad, S(58), S(220), S(56));
        _modeChip.SetBounds(pad, S(116), S(132), S(24));

        int ringSize = S(52);
        _ring.SetBounds(pad, S(60), ringSize, ringSize);
        _startingHeadline.SetBounds(pad + ringSize + S(12), S(60), S(280), S(22));
        _startingDetail.SetBounds(pad + ringSize + S(12), S(82), S(280), S(34));

        _startButton.Size = new Size(S(84), S(30));
        _pauseButton.Size = new Size(S(70), S(30));
        _resetButton.Size = new Size(S(64), S(30));
        _stopButton.Size = new Size(S(60), S(30));
        _controlsHost.PerformLayout();
        _controlsHost.Location = new Point(w - _controlsHost.Width - pad, S(84));

        _progress.SetBounds(pad, S(156), Math.Max(S(60), w - pad * 2), Math.Max(3, S(3)));
    }

    private void LayoutDetailPanel()
    {
        int padX = S(22);
        int availW = Math.Max(S(500), _detailPanel.ClientSize.Width);
        int colW = Math.Min(S(720), availW - padX * 2);
        int colX = Math.Max(padX, (availW - colW) / 2);

        _detailTopBar.SetBounds(0, 0, colW, S(38));
        _detailBackBtn.SetBounds(0, S(4), S(78), S(30));
        _detailHeading.SetBounds(_detailBackBtn.Right + S(12), S(7), S(180), S(24));
        _detailDeleteBtn.SetBounds(colW - S(78), S(4), S(78), S(30));
        _detailCompleteBtn.SetBounds(_detailDeleteBtn.Left - S(92), S(4), S(84), S(30));
        _detailScheduleBtn.SetBounds(_detailCompleteBtn.Left - S(104), S(4), S(96), S(30));

        int cardPad = S(16);
        int innerW = colW - cardPad * 2;

        // Focus box
        _detailFocusBox.SetBounds(0, _detailTopBar.Bottom + S(10), colW, S(94));
        _detailFocusCap.SetBounds(cardPad, S(12), S(160), S(16));
        _detailLogged.SetBounds(colW - cardPad - S(180), S(12), S(180), S(16));
        for (int i = 0; i < _detailDurChips.Length; i++)
        {
            _detailDurChips[i].SetBounds(cardPad + i * S(56), S(38), S(50), S(28));
        }
        _detailStartBtn.SetBounds(colW - cardPad - S(154), S(36), S(154), S(32));

        // Fields box
        _detailFieldsBox.SetBounds(0, _detailFocusBox.Bottom + S(12), colW, S(278));
        _detailTitleCap.SetBounds(cardPad, S(12), S(200), S(18));
        _detailTitle.SetBounds(cardPad, S(32), innerW, S(26));
        _detailRepeatCap.SetBounds(cardPad, S(68), S(120), S(18));
        for (int i = 0; i < _detailRepeatChips.Length; i++)
        {
            _detailRepeatChips[i].SetBounds(cardPad + i * S(88), S(88), S(82), S(24));
        }
        _detailNotesCap.SetBounds(cardPad, S(122), S(200), S(18));
        _detailNotes.SetBounds(cardPad, S(142), innerW, S(84));
        _detailSaveBtn.SetBounds(colW - cardPad - S(124), S(234), S(124), S(30));

        // Subtasks box
        _detailSubtasksBox.SetBounds(0, _detailFieldsBox.Bottom + S(12), colW, S(224));
        _detailSubtasksCap.SetBounds(cardPad, S(12), S(200), S(16));
        _subtaskListHost.SetBounds(cardPad - S(2), S(34), innerW + S(4), S(136));
        _addSubtaskBtn.SetBounds(colW - cardPad - S(68), S(178), S(68), S(28));
        _subtaskInput.SetBounds(cardPad, S(180), Math.Max(S(120), _addSubtaskBtn.Left - cardPad - S(8)), S(24));

        _detailInner.SetBounds(colX, S(16), colW, _detailSubtasksBox.Bottom + S(20));
    }

    // MARK: - Navigation & Sidebar State

    private void SelectDestination(SidebarDestination next)
    {
        if (_detailPanel.Visible)
        {
            _detailPanel.Visible = false;
            _detailTaskId = null;
        }

        _destination = next;
        _tasksPage.Visible = next is SidebarDestination.Today or SidebarDestination.Inbox;
        _calendarPage.Visible = next == SidebarDestination.Calendar;
        _pomodoroPage.Visible = next == SidebarDestination.Pomodoro;
        _settingsPage.Visible = next == SidebarDestination.Settings;

        UpdateSidebarSelection();

        if (next is SidebarDestination.Today or SidebarDestination.Inbox)
        {
            _tasksSearchBox.Query = _searchText;
            _tasksQuickBar.Placeholder = next == SidebarDestination.Inbox
                ? "Add a task to Inbox…"
                : "What do you want to focus on?";
            _showCompletedChip.Visible = true;
            LayoutTasksHeader();
        }
        else if (next == SidebarDestination.Calendar)
        {
            _calSearchBox.Query = _searchText;
            SyncMonthCalendarSelection();
            LayoutCalendarHeader();
            LayoutCalendarColumn();
        }
        else if (next == SidebarDestination.Pomodoro)
        {
            LayoutPomodoroHeader();
            LayoutPomodoroContent();
        }
        else if (next == SidebarDestination.Settings)
        {
            _settingsPage.LayoutContent();
        }

        RefreshTasks(force: true);
        UpdateTimerUi();
    }

    private void UpdateSidebarSelection()
    {
        foreach (var (dest, btn) in _navButtons)
        {
            btn.Selected = dest == _destination;
        }
    }

    private void ToggleSidebarCollapsed()
    {
        _sidebarCollapsed = !_sidebarCollapsed;
        SystemIntegration.SetSidebarCollapsed(_sidebarCollapsed);
        LayoutSidebar();
    }

    private void OnSearchQueryChanged(string query)
    {
        if (_searchText == query) return;
        _searchText = query;
        if (_tasksSearchBox.Query != query) _tasksSearchBox.Query = query;
        if (_calSearchBox.Query != query) _calSearchBox.Query = query;
        RefreshTasks();
    }

    private void FocusSearchBox()
    {
        if (_detailPanel.Visible) CloseSubview();
        if (_destination is SidebarDestination.Pomodoro or SidebarDestination.Settings)
        {
            SelectDestination(SidebarDestination.Today);
        }
        if (_destination == SidebarDestination.Calendar) _calSearchBox.FocusInput();
        else _tasksSearchBox.FocusInput();
    }

    private void FocusQuickAdd()
    {
        if (_detailPanel.Visible) CloseSubview();
        if (_destination is SidebarDestination.Pomodoro or SidebarDestination.Settings)
        {
            SelectDestination(SidebarDestination.Today);
        }
        if (_destination == SidebarDestination.Calendar) _calQuickBar.FocusInput(selectAll: true);
        else _tasksQuickBar.FocusInput(selectAll: true);
    }

    private void OnHeaderFocusButtonClick()
    {
        var st = _core.State();
        if (!st.IsIdle)
        {
            SelectDestination(SidebarDestination.Pomodoro);
            return;
        }

        var candidate = _rows.Select(r => r.Task).FirstOrDefault(t => !t.Done);
        if (!string.IsNullOrEmpty(_selectedTaskId))
        {
            candidate = _rows.Select(r => r.Task).FirstOrDefault(t => t.Id == _selectedTaskId && !t.Done) ?? candidate;
        }
        if (candidate != null)
        {
            StartTask(candidate);
        }
        else
        {
            SelectDestination(SidebarDestination.Pomodoro);
        }
    }

    // MARK: - Detail Subview

    private void OpenDetailView(string taskId)
    {
        var all = _core.ListTasks();
        var task = all.FirstOrDefault(t => t.Id == taskId);
        if (task == null) return;
        _detailTaskId = taskId;
        _detailTitle.Text = task.Title;
        _detailNotes.Text = task.Notes;
        _detailRepeatRule = task.RepeatRule;
        _detailDurationSec = task.DurationMin is int durationMin && durationMin > 0
            ? durationMin * 60
            : SystemIntegration.GetTaskDurationSec(task.Id, _core.PreferredDurationSec);
        _detailCompleteBtn.Visible = !task.Done;

        int loggedMin = _core.TaskLoggedSeconds(task.Id) / 60;
        _detailLogged.Text = loggedMin > 0 ? $"{loggedMin}m logged" : "No time logged yet";

        UpdateDetailChips();
        RebuildDetailSubtasks(all, task.Id);
        _detailPanel.Visible = true;
        _detailPanel.BringToFront();
        LayoutDetailPanel();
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

    private void OpenScheduleEditor()
    {
        if (_detailTaskId == null) return;
        var task = _core.ListTasks().FirstOrDefault(t => t.Id == _detailTaskId);
        if (task == null) return;
        using var dialog = new TaskScheduleForm(task);
        if (dialog.ShowDialog(this) == DialogResult.OK)
        {
            RefreshTasks(force: true);
            OpenDetailView(task.Id);
            if (IsSyncConfigured) _ = SyncNow(fullSync: true);
        }
    }

    private void CheckTaskReminders()
    {
        if (_reminderForm is { Visible: true }) return;
        var now = DateTime.Now;
        foreach (var task in _core.ListTasks())
        {
            if (!TaskReminderClock.IsDue(task, now, out var fireAt)) continue;
            string key = $"{task.Id}|{fireAt:O}";
            if (_firedReminders.Contains(key)) continue;
            if (_firedReminders.Count > 500) _firedReminders.Clear();
            _firedReminders.Add(key);

            var reminder = new ReminderForm(task, () =>
            {
                RefreshTasks(force: true);
                if (_detailPanel.Visible && _detailTaskId == task.Id)
                {
                    OpenDetailView(task.Id);
                }
            });
            _reminderForm = reminder;
            reminder.FormClosed += (_, _) =>
            {
                if (ReferenceEquals(_reminderForm, reminder)) _reminderForm = null;
            };
            reminder.Show();
            break;
        }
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
                Size = new Size(S(300), S(24)),
                Font = FocusTheme.Ui(8.75f),
                ForeColor = FocusTheme.TextMuted,
                Tag = ThemeRole.MutedText,
            });
            return;
        }

        int rowW = Math.Max(S(200), _subtaskListHost.ClientSize.Width - S(22));
        int rowH = S(28);
        foreach (var child in children)
        {
            var row = new Panel
            {
                Size = new Size(rowW, rowH),
                BackColor = FocusTheme.Surface,
                Tag = ThemeRole.SurfacePanel,
            };
            var cb = new CheckBox
            {
                Checked = child.Done,
                Text = child.Title,
                Location = new Point(S(2), S(3)),
                Size = new Size(row.Width - S(40), S(22)),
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
                Location = new Point(row.Width - S(28), S(3)),
                Size = new Size(S(24), S(22)),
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

    private void CloseSubview()
    {
        if (!_detailPanel.Visible) return;
        _detailPanel.Visible = false;
        _detailTaskId = null;
        RefreshTasks();
        UpdateTimerUi();
    }

    // MARK: - Tasks & Filtering

    private static bool TryParseScheduledDate(string? scheduledDate, out DateTime date)
    {
        date = default;
        if (string.IsNullOrWhiteSpace(scheduledDate)) return false;
        return DateTime.TryParseExact(
                   scheduledDate.Trim(),
                   "yyyy-MM-dd",
                   CultureInfo.InvariantCulture,
                   DateTimeStyles.None,
                   out date)
               || DateTime.TryParse(
                   scheduledDate,
                   CultureInfo.InvariantCulture,
                   DateTimeStyles.AllowWhiteSpaces,
                   out date);
    }

    private static bool IsTodayOrOverdue(TaskItem task, DateTime today) =>
        TryParseScheduledDate(task.ScheduledDate, out var day) && day.Date <= today;

    private static bool IsOverdue(TaskItem task, DateTime today) =>
        TryParseScheduledDate(task.ScheduledDate, out var day) && day.Date < today;

    private static bool IsInbox(TaskItem task) =>
        string.IsNullOrWhiteSpace(task.ScheduledDate);

    private static bool MatchesSearch(TaskItem task, string query)
    {
        if (query.Length == 0) return true;
        return task.Title.Contains(query, StringComparison.OrdinalIgnoreCase)
               || (!string.IsNullOrEmpty(task.Notes) && task.Notes.Contains(query, StringComparison.OrdinalIgnoreCase));
    }

    private void OnMonthCalendarDateChanged(object? sender, DateRangeEventArgs e)
    {
        if (_suppressCalendarEvents) return;
        DateTime next = e.Start.Date;
        if (next != _selectedCalendarDate)
        {
            _selectedCalendarDate = next;
            RefreshTasks();
        }
    }

    private void SyncMonthCalendarSelection()
    {
        _suppressCalendarEvents = true;
        try
        {
            if (_monthCalendar.SelectionStart.Date != _selectedCalendarDate.Date ||
                _monthCalendar.SelectionEnd.Date != _selectedCalendarDate.Date)
            {
                _monthCalendar.SetDate(_selectedCalendarDate.Date);
            }
        }
        finally
        {
            _suppressCalendarEvents = false;
        }
    }

    private void JumpCalendarToToday()
    {
        _selectedCalendarDate = DateTime.Today;
        SyncMonthCalendarSelection();
        RefreshTasks();
    }

    private string? GetQuickAddScheduledDate() => _destination switch
    {
        SidebarDestination.Today => CoreService.Today(),
        SidebarDestination.Pomodoro => CoreService.Today(),
        SidebarDestination.Inbox => null,
        SidebarDestination.Calendar => _selectedCalendarDate.ToString("yyyy-MM-dd", CultureInfo.InvariantCulture),
        _ => CoreService.Today(),
    };

    private void RefreshTasks(bool force = false)
    {
        var all = _core.ListTasks();
        var topLevel = all.Where(t => string.IsNullOrEmpty(t.ParentId)).ToList();
        var subtaskLookup = all
            .Where(t => !string.IsNullOrEmpty(t.ParentId))
            .GroupBy(t => t.ParentId!)
            .ToDictionary(g => g.Key, g => (Done: g.Count(x => x.Done), Total: g.Count()));

        var today = DateTime.Today;
        string query = _searchText.Trim();

        // Sidebar open counts (always reflect un-searched open totals)
        int todayOpenCount = topLevel.Count(t => !t.Done && IsTodayOrOverdue(t, today));
        int inboxOpenCount = topLevel.Count(t => !t.Done && IsInbox(t));
        _navButtons[SidebarDestination.Today].Count = todayOpenCount;
        _navButtons[SidebarDestination.Inbox].Count = inboxOpenCount;

        // Bolded dates on MonthCalendar
        var boldDates = topLevel
            .Where(t => MatchesSearch(t, query) && TryParseScheduledDate(t.ScheduledDate, out _))
            .Select(t => { TryParseScheduledDate(t.ScheduledDate, out var d); return d.Date; })
            .Distinct()
            .OrderBy(d => d)
            .ToArray();
        string boldSig = string.Join(",", boldDates.Select(d => d.ToString("yyyy-MM-dd", CultureInfo.InvariantCulture)));
        if (boldSig != _boldedDatesSignature)
        {
            _boldedDatesSignature = boldSig;
            _monthCalendar.BoldedDates = boldDates;
        }

        // Focused-time summary metrics
        int todayFocusedSec = _core.TodayLoggedSeconds();
        string focusedSummary = FormatDurationSummary(todayFocusedSec);
        int todaySessionsCount = _core.ListTimeEntries()
            .Count(e => DateTimeOffset.FromUnixTimeMilliseconds(e.EndedAt).LocalDateTime.Date == today);

        // Build filtered list for the active destination
        List<TaskItem> ordered;
        switch (_destination)
        {
            case SidebarDestination.Today:
            {
                var scoped = topLevel.Where(t => IsTodayOrOverdue(t, today) && (_showCompleted || !t.Done) && MatchesSearch(t, query));
                ordered = scoped.OrderBy(t => t.Done).ThenBy(t => t.SortOrder).ThenBy(t => t.Title).ToList();

                int openShown = ordered.Count(t => !t.Done);
                int overdueShown = ordered.Count(t => !t.Done && IsOverdue(t, today));
                int doneShown = ordered.Count(t => t.Done);

                _tasksTitle.Text = "Today";
                string dateBase = DateTime.Now.ToString("ddd, MMM d");
                _tasksSubtitle.Text = todayFocusedSec >= 60 ? $"{dateBase} · {focusedSummary} focused" : dateBase;
                string countText = overdueShown > 0
                    ? $"{openShown} open · {overdueShown} overdue"
                    : $"{openShown} open";
                if (_showCompleted && doneShown > 0) countText += $" · {doneShown} done";
                if (query.Length > 0) countText += $" · \"{query}\"";
                _openCount.Text = countText;
                LayoutTasksHeader();
                break;
            }
            case SidebarDestination.Inbox:
            {
                var scoped = topLevel.Where(t => IsInbox(t) && (_showCompleted || !t.Done) && MatchesSearch(t, query));
                ordered = scoped.OrderBy(t => t.Done).ThenBy(t => t.SortOrder).ThenBy(t => t.Title).ToList();

                int openShown = ordered.Count(t => !t.Done);
                int doneShown = ordered.Count(t => t.Done);

                _tasksTitle.Text = "Inbox";
                _tasksSubtitle.Text = "Unscheduled";
                string countText = $"{openShown} unscheduled";
                if (_showCompleted && doneShown > 0) countText += $" · {doneShown} done";
                if (query.Length > 0) countText += $" · \"{query}\"";
                _openCount.Text = countText;
                LayoutTasksHeader();
                break;
            }
            case SidebarDestination.Calendar:
            {
                var targetDay = _selectedCalendarDate.Date;
                var scoped = topLevel.Where(t => TryParseScheduledDate(t.ScheduledDate, out var d) && d.Date == targetDay && MatchesSearch(t, query));
                ordered = scoped.OrderBy(t => t.Done).ThenBy(t => t.SortOrder).ThenBy(t => t.Title).ToList();

                int openDay = ordered.Count(t => !t.Done);
                int doneDay = ordered.Count(t => t.Done);

                _calMonthSubtitle.Text = targetDay.ToString("MMMM yyyy");
                _calDayTitle.Text = targetDay.ToString("dddd, MMM d, yyyy");
                _calTodayBadge.Visible = targetDay == today;
                string dayCount = openDay == 0 && doneDay == 0
                    ? "0 tasks"
                    : doneDay > 0
                        ? $"{openDay} open · {doneDay} completed"
                        : $"{openDay} open";
                if (query.Length > 0) dayCount += $" · \"{query}\"";
                _calDayCount.Text = dayCount;
                _calQuickBar.Placeholder = $"Add a task for {targetDay:ddd, MMM d}…";
                LayoutCalendarDayHeader();
                break;
            }
            case SidebarDestination.Pomodoro:
            {
                var todayCandidates = topLevel
                    .Where(t => !t.Done && IsTodayOrOverdue(t, today))
                    .OrderBy(t => t.SortOrder)
                    .ThenBy(t => t.Title);
                var inboxCandidates = topLevel
                    .Where(t => !t.Done && IsInbox(t))
                    .OrderBy(t => t.SortOrder)
                    .ThenBy(t => t.Title);
                ordered = todayCandidates.Concat(inboxCandidates).Take(5).ToList();

                _pomoFocusedVal.Text = focusedSummary;
                _pomoSessionsVal.Text = todaySessionsCount.ToString();
                string modeLabel = _core.PreferredMode == TimerMode.Stopwatch
                    ? "Stopwatch"
                    : $"{_core.PreferredDurationSec / 60}m Pomodoro";
                string breakLabel = _core.BreakLengthSec == 0
                    ? "No breaks"
                    : $"{_core.BreakLengthSec / 60}m breaks";
                _pomoConfigVal.Text = $"{modeLabel} · {breakLabel}";
                break;
            }
            default:
                ordered = new List<TaskItem>();
                break;
        }

        string subSig = string.Join(",", subtaskLookup.Select(kv => $"{kv.Key}:{kv.Value.Done}/{kv.Value.Total}"));
        string signature = string.Join(
            "||",
            (int)_destination,
            today.ToString("yyyy-MM-dd", CultureInfo.InvariantCulture),
            _selectedCalendarDate.ToString("yyyy-MM-dd", CultureInfo.InvariantCulture),
            _showCompleted ? "1" : "0",
            query,
            subSig,
            string.Join("|", ordered.Select(t =>
                $"{t.Id}:{t.Title}:{t.Notes}:{t.Status}:{t.ScheduledDate}:{t.SortOrder}:{t.RepeatRule}:{t.UpdatedAt}")));

        if (!force && signature == _taskSignature)
        {
            UpdateEmptyStates();
            return;
        }
        _taskSignature = signature;

        foreach (var row in _rows)
        {
            row.Parent?.Controls.Remove(row);
            row.Dispose();
        }
        _rows.Clear();

        Control? host = ActiveRowsHost();
        if (host != null)
        {
            foreach (var task in ordered)
            {
                subtaskLookup.TryGetValue(task.Id, out var counts);
                bool overdue = _destination == SidebarDestination.Today && IsOverdue(task, today);
                var row = new TaskRow(task)
                {
                    ShowDate = overdue,
                    IsOverdue = overdue,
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
                host.Controls.Add(row);
                _rows.Add(row);
            }
            LayoutRows(host);
        }

        UpdateEmptyStates();
        if (_destination == SidebarDestination.Pomodoro)
        {
            LayoutPomodoroContent();
        }
    }

    private Control? ActiveRowsHost() => _destination switch
    {
        SidebarDestination.Today or SidebarDestination.Inbox => _listCard,
        SidebarDestination.Calendar => _calListCard,
        SidebarDestination.Pomodoro => _pomoUpNextCard,
        _ => null,
    };

    private void UpdateEmptyStates()
    {
        string query = _searchText.Trim();
        if (_destination is SidebarDestination.Today or SidebarDestination.Inbox)
        {
            _emptyLabel.Visible = _rows.Count == 0;
            if (query.Length > 0)
            {
                string destName = _destination == SidebarDestination.Today ? "Today" : "Inbox";
                _emptyLabel.Text = $"No tasks in {destName} match \"{query}\".\r\nClear search to see all tasks.";
            }
            else
            {
                _emptyLabel.Text = _destination == SidebarDestination.Today
                    ? "Nothing scheduled today.\r\nType above to add a task."
                    : "Inbox is clear.\r\nCapture unscheduled tasks above.";
            }
            PositionEmptyLabel(_listCard, _emptyLabel);
        }
        else if (_destination == SidebarDestination.Calendar)
        {
            _calEmptyLabel.Visible = _rows.Count == 0;
            _calEmptyLabel.Text = query.Length > 0
                ? $"No tasks on {_selectedCalendarDate:MMM d} match \"{query}\"."
                : $"Nothing scheduled for {_selectedCalendarDate:ddd, MMM d}.\r\nType above to add a task.";
            PositionEmptyLabel(_calListCard, _calEmptyLabel);
        }
        else if (_destination == SidebarDestination.Pomodoro)
        {
            _pomoEmptyLabel.Visible = _rows.Count == 0;
            PositionEmptyLabel(_pomoUpNextCard, _pomoEmptyLabel);
        }
    }

    private void LayoutRows(Control host)
    {
        int rowH = _rows.Count > 0 ? _rows[0].PreferredRowHeight : S(52);
        int totalH = _rows.Count * rowH;
        bool needsScroll = host is ScrollableControl sc && sc.AutoScroll && totalH > host.ClientSize.Height;
        int scrollW = needsScroll ? SystemInformation.VerticalScrollBarWidth : 0;
        int width = Math.Max(S(120), host.ClientSize.Width - scrollW - S(2));
        int y = 0;
        foreach (var row in _rows)
        {
            row.SetBounds(0, y, width, rowH);
            y += rowH;
        }
        if (host is ScrollableControl scrollable && scrollable.AutoScroll)
        {
            scrollable.AutoScrollMinSize = _rows.Count == 0 ? Size.Empty : new Size(0, y);
        }
    }

    private void PositionEmptyLabel(Control host, Label empty)
    {
        int h = S(80);
        empty.SetBounds(
            S(12),
            Math.Max(0, (host.ClientSize.Height - h) / 2),
            Math.Max(S(160), host.ClientSize.Width - S(24)),
            h);
    }

    private static string FormatDurationSummary(int seconds)
    {
        int mins = Math.Max(0, seconds) / 60;
        if (mins >= 60)
        {
            int hrs = mins / 60;
            int rem = mins % 60;
            return rem > 0 ? $"{hrs}h {rem}m" : $"{hrs}h";
        }
        return $"{mins}m";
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
            : (overrideSeconds ??
               (task.DurationMin is int durationMin && durationMin > 0
                   ? durationMin * 60
                   : SystemIntegration.GetTaskDurationSec(task.Id, _core.PreferredDurationSec)));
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

        var activeQuickBar = _destination == SidebarDestination.Calendar ? _calQuickBar : _tasksQuickBar;
        string typedTitle = activeQuickBar.InputText.Trim();
        if (typedTitle.Length > 0)
        {
            var id = _core.QuickAdd(typedTitle, GetQuickAddScheduledDate(), "none");
            if (id != null)
            {
                activeQuickBar.ResetAfterAdd();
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

    private void AddTaskFromQuickBar(string title, string rule, QuickAddBar bar)
    {
        string? sched = GetQuickAddScheduledDate();
        string? newId = _core.QuickAdd(title, sched, rule);
        if (newId == null)
        {
            ShowToast("Failed to add task.");
            return;
        }
        _selectedTaskId = newId;
        bar.ResetAfterAdd();
        ShowToast($"Added \"{title}\".");
        RefreshTasks();
        if (IsSyncConfigured) _ = SyncNow(fullSync: true);
    }

    private static string AdvanceLabel(string? scheduledDate)
    {
        if (TryParseScheduledDate(scheduledDate, out var day))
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
        RefreshTasks();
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

        _syncTicks++;
        if (IsSyncConfigured)
        {
            if (_syncTicks % 20 == 0) _ = SyncNow(fullSync: true);
            else if (_syncTicks % 3 == 0) _ = SyncNow(fullSync: false);
        }

        UpdateTimerUi();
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

        string clockText = st.IsStarting ? $"{shownSec}s" : $"{shownSec / 60:00}:{shownSec % 60:00}";
        _clock.Text = st.IsStarting ? shownSec.ToString() : clockText;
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

        string statusLabel = st.IsStarting ? "GET READY"
            : st.IsRunning && isBreak ? "BREAK"
            : st.IsRunning && isStopwatch ? "STOPWATCH"
            : st.IsRunning ? "FOCUSING"
            : st.IsPaused && isBreak ? "BREAK PAUSED"
            : st.IsPaused ? "PAUSED"
            : "READY";

        _status.Text = statusLabel;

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

        string subtitle = isBreak ? "Take a break"
            : st.IsIdle ? "No active task"
            : string.IsNullOrEmpty(_activeTaskTitle) ? "Focus session" : _activeTaskTitle;
        _active.Text = subtitle;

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

        // Sync sidebar timer card & Pomodoro nav dot
        _sidebarTimerCard.StatusText = statusLabel;
        _sidebarTimerCard.ClockText = clockText;
        _sidebarTimerCard.SubtitleText = subtitle;
        _sidebarTimerCard.StatusColor = statusColor;
        _sidebarTimerCard.IsIdle = st.IsIdle;

        var pomoNav = _navButtons[SidebarDestination.Pomodoro];
        pomoNav.ShowActiveDot = !st.IsIdle;
        pomoNav.ActiveDotColor = statusColor;

        // Sync header focus buttons
        string headerBtnText = st.IsIdle
            ? "Start focus"
            : isBreak ? $"Break · {clockText}"
            : st.IsPaused ? $"Paused · {clockText}"
            : clockText;
        _tasksFocusBtn.Text = headerBtnText;
        _calFocusBtn.Text = headerBtnText;
        _tasksFocusBtn.Role = st.IsIdle ? ButtonRole.Secondary : ButtonRole.Primary;
        _calFocusBtn.Role = st.IsIdle ? ButtonRole.Secondary : ButtonRole.Primary;

        string trayText = st.IsRunning ? $"FocusCore — {statusLabel} {_clock.Text}" : "FocusCore — Idle";
        _tray.Text = trayText.Length > 63 ? trayText[..63] : trayText;
    }

    private void ShowCelebration(CelebrationKind kind)
    {
        CloseGetReady();
        CloseCelebration();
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
        _celebration = popup;
        popup.FormClosed += (_, _) =>
        {
            if (ReferenceEquals(_celebration, popup)) _celebration = null;
            popup.Dispose();
        };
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

    private void CloseCelebration()
    {
        var popup = _celebration;
        _celebration = null;
        if (popup != null && !popup.IsDisposed)
        {
            popup.DismissSilently();
            popup.Dispose();
        }
    }

    private void ShowGetReady(int seconds)
    {
        CloseCelebration();
        if (_getReadyHiddenForStart) return;
        if (_getReady == null || _getReady.IsDisposed)
        {
            var popup = new GetReadyForm();
            _getReady = popup;
            popup.FormClosed += (_, _) =>
            {
                if (ReferenceEquals(_getReady, popup))
                {
                    _getReady = null;
                    _getReadyHiddenForStart = true;
                }
                popup.Dispose();
            };
            popup.CancelRequested += () =>
            {
                CloseGetReady();
                ResetTimer();
            };
            popup.Show();
        }
        _getReady.SetSeconds(Math.Max(1, seconds));
    }

    private void CloseGetReady()
    {
        var popup = _getReady;
        _getReady = null;
        _getReadyHiddenForStart = false;
        if (popup != null && !popup.IsDisposed)
        {
            popup.DismissSilently();
            popup.Dispose();
        }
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
        _settingsPage.SyncFromExternalState(ok, !ok);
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
                label = _lastSyncAt is DateTime at ? $"Synced {Relative(at)}" : "Synced";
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
        _sidebarSyncBtn.Label = label;
        _sidebarSyncBtn.DotColor = dot;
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

    // MARK: - Tray, hotkeys, lifecycle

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
            FocusQuickAdd();
        });
        menu.Items.Add("Settings…", null, (_, _) =>
        {
            ShowMain();
            SelectDestination(SidebarDestination.Settings);
        });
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
        if (WindowState == FormWindowState.Minimized)
        {
            WindowState = FormWindowState.Normal;
        }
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

    protected override bool ProcessCmdKey(ref Message msg, Keys keyData)
    {
        switch (keyData)
        {
            case Keys.Control | Keys.D1:
            case Keys.Control | Keys.NumPad1:
                SelectDestination(SidebarDestination.Today);
                return true;
            case Keys.Control | Keys.D2:
            case Keys.Control | Keys.NumPad2:
                SelectDestination(SidebarDestination.Inbox);
                return true;
            case Keys.Control | Keys.D3:
            case Keys.Control | Keys.NumPad3:
                SelectDestination(SidebarDestination.Calendar);
                return true;
            case Keys.Control | Keys.D4:
            case Keys.Control | Keys.NumPad4:
                SelectDestination(SidebarDestination.Pomodoro);
                return true;
            case Keys.Control | Keys.Oemcomma:
                SelectDestination(SidebarDestination.Settings);
                return true;
            case Keys.Control | Keys.B:
                ToggleSidebarCollapsed();
                return true;
            case Keys.Control | Keys.F:
                FocusSearchBox();
                return true;
            case Keys.Control | Keys.N:
                FocusQuickAdd();
                return true;
        }
        return base.ProcessCmdKey(ref msg, keyData);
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
            if (_detailPanel.Visible)
            {
                CloseSubview();
                e.Handled = true;
                e.SuppressKeyPress = true;
                return;
            }
            if (_searchText.Length > 0)
            {
                OnSearchQueryChanged(string.Empty);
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
            ActiveControl is not SegmentedControl &&
            ActiveControl is not SidebarNavButton &&
            ActiveControl is not SidebarTimerCard &&
            ActiveControl is not SidebarSyncButton &&
            ActiveControl is not SidebarCollapseButton &&
            ActiveControl is not MonthCalendar)
        {
            if (st.IsRunning) PauseTimer();
            else if (st.IsPaused) StartOrResume();
            e.Handled = true;
            e.SuppressKeyPress = true;
            return;
        }

        base.OnKeyDown(e);
    }

    protected override void OnLoad(EventArgs e)
    {
        base.OnLoad(e);
        Rectangle area = Screen.FromControl(this).WorkingArea;
        MinimumSize = new Size(
            Math.Min(MinimumSize.Width, Math.Max(640, area.Width - 20)),
            Math.Min(MinimumSize.Height, Math.Max(480, area.Height - 20)));
        if (Width > area.Width || Height > area.Height)
        {
            Size = new Size(Math.Min(Width, area.Width), Math.Min(Height, area.Height));
            Location = new Point(
                area.Left + Math.Max(0, (area.Width - Width) / 2),
                area.Top + Math.Max(0, (area.Height - Height) / 2));
        }
        LayoutAll();
        RefreshTasks(force: true);
    }

    protected override void OnDpiChanged(DpiChangedEventArgs e)
    {
        base.OnDpiChanged(e);
        LayoutAll();
        RefreshTasks(force: true);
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
        _settingsPage.ApplyTheme();
        _emptyLabel.BackColor = FocusTheme.Surface;
        _calEmptyLabel.BackColor = FocusTheme.Surface;
        _pomoEmptyLabel.BackColor = FocusTheme.Surface;
        LayoutCalendarColumn();
        if (_detailPanel.Visible && _detailTaskId != null)
        {
            RebuildDetailSubtasks(_core.ListTasks(), _detailTaskId);
        }
        UpdateSyncUi();
        UpdateTimerUi();
    }

    protected override void OnFormClosed(FormClosedEventArgs e)
    {
        CloseGetReady();
        CloseCelebration();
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
            FocusQuickAdd();
            return;
        }
        base.WndProc(ref m);
    }
}
