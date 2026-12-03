using System;
using Microsoft.UI;
using Microsoft.UI.Windowing;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Media;
using Microsoft.UI.Xaml.Media.Animation;
using Windows.Graphics;
using Windows.UI;

namespace FocusCore.WinUI;

/// <summary>A small always-on-top window for break and session-end moments.</summary>
public static class CelebrationWindow
{
    public static void Show(Celebration celebration)
    {
        var accent = celebration.Kind == CelebrationKind.BreakStarted
            ? Color.FromArgb(255, 32, 178, 170)
            : Color.FromArgb(255, 255, 159, 67);

        var title = celebration.Kind switch
        {
            CelebrationKind.BreakStarted => "Break time",
            CelebrationKind.BreakEnded => "Break complete",
            _ => "Session complete",
        };
        var subtitle = celebration.Kind switch
        {
            CelebrationKind.BreakStarted => "Step away for a moment.",
            CelebrationKind.BreakEnded => "Ready for the next round?",
            _ => "Nice work. Take a breath.",
        };

        var window = new Window { Title = title };
        window.AppWindow.Resize(new SizeInt32 { Width = 520, Height = 360 });
        window.AppWindow.Move(new PointInt32 { X = 200, Y = 160 });
        if (window.AppWindow.Presenter is OverlappedPresenter presenter)
        {
            presenter.IsAlwaysOnTop = true;
            presenter.IsResizable = false;
            presenter.IsMaximizable = false;
            presenter.IsMinimizable = false;
        }

        var titleBlock = new TextBlock
        {
            Text = title,
            FontSize = 28,
            FontWeight = Microsoft.UI.Text.FontWeights.Bold,
            Foreground = new SolidColorBrush(accent),
            HorizontalAlignment = HorizontalAlignment.Center,
        };
        var subtitleBlock = new TextBlock
        {
            Text = subtitle,
            FontSize = 14,
            Opacity = 0.7,
            HorizontalAlignment = HorizontalAlignment.Center,
        };
        var quoteBlock = new TextBlock
        {
            Text = celebration.Quote,
            FontSize = 18,
            TextWrapping = TextWrapping.Wrap,
            TextAlignment = TextAlignment.Center,
            Margin = new Thickness(0, 12, 0, 16),
            HorizontalAlignment = HorizontalAlignment.Center,
        };
        var dismiss = new Button
        {
            Content = celebration.Kind == CelebrationKind.BreakStarted ? "Start break" : "Got it",
            HorizontalAlignment = HorizontalAlignment.Center,
            Padding = new Thickness(24, 8, 24, 8),
        };
        dismiss.Click += (_, _) => window.Close();
        var panel = new StackPanel
        {
            Spacing = 8,
            Padding = new Thickness(32),
            HorizontalAlignment = HorizontalAlignment.Center,
            VerticalAlignment = VerticalAlignment.Center,
        };
        panel.Children.Add(titleBlock);
        panel.Children.Add(subtitleBlock);
        panel.Children.Add(quoteBlock);
        panel.Children.Add(dismiss);
        window.Content = new Grid
        {
            Background = new SolidColorBrush(Color.FromArgb(255, 24, 24, 28)),
            Children = { panel },
        };
        window.Activate();
    }
}
