using System;
using System.Diagnostics;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Linq;
using System.Windows.Forms;
using Microsoft.Win32;

namespace FocusCore.WinForms;

/// <summary>
/// Stone &amp; Slate v2 tokens for the WinForms client. The theme is resolved
/// once at startup from the Windows app-mode preference; WinUI 3 and Mica are
/// visual references only and are not dependencies.
/// </summary>
internal static class FocusTheme
{
    private static readonly bool Dark = DetectDark();

    public static Color Bg => Dark ? Hex(0x0C0D10) : Hex(0xF6F5F2);
    public static Color Surface => Dark ? Hex(0x15171C) : Hex(0xFFFFFF);
    public static Color SurfaceSubtle => Dark ? Hex(0x1F222A) : Hex(0xECEAE4);
    public static Color Text => Dark ? Hex(0xF4F5F7) : Hex(0x1C1D20);
    public static Color TextMuted => Dark ? Hex(0x989DA8) : Hex(0x6B6D76);
    public static Color Primary => Dark ? Hex(0x8B9FD9) : Hex(0x4A5D80);
    public static Color PrimaryContainer => Dark ? Blend(Surface, Primary, 0.18) : Hex(0xE3E7F0);
    public static Color OnPrimary => Dark ? Hex(0x0C0F17) : Hex(0xFFFFFF);
    public static Color OnPrimaryContainer => Dark ? Hex(0xDCE4FA) : Hex(0x222E44);
    public static Color Outline => Dark ? Hex(0x23252B) : Hex(0xE2E0DA);
    public static Color OutlineStrong => Dark ? Hex(0x494B50) : Hex(0xA5A39C);
    public static Color BreakAccent => Dark ? Hex(0x5BB59C) : Hex(0x3D7A68);
    public static Color BreakSoft => Dark ? Blend(Surface, BreakAccent, 0.14) : Hex(0xE3EFEA);
    public static Color PauseAccent => Dark ? Hex(0xE0A952) : Hex(0xB07D2B);
    public static Color PauseSoft => Dark ? Blend(Surface, PauseAccent, 0.14) : Hex(0xF4ECDD);
    public static Color SuccessAccent => Dark ? Hex(0x5CB88A) : Hex(0x3B7A57);
    public static Color SuccessSoft => Dark ? Blend(Surface, SuccessAccent, 0.14) : Hex(0xE3EFE7);
    public static Color ErrorAccent => Dark ? Hex(0xE07878) : Hex(0xB54A44);
    public static Color ErrorSoft => Dark ? Blend(Surface, ErrorAccent, 0.14) : Hex(0xF5E4E3);
    public static Color MarkPaper => Hex(0xF6F5F2);

    private static readonly string UiFamilyName = DetectUiFamily();
    private static readonly string MonoFamilyName = DetectMonoFamily();

    public static Font Ui(float size, FontStyle style = FontStyle.Regular) =>
        new(UiFamilyName, size, style, GraphicsUnit.Point);

    public static Font Mono(float size, FontStyle style = FontStyle.Regular) =>
        new(MonoFamilyName, size, style, GraphicsUnit.Point);

