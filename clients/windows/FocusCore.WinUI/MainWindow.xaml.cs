using System;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Input;
using Microsoft.UI.Xaml.Media;
using Windows.System;

namespace FocusCore.WinUI;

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
        Closed += (_, _) => CoreService.Instance.TimerStateChanged -= OnTimerStateChanged;

        UpdateStatus(CoreService.Instance.RemainingSec);
        UpdateControls();
    }

    /// <summary>Mica gives the window the same material as the rest of Windows 11.</summary>
    private void TryApplyBackdrop()
    {
        try
        {
            SystemBackdrop = new MicaBackdrop();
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
        var safe = Math.Max(0, remainingSec);
        var running = CoreService.Instance.TimerIsRunning;
        var paused = CoreService.Instance.TimerIsPaused;

        // A fresh/idle timer reports 0 from the core; show the full session
        // length instead of 00:00 until the user starts it.
        if (!running && !paused && safe == 0)
        {
            safe = _totalSeconds;
        }

        TimerText.Text = $"{safe / 60:D2}:{safe % 60:D2}";
        TimerStatusText.Text = running ? "Focusing" : paused ? "Paused" : "Idle";
        TimerTaskText.Text = string.IsNullOrEmpty(_selectedTaskTitle)
            ? "No active task"
            : _selectedTaskTitle;

        var fraction = _totalSeconds > 0
            ? 1.0 - (double)safe / _totalSeconds
            : 0.0;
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
            var title = QuickAddBox.Text?.Trim();
            if (string.IsNullOrEmpty(title))
            {
                MessageText.Text = "Add a task first, then start the timer.";
                return;
            }

            var id = CoreService.Instance.QuickAdd(title);
            if (id == null)
            {
                MessageText.Text = "The native core is unavailable, so the timer cannot start.";
                return;
            }

            _selectedTaskId = id;
            _selectedTaskTitle = title;
            QuickAddBox.Text = string.Empty;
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

    private void AddQuickTask()
    {
        var title = QuickAddBox.Text?.Trim();
        if (string.IsNullOrEmpty(title)) return;

        var id = CoreService.Instance.QuickAdd(title);
        if (id == null)
        {
            MessageText.Text = "The native core is unavailable, so the task was not saved.";
            return;
        }

        _selectedTaskId = id;
        _selectedTaskTitle = title;
        QuickAddBox.Text = string.Empty;
        MessageText.Text = $"Added \"{title}\". Press Start to focus.";
        UpdateStatus(CoreService.Instance.RemainingSec);
    }
}
