using System;
using System.Drawing;
using System.Windows.Forms;
using Microsoft.Win32;

namespace FocusCore.WinForms;

/// <summary>
/// Fullscreen (working-area) dimmed scrim that hosts a centered, topmost,
/// non-taskbar card form. Escape, clicking outside the card, or the card's
/// action/cancel control dismisses both forms cleanly.
/// </summary>
internal abstract class FullscreenOverlayForm : Form
{
    private readonly Rectangle _area;
    private readonly CardSurfaceForm _card;
    private readonly System.Windows.Forms.Timer _fade = new() { Interval = 16 };
    private bool _closing;

    protected Form CardForm => _card;
    protected Control.ControlCollection CardControls => _card.Controls;

    protected FullscreenOverlayForm(Size cardSize, string title)
    {
        _area = Screen.FromPoint(Cursor.Position).WorkingArea;

        Text = title;
        AutoScaleMode = AutoScaleMode.None;
        FormBorderStyle = FormBorderStyle.None;
        StartPosition = FormStartPosition.Manual;
        Bounds = _area;
        TopMost = true;
        ShowInTaskbar = false;
        BackColor = Color.Black;
        KeyPreview = true;
        DoubleBuffered = true;
        Opacity = SystemInformation.UIEffectsEnabled ? 0.0 : TargetScrimOpacity;

        _card = new CardSurfaceForm(cardSize, title, GetAccentColor)
        {
            Location = CenteredCardLocation(cardSize),
            Opacity = SystemInformation.UIEffectsEnabled ? 0.0 : 1.0,
        };

        MouseDown += (_, e) =>
        {
            if (e.Button == MouseButtons.Left) RequestDismiss();
        };
        KeyDown += HandleOverlayKeyDown;
        _card.KeyDown += HandleOverlayKeyDown;
        _card.FormClosing += (_, e) =>
        {
            if (!_closing && e.CloseReason == CloseReason.UserClosing)
            {
                e.Cancel = true;
                RequestDismiss();
            }
        };

        _fade.Tick += (_, _) => StepFade();
        Shown += (_, _) =>
        {
            Bounds = _area;
            _card.Location = CenteredCardLocation(_card.Size);
            if (!_card.Visible && !IsDisposed && !_card.IsDisposed)
            {
                _card.Show(this);
            }
            if (SystemInformation.UIEffectsEnabled) _fade.Start();
        };

        SystemEvents.UserPreferenceChanged += OnUserPreferenceChanged;
    }

    private double TargetScrimOpacity => FocusTheme.IsHighContrast ? 0.72 : 0.52;

    private Point CenteredCardLocation(Size cardSize) => new(
        _area.Left + Math.Max(0, (_area.Width - cardSize.Width) / 2),
        _area.Top + Math.Max(0, (_area.Height - cardSize.Height) / 2));

    protected override void OnLoad(EventArgs e)
    {
        base.OnLoad(e);
        Bounds = _area;
    }

    private void HandleOverlayKeyDown(object? sender, KeyEventArgs e)
    {
        if (e.KeyCode == Keys.Escape)
        {
            e.Handled = true;
            e.SuppressKeyPress = true;
            RequestDismiss();
        }
    }

    private void StepFade()
    {
        double targetScrim = TargetScrimOpacity;
        double nextScrim = Math.Min(targetScrim, Opacity + 0.08);
        double nextCard = Math.Min(1.0, _card.Opacity + 0.14);
        Opacity = nextScrim;
        if (!_card.IsDisposed) _card.Opacity = nextCard;
        if (nextScrim >= targetScrim - 0.001 && nextCard >= 0.98)
        {
            Opacity = targetScrim;
            if (!_card.IsDisposed) _card.Opacity = 1.0;
            _fade.Stop();
        }
    }

    protected abstract Color GetAccentColor();
    protected abstract void OnApplyCardTheme();

    protected virtual void RequestDismiss() => DismissOverlay();

    public void DismissSilently() => DismissOverlay();

    protected void DismissOverlay()
    {
        if (_closing || IsDisposed) return;
        _closing = true;
        _fade.Stop();
        if (!_card.IsDisposed)
        {
            _card.Close();
            _card.Dispose();
        }
        Close();
    }

    protected override void OnFormClosing(FormClosingEventArgs e)
    {
        if (!_closing && e.CloseReason == CloseReason.UserClosing)
        {
            e.Cancel = true;
            RequestDismiss();
            return;
        }
        base.OnFormClosing(e);
    }

    private void OnUserPreferenceChanged(object? sender, UserPreferenceChangedEventArgs e)
    {
        if (IsDisposed) return;
        BeginInvoke(ApplyOverlayTheme);
    }

    protected override void OnSystemColorsChanged(EventArgs e)
    {
        base.OnSystemColorsChanged(e);
        ApplyOverlayTheme();
    }

    protected void ApplyOverlayTheme()
    {
        FocusTheme.Refresh();
        if (!_fade.Enabled && !_closing) Opacity = TargetScrimOpacity;
        if (!_card.IsDisposed)
        {
            OnApplyCardTheme();
            FocusTheme.ApplyThemeTree(_card);
            _card.Invalidate();
        }
    }