    public static Color Hex(int rgb) =>
        Color.FromArgb(255, (rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF);

    public static Color Blend(Color from, Color to, double amount)
    {
        amount = Math.Clamp(amount, 0, 1);
        return Color.FromArgb(
            (int)(from.A + (to.A - from.A) * amount),
            (int)(from.R + (to.R - from.R) * amount),
            (int)(from.G + (to.G - from.G) * amount),
            (int)(from.B + (to.B - from.B) * amount));
    }

    public static GraphicsPath RoundedPath(Rectangle rect, int radius)
    {
        var path = new GraphicsPath();
        radius = Math.Max(0, Math.Min(radius, Math.Min(rect.Width, rect.Height) / 2));
        if (radius <= 0)
        {
            path.AddRectangle(rect);
            return path;
        }
        int d = radius * 2;
        path.AddArc(rect.X, rect.Y, d, d, 180, 90);
        path.AddArc(rect.Right - d, rect.Y, d, d, 270, 90);
        path.AddArc(rect.Right - d, rect.Bottom - d, d, d, 0, 90);
        path.AddArc(rect.X, rect.Bottom - d, d, d, 90, 90);
        path.CloseFigure();
        return path;
    }

    public static void FillRounded(Graphics g, Rectangle rect, int radius, Color color)
    {
        using var path = RoundedPath(rect, radius);
        using var brush = new SolidBrush(color);
        g.FillPath(brush, path);
    }

    public static void DrawRounded(Graphics g, Rectangle rect, int radius, Color color, float width = 1f)
    {
        using var path = RoundedPath(rect, radius);
        using var pen = new Pen(color, width);
        g.DrawPath(pen, path);
    }

    public static RoundedButton PrimaryButton(string text)
    {
        var button = new RoundedButton
        {
            Text = text,
            BackColor = Primary,
            ForeColor = OnPrimary,
        };
        button.FlatAppearance.MouseOverBackColor = Blend(Primary, Color.Black, 0.08);
        button.FlatAppearance.MouseDownBackColor = Blend(Primary, Color.Black, 0.16);
        return button;
    }

    public static RoundedButton SecondaryButton(string text)
    {
        var button = new RoundedButton
        {
            Text = text,
            BackColor = SurfaceSubtle,
            ForeColor = Text,
        };
        button.FlatAppearance.MouseOverBackColor = Blend(SurfaceSubtle, Primary, 0.08);
        button.FlatAppearance.MouseDownBackColor = Blend(SurfaceSubtle, Primary, 0.14);
        return button;
    }

    private static string DetectUiFamily()
    {
        try
        {
            var names = FontFamily.Families.Select(f => f.Name).ToHashSet(StringComparer.OrdinalIgnoreCase);
            if (names.Contains("Segoe UI Variable Text")) return "Segoe UI Variable Text";
            if (names.Contains("Segoe UI")) return "Segoe UI";
        }
        catch
        {
            // Fall through to the GDI default.
        }
        return FontFamily.GenericSansSerif.Name;
    }

    private static string DetectMonoFamily()
    {
        try
        {
            var names = FontFamily.Families.Select(f => f.Name).ToHashSet(StringComparer.OrdinalIgnoreCase);
            if (names.Contains("Cascadia Mono")) return "Cascadia Mono";
            if (names.Contains("Consolas")) return "Consolas";
        }
        catch
        {
            // Fall through to the GDI default.
        }
        return FontFamily.GenericMonospace.Name;
    }

    private static bool DetectDark()
    {
        try
        {
            using var key = Registry.CurrentUser.OpenSubKey(
                @"Software\Microsoft\Windows\CurrentVersion\Themes\Personalize");
            return key?.GetValue("AppsUseLightTheme") is int light && light == 0;
        }
        catch
        {
            return true;
        }
    }
}

// MARK: - Surfaces

internal class RoundedPanel : Panel
{
    public int CornerRadius { get; set; } = 8;
    public Color BorderColor { get; set; } = FocusTheme.Outline;
    public bool DrawBorder { get; set; } = true;

    public RoundedPanel()
    {
        DoubleBuffered = true;
        ResizeRedraw = true;
        BackColor = FocusTheme.Surface;
    }

    protected override void OnResize(EventArgs e)
    {
        base.OnResize(e);
        ApplyRegion();
    }

    private void ApplyRegion()
    {
        if (Width <= 0 || Height <= 0) return;
        using var path = FocusTheme.RoundedPath(new Rectangle(0, 0, Width, Height), CornerRadius);
        var old = Region;
        Region = new Region(path);
        old?.Dispose();
    }

