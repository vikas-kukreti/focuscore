using Microsoft.UI.Xaml;

namespace FocusCore.WinUI;

public sealed partial class MainWindow : Window
{
    public MainWindow()
    {
        this.InitializeComponent();
        CoreService.Instance.TimerStateChanged += OnTimerStateChanged;
        Closed += (_, _) => CoreService.Instance.TimerStateChanged -= OnTimerStateChanged;
        UpdateStatus(CoreService.Instance.RemainingSec);
    }

    private void OnTimerStateChanged(TimerState st) =>
        DispatcherQueue.TryEnqueue(() => UpdateStatus(st.remaining_sec));

    private void UpdateStatus(int remainingSec)
    {
        StatusText.Text = CoreService.Instance.TimerIsRunning
            ? $"Running — {remainingSec / 60:D2}:{remainingSec % 60:D2}"
            : CoreService.Instance.TimerIsPaused ? "Paused" : "Idle";
    }
}
