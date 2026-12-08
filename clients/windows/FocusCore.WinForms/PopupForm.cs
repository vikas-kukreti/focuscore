using System;
using System.Drawing;
using System.Windows.Forms;
using Microsoft.Win32;

namespace FocusCore.WinForms;

/// <summary>
/// Large topmost celebration card. One action, one quote, above normal windows.
/// Escape or the button dismisses it.
/// </summary>
internal sealed class CelebrationForm : Form
{
    private readonly CelebrationKind _kind;
    private readonly Label _eyebrow;
    private readonly RoundedButton _action;
    private readonly System.Windows.Forms.Timer _fade = new() { Interval = 16 };

    public CelebrationForm(CelebrationKind kind, string subtitle, string quote)
    {
        _kind = kind;
        Color accent = Accent();

        Text = TitleFor(kind);
        ClientSize = new Size(560, 320);
        FormBorderStyle = FormBorderStyle.None;
        StartPosition = FormStartPosition.CenterScreen;
        TopMost = true;
        ShowInTaskbar = false;
        BackColor = FocusTheme.Surface;
        ForeColor = FocusTheme.Text;
        Font = FocusTheme.Ui(10f);
        KeyPreview = true;
        DoubleBuffered = true;
        Opacity = SystemInformation.UIEffectsEnabled ? 0.0 : 1.0;
        ApplyRegion();

        _fade.Tick += (_, _) =>
        {
            if (Opacity >= 0.96)
            {
                Opacity = 1.0;
                _fade.Stop();
            }
            else
            {
                Opacity = Math.Min(1.0, Opacity + 0.12);
            }
        };
        if (SystemInformation.UIEffectsEnabled) Shown += (_, _) => _fade.Start();

        var mark = new FocusMarkControl
        {
            Location = new Point(32, 30),
            Size = new Size(28, 28),
        };
        Controls.Add(mark);

        _eyebrow = new Label
        {
            Text = TitleFor(kind).ToUpperInvariant(),
            Location = new Point(70, 36),
            Size = new Size(440, 16),
            Font = FocusTheme.Ui(8.5f, FontStyle.Bold),
            ForeColor = accent,
            BackColor = Color.Transparent,
        };
        Controls.Add(_eyebrow);

        var title = new Label
        {
            Text = TitleFor(kind),
            Location = new Point(32, 72),
            Size = new Size(496, 34),
            Font = FocusTheme.Ui(20f, FontStyle.Bold),
            ForeColor = FocusTheme.Text,
            BackColor = Color.Transparent,
            Tag = ThemeRole.PrimaryText,
        };
        Controls.Add(title);

        var sub = new Label
        {
            Text = subtitle,
            Location = new Point(32, 108),
            Size = new Size(496, 22),
            Font = FocusTheme.Ui(10.5f),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
            AutoEllipsis = true,
            Tag = ThemeRole.MutedText,
        };
        Controls.Add(sub);

        var rule = new Panel
        {
            Location = new Point(32, 142),
            Size = new Size(496, 1),
            BackColor = FocusTheme.Outline,
            Tag = ThemeRole.Hairline,
        };
        Controls.Add(rule);

        var quoteLabel = new Label
        {
            Text = quote,
            Location = new Point(54, 158),
            Size = new Size(452, 74),
            Font = FocusTheme.Ui(13f),
            ForeColor = FocusTheme.Text,
            BackColor = Color.Transparent,
            TextAlign = ContentAlignment.MiddleCenter,
            Tag = ThemeRole.PrimaryText,
        };
        Controls.Add(quoteLabel);

        _action = new RoundedButton
        {
            Text = kind == CelebrationKind.BreakStarted ? "Start break" : "Got it",
            Location = new Point(205, 252),
            Size = new Size(150, 36),
            Role = ButtonRole.Primary,
            CustomBack = FocusTheme.IsHighContrast ? SystemColors.Highlight : accent,
            CustomFore = FocusTheme.OnAccent,
            Font = FocusTheme.Ui(10f, FontStyle.Bold),
        };
        _action.Click += (_, _) => Close();
        Controls.Add(_action);
        AcceptButton = _action;

        KeyDown += (_, e) =>
        {
            if (e.KeyCode == Keys.Escape)
            {
                e.Handled = true;
                Close();
            }
        };

        SystemEvents.UserPreferenceChanged += OnUserPreferenceChanged;
        ApplyTheme();
    }