    protected override void OnPaint(PaintEventArgs e)
    {
        base.OnPaint(e);
        if (!DrawBorder) return;
        e.Graphics.SmoothingMode = SmoothingMode.AntiAlias;
        FocusTheme.DrawRounded(
            e.Graphics,
            new Rectangle(0, 0, Math.Max(1, Width - 1), Math.Max(1, Height - 1)),
            CornerRadius,
            BorderColor);
    }
}

internal sealed class RoundedButton : Button
{
    public int CornerRadius { get; set; } = 4;

    public RoundedButton()
    {
        FlatStyle = FlatStyle.Flat;
        FlatAppearance.BorderSize = 0;
        UseVisualStyleBackColor = false;
        Cursor = Cursors.Hand;
        Font = FocusTheme.Ui(9.5f);
        ResizeRedraw = true;
    }

    protected override void OnResize(EventArgs e)
    {
        base.OnResize(e);
        if (Width <= 0 || Height <= 0) return;
        using var path = FocusTheme.RoundedPath(new Rectangle(0, 0, Width, Height), CornerRadius);
        var old = Region;
        Region = new Region(path);
        old?.Dispose();
    }
}

// MARK: - Small painted controls

internal sealed class Chip : Control
{
    private bool _hover;

    public bool Selected { get; set; }
    public bool FillWhenUnselected { get; set; } = true;
    public Color SelectedBack { get; set; } = FocusTheme.PrimaryContainer;
    public Color SelectedFore { get; set; } = FocusTheme.OnPrimaryContainer;
    public Color IdleBack { get; set; } = FocusTheme.SurfaceSubtle;
    public Color IdleFore { get; set; } = FocusTheme.TextMuted;
    public int CornerRadius { get; set; } = 5;

    public Chip()
    {
        SetStyle(
            ControlStyles.AllPaintingInWmPaint |
            ControlStyles.UserPaint |
            ControlStyles.OptimizedDoubleBuffer |
            ControlStyles.ResizeRedraw |
            ControlStyles.Selectable |
            ControlStyles.SupportsTransparentBackColor,
            true);
        BackColor = Color.Transparent;
        Font = FocusTheme.Ui(8.75f);
        Cursor = Cursors.Hand;
        TabStop = true;
        AccessibleRole = AccessibleRole.PushButton;
        Height = 22;
    }

    protected override void OnPaint(PaintEventArgs e)
    {
        e.Graphics.SmoothingMode = SmoothingMode.AntiAlias;
        Color back;
        Color fore;
        if (!Enabled)
        {
            back = Selected ? FocusTheme.Blend(SelectedBack, FocusTheme.Bg, 0.45) : Color.Transparent;
            fore = FocusTheme.TextMuted;
        }
        else if (Selected)
        {
            back = SelectedBack;
            fore = SelectedFore;
        }
        else if (_hover)
        {
            back = FocusTheme.Blend(IdleBack, FocusTheme.Primary, 0.10);
            fore = FocusTheme.Text;
        }
        else
        {
            back = FillWhenUnselected ? IdleBack : Color.Transparent;
            fore = IdleFore;
        }

        if (back.A > 0)
        {
            FocusTheme.FillRounded(e.Graphics, new Rectangle(0, 0, Width, Height), CornerRadius, back);
        }
        if (Focused)
        {
            FocusTheme.DrawRounded(
                e.Graphics,
                new Rectangle(0, 0, Math.Max(1, Width - 1), Math.Max(1, Height - 1)),
                CornerRadius,
                FocusTheme.Primary,
                1.2f);
        }
        TextRenderer.DrawText(
            e.Graphics,
            Text,
            Font,
            ClientRectangle,
            fore,
            TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter | TextFormatFlags.NoPadding);
    }

    protected override void OnKeyDown(KeyEventArgs e)
    {
        base.OnKeyDown(e);
        if (Enabled && (e.KeyCode == Keys.Space || e.KeyCode == Keys.Enter))
        {
            e.Handled = true;
            OnClick(EventArgs.Empty);
        }
    }

