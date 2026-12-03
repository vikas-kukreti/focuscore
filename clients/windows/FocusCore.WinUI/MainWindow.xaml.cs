using System;
using System.Collections.Generic;
using System.Globalization;
using System.Linq;
using System.Text.Json;
using System.Text.Json.Serialization;
using System.Threading.Tasks;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Input;
using Microsoft.UI.Xaml.Media;
using Windows.System;

namespace FocusCore.WinUI;

/// <summary>Row model for the Today list, matching `focuscore_list_tasks_json`.</summary>
public sealed class TaskItem
{
    [JsonPropertyName("id")] public string Id { get; set; } = string.Empty;
    [JsonPropertyName("title")] public string Title { get; set; } = string.Empty;
    [JsonPropertyName("status")] public string Status { get; set; } = "todo";
    [JsonPropertyName("sort_order")] public int SortOrder { get; set; }
    [JsonPropertyName("repeat_rule")] public string RepeatRule { get; set; } = "none";

    [JsonIgnore]
    public string StatusText => Status == "done" ? "Done" : "To do";

    [JsonIgnore]
    public bool Done => Status == "done";

    [JsonIgnore]
    public string CompleteHint => Done ? "Mark as not done" : "Complete task";

    [JsonIgnore]
    public string RepeatLabel => RepeatRule switch
    {
        "daily" => "\u21BB Daily",
        "weekdays" => "\u21BB Weekdays",
        "weekly" => "\u21BB Weekly",
        "monthly" => "\u21BB Monthly",
        _ => string.Empty,
    };

    [JsonIgnore]
    public Visibility RepeatVisibility =>
        string.IsNullOrEmpty(RepeatLabel) ? Visibility.Collapsed : Visibility.Visible;

    [JsonIgnore]
    public string Marker => Status == "done" ? "\u2713" : "\u25CB";
}

public sealed partial class MainWindow : Window
{
    private string? _selectedTaskId;
    private string _selectedTaskTitle = string.Empty;
    private int _totalSeconds = 25 * 60;

    public MainWindow()
    {
        this.InitializeComponent();
        TryApplyBackdrop();
        TryResize();

        CoreService.Instance.TimerStateChanged += OnTimerStateChanged;
        CoreService.Instance.Celebration += OnCelebration;
        Closed += (_, _) =>
        {
            CoreService.Instance.TimerStateChanged -= OnTimerStateChanged;
            CoreService.Instance.Celebration -= OnCelebration;
        };

        BreakLengthCombo.SelectedIndex = CoreService.Instance.BreakLengthSec switch
        {
            0 => 0,
            10 * 60 => 2,
            _ => 1,
        };

        UpdateStatus(CoreService.Instance.RemainingSec);
        UpdateControls();
        LoadTasks();

        // Per-user Start menu shortcut on first run; never prompts for admin.
        SystemIntegration.EnsureStartMenuShortcut();
        StartMenuButton.IsEnabled = !SystemIntegration.HasStartMenuShortcut();
        AutostartToggle.IsChecked = SystemIntegration.IsAutostartEnabled();
        SyncServerBox.Text = SystemIntegration.GetSyncServerURL();
        SyncTokenBox.Text = SystemIntegration.GetSyncToken();
    }

    private void SaveSyncButton_Click(object sender, RoutedEventArgs e)
    {
        SystemIntegration.SaveSyncSettings(SyncServerBox.Text ?? "", SyncTokenBox.Text ?? "");
        MessageText.Text = "Sync settings saved.";
        _ = Task.Run(CoreService.Instance.SyncTimer);
    }

    private void SyncNowButton_Click(object sender, RoutedEventArgs e)
    {
        SystemIntegration.SaveSyncSettings(SyncServerBox.Text ?? "", SyncTokenBox.Text ?? "");
        var url = SystemIntegration.GetSyncServerURL();
        var token = SystemIntegration.GetSyncToken();
        _ = Task.Run(() =>
        {
            CoreService.Instance.Sync(url, token);
            CoreService.Instance.SyncTimer();
        });
        MessageText.Text = "Syncing…";
    }

    private void BreakLengthCombo_SelectionChanged(object sender, SelectionChangedEventArgs e)
    {
        int seconds = BreakLengthCombo.SelectedIndex switch
        {
            0 => 0,
            2 => 10 * 60,
            _ => 5 * 60,
        };
        CoreService.Instance.SetBreakLength(seconds);
    }

    private void OnCelebration(Celebration celebration)
    {
        DispatcherQueue.TryEnqueue(() =>
        {
            MessageText.Text = $"{celebration.Kind}: {celebration.Quote}";
            CelebrationWindow.Show(celebration);
            UpdateStatus(CoreService.Instance.RemainingSec);
            UpdateControls();
        });
    }

    /// <summary>Mica gives the window the same material as the rest of Windows 11.</summary>
    private void TryApplyBackdrop()
    {
        try
        {
            SystemBackdrop = new MicaBackdrop();
            // Let Mica show through; the cards keep their own opaque surfaces.
            RootGrid.Background = null;
        }
        catch
        {
            // Windows 10 or a remote session: the solid theme background is fine.
        }
    }