    private Color Accent() => _kind switch
    {
        CelebrationKind.BreakStarted => FocusTheme.BreakAccent,
        CelebrationKind.BreakEnded => FocusTheme.SuccessAccent,
        _ => FocusTheme.PauseAccent,
    };

    private static string TitleFor(CelebrationKind kind) => kind switch
    {
        CelebrationKind.BreakStarted => "Break time",
        CelebrationKind.BreakEnded => "Break complete",
        _ => "Session complete",
    };

    private void OnUserPreferenceChanged(object? sender, UserPreferenceChangedEventArgs e)
    {
        if (IsDisposed) return;
        BeginInvoke(ApplyTheme);
    }

    protected override void OnSystemColorsChanged(EventArgs e)
    {
        base.OnSystemColorsChanged(e);
        ApplyTheme();
    }

    private void ApplyTheme()
    {
        FocusTheme.Refresh();
        Color accent = Accent();
        _eyebrow.ForeColor = accent;
        _action.CustomBack = FocusTheme.IsHighContrast ? SystemColors.Highlight : accent;
        _action.CustomFore = FocusTheme.OnAccent;
        FocusTheme.ApplyThemeTree(this);
        Invalidate();
    }

    protected override void OnResize(EventArgs e)
    {
        base.OnResize(e);
        ApplyRegion();
    }

    private void ApplyRegion()
    {
        if (Width <= 0 || Height <= 0) return;
        using var path = FocusTheme.RoundedPath(new Rectangle(0, 0, Width, Height), 12);
        var old = Region;
        Region = new Region(path);
        old?.Dispose();
    }

    protected override void OnPaint(PaintEventArgs e)
    {
        base.OnPaint(e);
        e.Graphics.SmoothingMode = System.Drawing.Drawing2D.SmoothingMode.AntiAlias;
        FocusTheme.DrawRounded(
            e.Graphics,
            new Rectangle(0, 0, Width - 1, Height - 1),
            12,
            FocusTheme.IsHighContrast ? FocusTheme.OutlineStrong : FocusTheme.Outline);
        FocusTheme.FillRounded(
            e.Graphics,
            new Rectangle(32, 0, Width - 64, 4),
            2,
            Accent());
    }

    protected override void Dispose(bool disposing)
    {
        if (disposing)
        {
            SystemEvents.UserPreferenceChanged -= OnUserPreferenceChanged;
            _fade.Stop();
            _fade.Dispose();
        }
        base.Dispose(disposing);
    }
}

/// <summary>
/// Small topmost five-second get-ready card. The in-window ring is the primary
/// cue; this card keeps the countdown visible when the app is behind others.
/// </summary>
internal sealed class GetReadyForm : Form
{
    private readonly RingControl _ring = new();
    private readonly Label _eyebrow;
    private readonly System.Windows.Forms.Timer _fade = new() { Interval = 16 };

    public event Action? CancelRequested;