    protected override void OnGotFocus(EventArgs e) { base.OnGotFocus(e); Invalidate(); }
    protected override void OnLostFocus(EventArgs e) { base.OnLostFocus(e); Invalidate(); }

    protected override void OnMouseEnter(EventArgs e)
    {
        base.OnMouseEnter(e);
        _hover = true;
        Invalidate();
    }

    protected override void OnMouseLeave(EventArgs e)
    {
        base.OnMouseLeave(e);
        _hover = false;
        Invalidate();
    }

    protected override void OnMouseUp(MouseEventArgs e)
    {
        base.OnMouseUp(e);
        if (Enabled && e.Button == MouseButtons.Left && ClientRectangle.Contains(e.Location))
        {
            OnClick(EventArgs.Empty);
        }
    }
}

internal sealed class SegmentedControl : Control
{
    private string[] _items = Array.Empty<string>();

    public string[] Items
    {
        get => _items;
        set
        {
            _items = value ?? Array.Empty<string>();
            if (SelectedIndex >= _items.Length) SelectedIndex = 0;
            Invalidate();
        }
    }

    public int SelectedIndex { get; set; }
    public event EventHandler? SelectedIndexChanged;

    public SegmentedControl()
    {
        SetStyle(
            ControlStyles.AllPaintingInWmPaint |
            ControlStyles.UserPaint |
            ControlStyles.OptimizedDoubleBuffer |
            ControlStyles.ResizeRedraw |
            ControlStyles.Selectable |
            ControlStyles.SupportsTransparentBackColor,
            true);
        BackColor = Color.Transparent;
        Font = FocusTheme.Ui(9f);
        Height = 26;
        Width = 120;
        Cursor = Cursors.Hand;
        TabStop = true;
        AccessibleName = "Task filter";
        AccessibleRole = AccessibleRole.Grouping;
    }

    protected override void OnPaint(PaintEventArgs e)
    {
        var g = e.Graphics;
        g.SmoothingMode = SmoothingMode.AntiAlias;
        FocusTheme.FillRounded(g, new Rectangle(0, 0, Width, Height), 6, FocusTheme.SurfaceSubtle);
        if (Focused)
        {
            FocusTheme.DrawRounded(g, new Rectangle(0, 0, Width - 1, Height - 1), 6, FocusTheme.Primary, 1f);
        }
        if (_items.Length == 0) return;

        int innerWidth = Width - 4;
        int itemWidth = Math.Max(1, innerWidth / _items.Length);
        int selected = Math.Clamp(SelectedIndex, 0, _items.Length - 1);
        var thumb = new Rectangle(2 + selected * itemWidth, 2, itemWidth, Height - 4);
        FocusTheme.FillRounded(g, thumb, 4, FocusTheme.Surface);

        for (int i = 0; i < _items.Length; i++)
        {
            var rect = new Rectangle(2 + i * itemWidth, 2, itemWidth, Height - 4);
            var color = i == selected ? FocusTheme.Text : FocusTheme.TextMuted;
            TextRenderer.DrawText(
                g,
                _items[i],
                Font,
                rect,
                color,
                TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter | TextFormatFlags.NoPadding);
        }
    }

    protected override bool IsInputKey(Keys keyData) =>
        keyData is Keys.Left or Keys.Right || base.IsInputKey(keyData);

    protected override void OnKeyDown(KeyEventArgs e)
    {
        base.OnKeyDown(e);
        if (_items.Length == 0) return;
        if (e.KeyCode == Keys.Left || e.KeyCode == Keys.Right)
        {
            int next = e.KeyCode == Keys.Right
                ? Math.Min(_items.Length - 1, SelectedIndex + 1)
                : Math.Max(0, SelectedIndex - 1);
            if (next != SelectedIndex)
            {
                SelectedIndex = next;
                Invalidate();
                SelectedIndexChanged?.Invoke(this, EventArgs.Empty);
            }
            e.Handled = true;
        }
    }