    protected override void Dispose(bool disposing)
    {
        if (disposing)
        {
            SystemEvents.UserPreferenceChanged -= OnUserPreferenceChanged;
            _fade.Stop();
            _fade.Dispose();
            if (!_card.IsDisposed) _card.Dispose();
        }
        base.Dispose(disposing);
    }

    private sealed class CardSurfaceForm : Form
    {
        private readonly Func<Color> _accent;

        public CardSurfaceForm(Size size, string title, Func<Color> accent)
        {
            _accent = accent;
            Text = title;
            AutoScaleMode = AutoScaleMode.None;
            ClientSize = size;
            FormBorderStyle = FormBorderStyle.None;
            StartPosition = FormStartPosition.Manual;
            TopMost = true;
            ShowInTaskbar = false;
            BackColor = FocusTheme.Surface;
            ForeColor = FocusTheme.Text;
            Font = FocusTheme.Ui(10f);
            KeyPreview = true;
            DoubleBuffered = true;
            ApplyRegion();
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
                _accent());
        }
    }
}

/// <summary>
/// Fullscreen celebration modal over a dimmed scrim. Centered 560×320 card,
/// one action, one quote, above normal windows. Escape, button, or scrim click dismisses.
/// </summary>
internal sealed class CelebrationForm : FullscreenOverlayForm
{
    private readonly CelebrationKind _kind;
    private readonly Label _eyebrow;
    private readonly RoundedButton _action;

    public CelebrationForm(CelebrationKind kind, string subtitle, string quote)
        : base(new Size(560, 320), TitleFor(kind))
    {
        _kind = kind;
        Color accent = GetAccentColor();

        var mark = new FocusMarkControl
        {
            Location = new Point(32, 30),
            Size = new Size(28, 28),
        };
        CardControls.Add(mark);

        _eyebrow = new Label
        {
            Text = TitleFor(kind).ToUpperInvariant(),
            Location = new Point(70, 36),
            Size = new Size(440, 16),
            Font = FocusTheme.Ui(8.5f, FontStyle.Bold),
            ForeColor = accent,
            BackColor = Color.Transparent,
        };
        CardControls.Add(_eyebrow);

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
        CardControls.Add(title);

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
        CardControls.Add(sub);

        var rule = new Panel
        {
            Location = new Point(32, 142),
            Size = new Size(496, 1),
            BackColor = FocusTheme.Outline,
            Tag = ThemeRole.Hairline,
        };
        CardControls.Add(rule);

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
        CardControls.Add(quoteLabel);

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
        _action.Click += (_, _) => DismissOverlay();
        CardControls.Add(_action);
        CardForm.AcceptButton = _action;

        ApplyOverlayTheme();
    }

    protected override Color GetAccentColor() => _kind switch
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

    protected override void OnApplyCardTheme()
    {
        Color accent = GetAccentColor();
        _eyebrow.ForeColor = accent;
        _action.CustomBack = FocusTheme.IsHighContrast ? SystemColors.Highlight : accent;
        _action.CustomFore = FocusTheme.OnAccent;
    }
}

/// <summary>
/// Fullscreen five-second get-ready modal over a dimmed scrim. Centered 390×210 card;
/// Escape or clicking outside dismisses the overlay without touching the timer.
/// Only the explicit Cancel button resets back to idle.
/// </summary>
internal sealed class GetReadyForm : FullscreenOverlayForm
{
    private readonly RingControl _ring = new();
    private readonly Label _eyebrow;

    public event Action? CancelRequested;

    public GetReadyForm()
        : base(new Size(390, 210), "Get ready")
    {
        _ring.Location = new Point(32, 48);
        _ring.Size = new Size(54, 54);
        CardControls.Add(_ring);

        _eyebrow = new Label
        {
            Text = "GET READY",
            Location = new Point(104, 42),
            Size = new Size(240, 16),
            Font = FocusTheme.Ui(8.5f, FontStyle.Bold),
            ForeColor = FocusTheme.PauseAccent,
            BackColor = Color.Transparent,
        };
        CardControls.Add(_eyebrow);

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
        CardControls.Add(headline);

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
        CardControls.Add(detail);

        var cancel = FocusTheme.SecondaryButton("Cancel");
        cancel.Location = new Point(104, 126);
        cancel.Size = new Size(84, 28);
        cancel.Click += (_, _) =>
        {
            if (CancelRequested != null) CancelRequested.Invoke();
            else DismissOverlay();
        };
        CardControls.Add(cancel);

        var hint = new Label
        {
            Text = "Esc hides",
            Location = new Point(196, 132),
            Size = new Size(100, 18),
            Font = FocusTheme.Ui(8.5f),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
            Tag = ThemeRole.MutedText,
        };
        CardControls.Add(hint);

        ApplyOverlayTheme();
    }

    public void SetSeconds(int seconds) => _ring.Seconds = seconds;

    protected override Color GetAccentColor() => FocusTheme.PauseAccent;

    protected override void OnApplyCardTheme()
    {
        _eyebrow.ForeColor = FocusTheme.PauseAccent;
    }

    protected override void RequestDismiss()
    {
        // Scrim clicks and Escape only hide the get-ready overlay. The timer
        // keeps counting and begins work when the countdown reaches zero.
        DismissOverlay();
    }
}