    public GetReadyForm()
    {
        Text = "Get ready";
        ClientSize = new Size(390, 210);
        FormBorderStyle = FormBorderStyle.None;
        StartPosition = FormStartPosition.CenterScreen;
        TopMost = true;
        ShowInTaskbar = false;
        BackColor = FocusTheme.Surface;
        ForeColor = FocusTheme.Text;
        Font = FocusTheme.Ui(10f);
        KeyPreview = true;
        DoubleBuffered = true;
        Opacity = SystemInformation.UIEffectsEnabled ? 0.0 : 1.0;
        ApplyRegion();

        _fade.Tick += (_, _) =>
        {
            if (Opacity >= 0.96)
            {
                Opacity = 1.0;
                _fade.Stop();
            }
            else
            {
                Opacity = Math.Min(1.0, Opacity + 0.14);
            }
        };
        if (SystemInformation.UIEffectsEnabled) Shown += (_, _) => _fade.Start();

        _ring.Location = new Point(32, 48);
        _ring.Size = new Size(54, 54);
        Controls.Add(_ring);

        _eyebrow = new Label
        {
            Text = "GET READY",
            Location = new Point(104, 42),
            Size = new Size(240, 16),
            Font = FocusTheme.Ui(8.5f, FontStyle.Bold),
            ForeColor = FocusTheme.PauseAccent,
            BackColor = Color.Transparent,
        };
        Controls.Add(_eyebrow);

        var headline = new Label
        {
            Text = "Start working in a moment.",
            Location = new Point(104, 61),
            Size = new Size(260, 24),
            Font = FocusTheme.Ui(13f, FontStyle.Bold),
            ForeColor = FocusTheme.Text,
            BackColor = Color.Transparent,
            Tag = ThemeRole.PrimaryText,
        };
        Controls.Add(headline);

        var detail = new Label
        {
            Text = "The timer begins when the ring reaches zero.",
            Location = new Point(104, 88),
            Size = new Size(254, 20),
            Font = FocusTheme.Ui(9.5f),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
            Tag = ThemeRole.MutedText,
        };
        Controls.Add(detail);

        var cancel = FocusTheme.SecondaryButton("Cancel");
        cancel.Location = new Point(104, 126);
        cancel.Size = new Size(84, 28);
        cancel.Click += (_, _) => CancelRequested?.Invoke();
        Controls.Add(cancel);

        var hint = new Label
        {
            Text = "Esc cancels",
            Location = new Point(196, 132),
            Size = new Size(100, 18),
            Font = FocusTheme.Ui(8.5f),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
            Tag = ThemeRole.MutedText,
        };
        Controls.Add(hint);

        KeyDown += (_, e) =>
        {
            if (e.KeyCode == Keys.Escape)
            {
                e.Handled = true;
                CancelRequested?.Invoke();
            }
        };

        SystemEvents.UserPreferenceChanged += OnUserPreferenceChanged;
        ApplyTheme();
    }

    public void SetSeconds(int seconds) => _ring.Seconds = seconds;

    private void OnUserPreferenceChanged(object? sender, UserPreferenceChangedEventArgs e)
    {
        if (IsDisposed) return;
        BeginInvoke(ApplyTheme);
    }

    protected override void OnSystemColorsChanged(EventArgs e)
    {
        base.OnSystemColorsChanged(e);
        ApplyTheme();
    }

    private void ApplyTheme()
    {
        FocusTheme.Refresh();
        _eyebrow.ForeColor = FocusTheme.PauseAccent;
        FocusTheme.ApplyThemeTree(this);
        Invalidate();
    }

    protected override void OnResize(EventArgs e)
    {
        base.OnResize(e);
        ApplyRegion();
    }

    private void ApplyRegion()
    {
        if (Width <= 0 || Height <= 0) return;
        using var path = FocusTheme.RoundedPath(new Rectangle(0, 0, Width, Height), 12);
        var old = Region;
        Region = new Region(path);
        old?.Dispose();
    }

    protected override void OnPaint(PaintEventArgs e)
    {
        base.OnPaint(e);
        e.Graphics.SmoothingMode = System.Drawing.Drawing2D.SmoothingMode.AntiAlias;
        FocusTheme.DrawRounded(
            e.Graphics,
            new Rectangle(0, 0, Width - 1, Height - 1),
            12,
            FocusTheme.IsHighContrast ? FocusTheme.OutlineStrong : FocusTheme.Outline);
        FocusTheme.FillRounded(
            e.Graphics,
            new Rectangle(32, 0, Width - 64, 4),
            2,
            FocusTheme.PauseAccent);
    }

    protected override void Dispose(bool disposing)
    {
        if (disposing)
        {
            SystemEvents.UserPreferenceChanged -= OnUserPreferenceChanged;
            _fade.Stop();
            _fade.Dispose();
        }
        base.Dispose(disposing);
    }
}