    protected override void OnGotFocus(EventArgs e) { base.OnGotFocus(e); Invalidate(); }
    protected override void OnLostFocus(EventArgs e) { base.OnLostFocus(e); Invalidate(); }

    protected override void OnMouseUp(MouseEventArgs e)
    {
        base.OnMouseUp(e);
        if (_items.Length == 0 || e.Button != MouseButtons.Left) return;
        int itemWidth = Math.Max(1, (Width - 4) / _items.Length);
        int index = Math.Clamp((e.X - 2) / itemWidth, 0, _items.Length - 1);
        if (index != SelectedIndex)
        {
            SelectedIndex = index;
            Invalidate();
            SelectedIndexChanged?.Invoke(this, EventArgs.Empty);
        }
    }
}

internal sealed class SyncChip : Control
{
    private string _label = "Local only";
    private Color _dotColor = FocusTheme.TextMuted;

    public string Label
    {
        get => _label;
        set { _label = value; Invalidate(); }
    }

    public Color DotColor
    {
        get => _dotColor;
        set { _dotColor = value; Invalidate(); }
    }

    public SyncChip()
    {
        SetStyle(
            ControlStyles.AllPaintingInWmPaint |
            ControlStyles.UserPaint |
            ControlStyles.OptimizedDoubleBuffer |
            ControlStyles.ResizeRedraw |
            ControlStyles.Selectable |
            ControlStyles.SupportsTransparentBackColor,
            true);
        BackColor = Color.Transparent;
        Font = FocusTheme.Ui(8.75f);
        Cursor = Cursors.Hand;
        TabStop = true;
        AccessibleName = "Sync status";
        AccessibleRole = AccessibleRole.PushButton;
        Size = new Size(92, 26);
    }

    protected override void OnPaint(PaintEventArgs e)
    {
        e.Graphics.SmoothingMode = SmoothingMode.AntiAlias;
        FocusTheme.FillRounded(e.Graphics, new Rectangle(0, 0, Width, Height), 6, FocusTheme.SurfaceSubtle);
        if (Focused)
        {
            FocusTheme.DrawRounded(e.Graphics, new Rectangle(0, 0, Width - 1, Height - 1), 6, FocusTheme.Primary, 1f);
        }
        using (var brush = new SolidBrush(_dotColor))
        {
            e.Graphics.FillEllipse(brush, 8, Height / 2 - 3, 6, 6);
        }
        TextRenderer.DrawText(
            e.Graphics,
            _label,
            Font,
            new Rectangle(19, 0, Width - 23, Height),
            FocusTheme.TextMuted,
            TextFormatFlags.Left | TextFormatFlags.VerticalCenter | TextFormatFlags.EndEllipsis | TextFormatFlags.NoPadding);
    }

    protected override void OnKeyDown(KeyEventArgs e)
    {
        base.OnKeyDown(e);
        if (e.KeyCode == Keys.Space || e.KeyCode == Keys.Enter)
        {
            e.Handled = true;
            OnClick(EventArgs.Empty);
        }
    }

    protected override void OnGotFocus(EventArgs e) { base.OnGotFocus(e); Invalidate(); }
    protected override void OnLostFocus(EventArgs e) { base.OnLostFocus(e); Invalidate(); }

    protected override void OnMouseUp(MouseEventArgs e)
    {
        base.OnMouseUp(e);
        if (e.Button == MouseButtons.Left && ClientRectangle.Contains(e.Location))
        {
            OnClick(EventArgs.Empty);
        }
    }
}

internal sealed class StatusDot : Control
{
    private readonly System.Windows.Forms.Timer _timer = new() { Interval = 65 };
    private readonly Stopwatch _watch = Stopwatch.StartNew();
    private bool _breathing;
    private Color _dotColor = FocusTheme.Primary;