    private void TryResize()
    {
        try
        {
            AppWindow.Resize(new Windows.Graphics.SizeInt32 { Width = 760, Height = 820 });
        }
        catch
        {
            // Keep the default window size when the app window is unavailable.
        }
    }

    private void OnTimerStateChanged(TimerState st) =>
        DispatcherQueue.TryEnqueue(() =>
        {
            UpdateStatus(st.remaining_sec);
            UpdateControls();
        });

    private void UpdateStatus(int remainingSec)
    {
        var st = CoreService.Instance.TimerState;
        var starting = st.kind == (int)TimerStateKind.Starting;
        var running = CoreService.Instance.TimerIsRunning;
        var paused = CoreService.Instance.TimerIsPaused;
        var isBreak = CoreService.Instance.TimerIsBreak && !CoreService.Instance.TimerIsIdle;
        var safe = Math.Max(0, starting ? st.starting_sec : remainingSec);

        // A fresh/idle timer reports 0 from the core; show the full session
        // length instead of 00:00 until the user starts it.
        if (CoreService.Instance.TimerIsIdle && safe == 0)
        {
            safe = _totalSeconds;
        }

        StartingOverlay.Visibility = starting ? Visibility.Visible : Visibility.Collapsed;
        StartingCountdownText.Text = Math.Max(1, st.starting_sec).ToString(CultureInfo.InvariantCulture);

        TimerText.Text = starting ? Math.Max(1, st.starting_sec).ToString(CultureInfo.InvariantCulture)
            : $"{safe / 60:D2}:{safe % 60:D2}";
        TimerStatusText.Text = starting ? "GET READY"
            : isBreak && running ? "BREAK"
            : running ? "Focusing"
            : paused ? "Paused"
            : "Idle";
        TimerTaskText.Text = isBreak
            ? "Take a break"
            : string.IsNullOrEmpty(_selectedTaskTitle) ? "No active task" : _selectedTaskTitle;

        var total = Math.Max(1, st.remaining_sec + st.elapsed_sec);
        var fraction = total > 0 ? 1.0 - (double)safe / total : 0.0;
        TimerProgress.Value = Math.Clamp(fraction, 0.0, 1.0);
    }

    private void UpdateControls()
    {
        var running = CoreService.Instance.TimerIsRunning;
        var paused = CoreService.Instance.TimerIsPaused;

        StartButton.IsEnabled = !running;
        StartButton.Content = paused ? "Resume" : "Start";
        PauseButton.IsEnabled = running;
        StopButton.IsEnabled = running || paused;
    }

    /// <summary>Reloads today's tasks from the core (called again after the DB opens).</summary>
    public void LoadTasks()
    {
        var items = new List<TaskItem>();
        var json = CoreService.Instance.ListTasksJson(TodayString());
        if (!string.IsNullOrEmpty(json))
        {
            try
            {
                items = JsonSerializer.Deserialize<List<TaskItem>>(json) ?? new List<TaskItem>();
            }
            catch (JsonException)
            {
                MessageText.Text = "Saved tasks could not be read.";
            }
        }

        items = items
            .OrderBy(t => t.SortOrder)
            .ThenBy(t => t.Title, StringComparer.OrdinalIgnoreCase)
            .ToList();

        TaskList.ItemsSource = items;
        var empty = items.Count == 0;
        TodayEmptyText.Visibility = empty ? Visibility.Visible : Visibility.Collapsed;
        TaskList.Visibility = empty ? Visibility.Collapsed : Visibility.Visible;
        TodayCountText.Text = items.Count.ToString(CultureInfo.InvariantCulture);

        if (!string.IsNullOrEmpty(_selectedTaskId))
        {
            var match = items.FirstOrDefault(t => t.Id == _selectedTaskId);
            if (match != null)
            {
                TaskList.SelectedItem = match;
            }
        }
    }

    private static string TodayString() =>
        DateTime.Now.ToString("yyyy-MM-dd", CultureInfo.InvariantCulture);

    private void TaskList_SelectionChanged(object sender, SelectionChangedEventArgs e)
    {
        if (TaskList.SelectedItem is not TaskItem item) return;

        _selectedTaskId = item.Id;
        _selectedTaskTitle = item.Title;
        UpdateStatus(CoreService.Instance.RemainingSec);
    }

    private void TaskCheck_Click(object sender, RoutedEventArgs e)
    {
        if (sender is not CheckBox check || check.Tag is not string id) return;
        var task = (TaskList.ItemsSource as IEnumerable<TaskItem>)?.FirstOrDefault(t => t.Id == id);
        if (task == null) return;

        if (check.IsChecked == true)
        {
            CoreService.Instance.CompleteTask(id, TodayString());
        }
        else
        {
            CoreService.Instance.SetTaskStatus(id, "todo");
        }
        LoadTasks();
    }