    public Color DotColor
    {
        get => _dotColor;
        set { _dotColor = value; Invalidate(); }
    }

    public bool Breathing
    {
        get => _breathing;
        set
        {
            bool next = value && SystemInformation.UIEffectsEnabled;
            if (_breathing == next) return;
            _breathing = next;
            if (next)
            {
                _watch.Restart();
                _timer.Start();
            }
            else
            {
                _timer.Stop();
            }
            Invalidate();
        }
    }

    public StatusDot()
    {
        SetStyle(
            ControlStyles.AllPaintingInWmPaint |
            ControlStyles.UserPaint |
            ControlStyles.OptimizedDoubleBuffer |
            ControlStyles.ResizeRedraw |
            ControlStyles.SupportsTransparentBackColor,
            true);
        BackColor = Color.Transparent;
        Size = new Size(7, 7);
        _timer.Tick += (_, _) => Invalidate();
    }

    protected override void OnPaint(PaintEventArgs e)
    {
        e.Graphics.SmoothingMode = SmoothingMode.AntiAlias;
        double opacity = 1.0;
        if (_breathing)
        {
            double phase = (_watch.Elapsed.TotalSeconds % 2.6) / 2.6;
            opacity = 0.40 + 0.55 * (0.5 + 0.5 * Math.Cos(2 * Math.PI * phase));
        }
        int alpha = (int)Math.Clamp(255 * opacity, 0, 255);
        using var brush = new SolidBrush(Color.FromArgb(alpha, DotColor));
        e.Graphics.FillEllipse(brush, 0, 0, Width - 1, Height - 1);
    }

    protected override void Dispose(bool disposing)
    {
        if (disposing)
        {
            _timer.Stop();
            _timer.Dispose();
        }
        base.Dispose(disposing);
    }
}

internal sealed class ProgressLine : Control
{
    private readonly System.Windows.Forms.Timer _anim = new() { Interval = 20 };
    private double _fraction;
    private double _displayFraction;

    public double Fraction
    {
        get => _fraction;
        set
        {
            double next = Math.Clamp(value, 0, 1);
            if (Math.Abs(next - _fraction) < 0.0005) return;
            _fraction = next;
            if (!SystemInformation.UIEffectsEnabled || next == 0)
            {
                _displayFraction = next;
                _anim.Stop();
                Invalidate();
            }
            else if (!_anim.Enabled)
            {
                _anim.Start();
            }
        }
    }

    public Color FillColor { get; set; } = FocusTheme.Primary;
    public Color TrackColor { get; set; } = FocusTheme.SurfaceSubtle;

    public ProgressLine()
    {
        SetStyle(
            ControlStyles.AllPaintingInWmPaint |
            ControlStyles.UserPaint |
            ControlStyles.OptimizedDoubleBuffer |
            ControlStyles.ResizeRedraw |
            ControlStyles.SupportsTransparentBackColor,
            true);
        BackColor = Color.Transparent;
        Height = 3;
        _anim.Tick += (_, _) =>
        {
            double delta = _fraction - _displayFraction;
            if (Math.Abs(delta) < 0.003)
            {
                _displayFraction = _fraction;
                _anim.Stop();
            }
            else
            {
                _displayFraction += delta * 0.25;
            }
            Invalidate();
        };
    }

    protected override void OnPaint(PaintEventArgs e)
    {
        e.Graphics.SmoothingMode = SmoothingMode.AntiAlias;
        FocusTheme.FillRounded(e.Graphics, new Rectangle(0, 0, Width, Height), 2, TrackColor);
        int fillWidth = (int)Math.Round(Width * _displayFraction);
        if (fillWidth <= 0) return;
        fillWidth = Math.Max(Math.Min(Height, Width), fillWidth);
        FocusTheme.FillRounded(e.Graphics, new Rectangle(0, 0, fillWidth, Height), 2, FillColor);
    }

    protected override void Dispose(bool disposing)
    {
        if (disposing)
        {
            _anim.Stop();
            _anim.Dispose();
        }
        base.Dispose(disposing);
    }
}

internal sealed class FocusMarkControl : Control
{
    public FocusMarkControl()
    {
        SetStyle(
            ControlStyles.AllPaintingInWmPaint |
            ControlStyles.UserPaint |
            ControlStyles.OptimizedDoubleBuffer |
            ControlStyles.ResizeRedraw |
            ControlStyles.SupportsTransparentBackColor,
            true);
        BackColor = Color.Transparent;
        Size = new Size(24, 24);
    }

    protected override void OnPaint(PaintEventArgs e)
    {
        var g = e.Graphics;
        g.SmoothingMode = SmoothingMode.AntiAlias;
        FocusTheme.FillRounded(g, ClientRectangle, 7, FocusTheme.Primary);

        float inset = Width * 0.24f;
        var ring = new RectangleF(inset, inset, Width - inset * 2, Height - inset * 2);
        using (var pen = new Pen(FocusTheme.MarkPaper, Math.Max(1.4f, Width * 0.075f)))
        {
            pen.StartCap = LineCap.Round;
            pen.EndCap = LineCap.Round;
            g.DrawArc(pen, ring, -90, 259);
        }
        using var brush = new SolidBrush(FocusTheme.MarkPaper);
        float dot = Math.Max(2f, Width * 0.11f);
        g.FillEllipse(brush, (Width - dot) / 2f, (Height - dot) / 2f, dot, dot);
    }
}

internal sealed class RingControl : Control
{
    private readonly System.Windows.Forms.Timer _anim = new() { Interval = 25 };
    private int _seconds = 5;
    private double _targetProgress;
    private double _displayProgress;

    public int Seconds
    {
        get => _seconds;
        set
        {
            int next = Math.Clamp(value, 1, 5);
            if (next == _seconds) return;
            _seconds = next;
            _targetProgress = (5 - _seconds) / 4.0;
            if (!SystemInformation.UIEffectsEnabled)
            {
                _displayProgress = _targetProgress;
                _anim.Stop();
            }
            else if (!_anim.Enabled)
            {
                _anim.Start();
            }
            Invalidate();
        }
    }

    public Color Accent { get; set; } = FocusTheme.PauseAccent;

    public RingControl()
    {
        SetStyle(
            ControlStyles.AllPaintingInWmPaint |
            ControlStyles.UserPaint |
            ControlStyles.OptimizedDoubleBuffer |
            ControlStyles.ResizeRedraw |
            ControlStyles.SupportsTransparentBackColor,
            true);
        BackColor = Color.Transparent;
        Size = new Size(46, 46);
        Font = FocusTheme.Mono(10f, FontStyle.Bold);
        _anim.Tick += (_, _) =>
        {
            double delta = _targetProgress - _displayProgress;
            if (Math.Abs(delta) < 0.005)
            {
                _displayProgress = _targetProgress;
                _anim.Stop();
            }
            else
            {
                _displayProgress += delta * 0.22;
            }
            Invalidate();
        };
    }

    protected override void OnPaint(PaintEventArgs e)
    {
        var g = e.Graphics;
        g.SmoothingMode = SmoothingMode.AntiAlias;
        float stroke = 3.5f;
        var rect = new RectangleF(stroke, stroke, Width - stroke * 2 - 1, Height - stroke * 2 - 1);
        using (var track = new Pen(FocusTheme.SurfaceSubtle, stroke))
        {
            g.DrawEllipse(track, rect);
        }
        using (var pen = new Pen(Accent, stroke))
        {
            pen.StartCap = LineCap.Round;
            pen.EndCap = LineCap.Round;
            g.DrawArc(pen, rect, -90, (float)Math.Max(6, 360 * _displayProgress));
        }
        TextRenderer.DrawText(
            g,
            _seconds.ToString(),
            Font,
            ClientRectangle,
            FocusTheme.Text,
            TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter | TextFormatFlags.NoPadding);
    }