    private async void TaskDelete_Click(object sender, RoutedEventArgs e)
    {
        if (sender is not Button button || button.Tag is not string id) return;
        var task = (TaskList.ItemsSource as IEnumerable<TaskItem>)?.FirstOrDefault(t => t.Id == id);
        var dialog = new ContentDialog
        {
            XamlRoot = this.Content.XamlRoot,
            Title = "Delete task?",
            Content = task == null
                ? "This task will be removed from your list."
                : $"\u201C{task.Title}\u201D will be removed from your list.",
            PrimaryButtonText = "Delete",
            CloseButtonText = "Cancel",
            DefaultButton = ContentDialogButton.Close,
        };
        if (await dialog.ShowAsync() == ContentDialogResult.Primary)
        {
            CoreService.Instance.DeleteTask(id);
            LoadTasks();
        }
    }

    private void StartMenuButton_Click(object sender, RoutedEventArgs e)
    {
        var added = SystemIntegration.AddStartMenuShortcut();
        SystemIntegration.SetStartMenuShortcutDisabled(!added);
        StartMenuButton.IsEnabled = !added;
        MessageText.Text = added
            ? "Added FocusCore to the Start menu."
            : "Could not add the Start menu shortcut.";
    }

    private void AutostartToggle_Click(object sender, RoutedEventArgs e)
    {
        var enabled = AutostartToggle.IsChecked == true;
        SystemIntegration.SetAutostart(enabled);
        AutostartToggle.IsChecked = SystemIntegration.IsAutostartEnabled();
        MessageText.Text = enabled
            ? "FocusCore will start with Windows."
            : "FocusCore will no longer start with Windows.";
    }

    private void StartButton_Click(object sender, RoutedEventArgs e)
    {
        if (CoreService.Instance.TimerIsPaused)
        {
            CoreService.Instance.TimerResume();
            MessageText.Text = string.IsNullOrEmpty(_selectedTaskTitle)
                ? "Resumed."
                : $"Resumed \"{_selectedTaskTitle}\".";
            UpdateControls();
            return;
        }

        if (string.IsNullOrEmpty(_selectedTaskId))
        {
            // Fall back to the first open task so Start always has something to
            // focus on, then to whatever is typed in the quick-add box.
            if (TaskList.ItemsSource is IEnumerable<TaskItem> tasks)
            {
                var first = tasks.FirstOrDefault(t => t.Status != "done");
                if (first != null)
                {
                    _selectedTaskId = first.Id;
                    _selectedTaskTitle = first.Title;
                    TaskList.SelectedItem = first;
                }
            }
        }

        if (string.IsNullOrEmpty(_selectedTaskId))
        {
            var title = QuickAddBox.Text?.Trim();
            if (string.IsNullOrEmpty(title))
            {
                MessageText.Text = "Add a task first, then start the timer.";
                return;
            }

            var id = CoreService.Instance.QuickAdd(title, TodayString());
            if (id == null)
            {
                MessageText.Text = "The native core is unavailable, so the timer cannot start.";
                return;
            }

            _selectedTaskId = id;
            _selectedTaskTitle = title;
            QuickAddBox.Text = string.Empty;
            LoadTasks();
        }

        CoreService.Instance.TimerStart(_selectedTaskId!, TimerMode.Pomodoro, _totalSeconds);
        MessageText.Text = $"Focusing on \"{_selectedTaskTitle}\".";
        UpdateControls();
    }

    private void PauseButton_Click(object sender, RoutedEventArgs e)
    {
        CoreService.Instance.TimerPause();
        MessageText.Text = "Paused. Press Resume when you are ready.";
        UpdateControls();
    }

    private void StopButton_Click(object sender, RoutedEventArgs e)
    {
        CoreService.Instance.TimerStop();
        _selectedTaskId = null;
        _selectedTaskTitle = string.Empty;
        TaskList.SelectedItem = null;
        MessageText.Text = string.Empty;
        UpdateStatus(_totalSeconds);
        UpdateControls();
    }

    private void AddButton_Click(object sender, RoutedEventArgs e) => AddQuickTask();

    private void QuickAddBox_KeyDown(object sender, KeyRoutedEventArgs e)
    {
        if (e.Key == VirtualKey.Enter)
        {
            AddQuickTask();
            e.Handled = true;
        }
    }

    private static readonly string[] RepeatValues =
        { "none", "daily", "weekdays", "weekly", "monthly" };

    private string SelectedRepeatRule() =>
        RepeatValues[Math.Clamp(QuickAddRepeat.SelectedIndex, 0, RepeatValues.Length - 1)];

    private void AddQuickTask()
    {
        var title = QuickAddBox.Text?.Trim();
        if (string.IsNullOrEmpty(title)) return;

        var id = CoreService.Instance.QuickAdd(title, TodayString(), SelectedRepeatRule());
        if (id == null)
        {
            MessageText.Text = "The native core is unavailable, so the task was not saved.";
            return;
        }

        _selectedTaskId = id;
        _selectedTaskTitle = title;
        QuickAddBox.Text = string.Empty;
        QuickAddRepeat.SelectedIndex = 0;
        MessageText.Text = $"Added \"{title}\". Press Start to focus.";
        LoadTasks();
        UpdateStatus(CoreService.Instance.RemainingSec);
    }
}