    protected override void Dispose(bool disposing)
    {
        if (disposing)
        {
            _anim.Stop();
            _anim.Dispose();
        }
        base.Dispose(disposing);
    }
}

internal sealed class ToggleSwitch : Control
{
    private readonly System.Windows.Forms.Timer _anim = new() { Interval = 18 };
    private bool _checked;
    private double _knobProgress;

    public bool Checked
    {
        get => _checked;
        set
        {
            if (_checked == value) return;
            _checked = value;
            if (!SystemInformation.UIEffectsEnabled)
            {
                _knobProgress = _checked ? 1.0 : 0.0;
                _anim.Stop();
                Invalidate();
            }
            else if (!_anim.Enabled)
            {
                _anim.Start();
            }
            CheckedChanged?.Invoke(this, EventArgs.Empty);
        }
    }

    public event EventHandler? CheckedChanged;

    public ToggleSwitch()
    {
        SetStyle(
            ControlStyles.AllPaintingInWmPaint |
            ControlStyles.UserPaint |
            ControlStyles.OptimizedDoubleBuffer |
            ControlStyles.ResizeRedraw |
            ControlStyles.Selectable |
            ControlStyles.SupportsTransparentBackColor,
            true);
        BackColor = Color.Transparent;
        Size = new Size(38, 20);
        Cursor = Cursors.Hand;
        TabStop = true;
        AccessibleRole = AccessibleRole.CheckButton;
        _anim.Tick += (_, _) =>
        {
            double target = _checked ? 1.0 : 0.0;
            double delta = target - _knobProgress;
            if (Math.Abs(delta) < 0.02)
            {
                _knobProgress = target;
                _anim.Stop();
            }
            else
            {
                _knobProgress += delta * 0.35;
            }
            Invalidate();
        };
    }

    protected override void OnPaint(PaintEventArgs e)
    {
        var g = e.Graphics;
        g.SmoothingMode = SmoothingMode.AntiAlias;
        Color track = FocusTheme.Blend(FocusTheme.OutlineStrong, FocusTheme.Primary, _knobProgress);
        FocusTheme.FillRounded(g, new Rectangle(0, 0, Width, Height), Height / 2, track);
        if (Focused)
        {
            FocusTheme.DrawRounded(g, new Rectangle(0, 0, Width - 1, Height - 1), Height / 2, FocusTheme.Primary, 1.2f);
        }
        int knob = Height - 6;
        int minX = 3;
        int maxX = Width - knob - 3;
        float x = (float)(minX + (maxX - minX) * _knobProgress);
        using var brush = new SolidBrush(_checked ? FocusTheme.OnPrimary : FocusTheme.Surface);
        g.FillEllipse(brush, x, 3, knob, knob);
    }

    protected override void OnKeyDown(KeyEventArgs e)
    {
        base.OnKeyDown(e);
        if (e.KeyCode == Keys.Space || e.KeyCode == Keys.Enter)
        {
            e.Handled = true;
            Checked = !Checked;
        }
    }

    protected override void OnGotFocus(EventArgs e) { base.OnGotFocus(e); Invalidate(); }
    protected override void OnLostFocus(EventArgs e) { base.OnLostFocus(e); Invalidate(); }

    protected override void OnMouseUp(MouseEventArgs e)
    {
        base.OnMouseUp(e);
        if (e.Button == MouseButtons.Left && ClientRectangle.Contains(e.Location))
        {
            Checked = !Checked;
        }
    }

    protected override void Dispose(bool disposing)
    {
        if (disposing)
        {
            _anim.Stop();
            _anim.Dispose();
        }
        base.Dispose(disposing);
    }
}
