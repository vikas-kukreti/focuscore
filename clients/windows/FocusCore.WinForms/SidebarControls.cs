using System;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Windows.Forms;

namespace FocusCore.WinForms;

internal enum SidebarDestination
{
    Today = 0,
    Inbox = 1,
    Calendar = 2,
    Pomodoro = 3,
    Settings = 4,
}

internal sealed class SidebarNavButton : Control
{
    private readonly Font _normalFont;
    private readonly Font _selectedFont;
    private readonly Font _countFont;
    private bool _hover;
    private bool _selected;
    private bool _collapsed;
    private int? _count;
    private bool _showActiveDot;
    private Color? _activeDotColor;

    public SidebarDestination Destination { get; }

    public bool Selected
    {
        get => _selected;
        set { if (_selected != value) { _selected = value; Invalidate(); } }
    }

    public bool Collapsed
    {
        get => _collapsed;
        set { if (_collapsed != value) { _collapsed = value; Invalidate(); } }
    }

    public int? Count
    {
        get => _count;
        set { if (_count != value) { _count = value; Invalidate(); } }
    }

    public bool ShowActiveDot
    {
        get => _showActiveDot;
        set { if (_showActiveDot != value) { _showActiveDot = value; Invalidate(); } }
    }

    public Color ActiveDotColor
    {
        get => _activeDotColor ?? FocusTheme.Primary;
        set { if (_activeDotColor != value) { _activeDotColor = value; Invalidate(); } }
    }

    public SidebarNavButton(SidebarDestination destination, string title)
    {
        Destination = destination;
        Text = title;
        SetStyle(
            ControlStyles.AllPaintingInWmPaint |
            ControlStyles.UserPaint |
            ControlStyles.OptimizedDoubleBuffer |
            ControlStyles.ResizeRedraw |
            ControlStyles.Selectable |
            ControlStyles.SupportsTransparentBackColor,
            true);
        BackColor = Color.Transparent;
        Cursor = Cursors.Hand;
        TabStop = true;
        AccessibleName = title;
        AccessibleRole = AccessibleRole.ListItem;
        _normalFont = FocusTheme.Ui(9.5f);
        _selectedFont = FocusTheme.Ui(9.5f, FontStyle.Bold);
        _countFont = FocusTheme.Mono(8.5f, FontStyle.Bold);
        Size = new Size(196, 34);
    }

    private int S(int px) => LogicalToDeviceUnits(px);

    protected override void OnPaint(PaintEventArgs e)
    {
        var g = e.Graphics;
        g.SmoothingMode = SmoothingMode.AntiAlias;
        g.TextRenderingHint = System.Drawing.Text.TextRenderingHint.ClearTypeGridFit;

        bool hc = FocusTheme.IsHighContrast;
        Color back = Color.Transparent;
        Color iconColor;
        Color textColor;
        Color countColor;

        if (_selected)
        {
            back = hc ? SystemColors.Highlight : FocusTheme.PrimaryContainer;
            iconColor = hc ? SystemColors.HighlightText : FocusTheme.Primary;
            textColor = hc ? SystemColors.HighlightText : FocusTheme.OnPrimaryContainer;
            countColor = hc ? SystemColors.HighlightText : FocusTheme.Primary;
        }
        else if (_hover)
        {
            back = hc ? SystemColors.Control : FocusTheme.SurfaceSubtle;
            iconColor = FocusTheme.Text;
            textColor = FocusTheme.Text;
            countColor = FocusTheme.TextMuted;
        }
        else
        {
            iconColor = FocusTheme.TextMuted;
            textColor = FocusTheme.Text;
            countColor = FocusTheme.TextMuted;
        }

        int radius = S(8);
        var bounds = new Rectangle(0, 0, Width, Height);
        if (back.A > 0)
        {
            FocusTheme.FillRounded(g, bounds, radius, back);
        }

        if (Focused)
        {
            FocusTheme.DrawRounded(
                g,
                new Rectangle(0, 0, Math.Max(1, Width - 1), Math.Max(1, Height - 1)),
                radius,
                FocusTheme.Primary,
                1.4f);
        }
        else if (hc && (_selected || _hover))
        {
            FocusTheme.DrawRounded(
                g,
                new Rectangle(0, 0, Math.Max(1, Width - 1), Math.Max(1, Height - 1)),
                radius,
                FocusTheme.OutlineStrong,
                1f);
        }

        int iconSize = S(15);
        if (_collapsed)
        {
            var iconRect = new Rectangle(
                (Width - iconSize) / 2,
                (Height - iconSize) / 2,
                iconSize,
                iconSize);
            DrawDestinationIcon(g, Destination, iconRect, iconColor, Math.Max(1.3f, S(15) / 10f));

            if (_showActiveDot)
            {
                int dot = S(6);
                using var dotBrush = new SolidBrush(ActiveDotColor);
                g.FillEllipse(dotBrush, Width - dot - S(6), S(6), dot, dot);
            }
            return;
        }

        int leftPad = S(10);
        int rightPad = S(10);
        var iconBox = new Rectangle(leftPad, (Height - iconSize) / 2, iconSize, iconSize);
        DrawDestinationIcon(g, Destination, iconBox, iconColor, Math.Max(1.3f, S(15) / 10f));

        int reservedRight = rightPad;
        if (_showActiveDot)
        {
            int dot = S(7);
            reservedRight += dot + S(6);
            using var dotBrush = new SolidBrush(ActiveDotColor);
            g.FillEllipse(dotBrush, Width - rightPad - dot, (Height - dot) / 2, dot, dot);
        }
        else if (_count is int countVal)
        {
            string countText = countVal.ToString();
            int countW = Math.Max(S(18), TextRenderer.MeasureText(g, countText, _countFont).Width + S(4));
            reservedRight += countW + S(4);
            var countRect = new Rectangle(Width - rightPad - countW, 0, countW, Height);
            TextRenderer.DrawText(
                g,
                countText,
                _countFont,
                countRect,
                countColor,
                TextFormatFlags.Right | TextFormatFlags.VerticalCenter | TextFormatFlags.NoPadding);
        }

        int textLeft = iconBox.Right + S(9);
        var labelRect = new Rectangle(textLeft, 0, Math.Max(10, Width - reservedRight - textLeft), Height);
        TextRenderer.DrawText(
            g,
            Text,
            _selected ? _selectedFont : _normalFont,
            labelRect,
            textColor,
            TextFormatFlags.Left | TextFormatFlags.VerticalCenter | TextFormatFlags.EndEllipsis | TextFormatFlags.NoPrefix);
    }

    internal static void DrawDestinationIcon(Graphics g, SidebarDestination dest, Rectangle rect, Color color, float stroke)
    {
        using var pen = new Pen(color, stroke)
        {
            StartCap = LineCap.Round,
            EndCap = LineCap.Round,
            LineJoin = LineJoin.Round,
        };
        float x = rect.Left;
        float y = rect.Top;
        float w = rect.Width;
        float h = rect.Height;
        float cx = x + w / 2f;
        float cy = y + h / 2f;

        switch (dest)
        {
            case SidebarDestination.Today:
            {
                float r = w * 0.22f;
                g.DrawEllipse(pen, cx - r, cy - r, r * 2f, r * 2f);
                float inner = w * 0.34f;
                float outer = w * 0.48f;
                for (int i = 0; i < 8; i++)
                {
                    double ang = i * Math.PI / 4.0;
                    float cos = (float)Math.Cos(ang);
                    float sin = (float)Math.Sin(ang);
                    g.DrawLine(pen, cx + cos * inner, cy + sin * inner, cx + cos * outer, cy + sin * outer);
                }
                break;
            }
            case SidebarDestination.Inbox:
            {
                float left = x + w * 0.12f;
                float right = x + w * 0.88f;
                float top = y + h * 0.18f;
                float midY = y + h * 0.58f;
                float bottom = y + h * 0.84f;
                g.DrawLines(pen, new[]
                {
                    new PointF(left + w * 0.10f, top),
                    new PointF(right - w * 0.10f, top),
                    new PointF(right, midY),
                    new PointF(right, bottom),
                    new PointF(left, bottom),
                    new PointF(left, midY),
                    new PointF(left + w * 0.10f, top),
                });
                g.DrawLines(pen, new[]
                {
                    new PointF(left, midY),
                    new PointF(cx - w * 0.14f, midY),
                    new PointF(cx - w * 0.08f, midY + h * 0.11f),
                    new PointF(cx + w * 0.08f, midY + h * 0.11f),
                    new PointF(cx + w * 0.14f, midY),
                    new PointF(right, midY),
                });
                break;
            }
            case SidebarDestination.Calendar:
            {
                var box = new RectangleF(x + w * 0.12f, y + h * 0.20f, w * 0.76f, h * 0.68f);
                g.DrawRectangle(pen, box.X, box.Y, box.Width, box.Height);
                g.DrawLine(pen, box.Left, y + h * 0.42f, box.Right, y + h * 0.42f);
                g.DrawLine(pen, x + w * 0.34f, y + h * 0.10f, x + w * 0.34f, y + h * 0.27f);
                g.DrawLine(pen, x + w * 0.66f, y + h * 0.10f, x + w * 0.66f, y + h * 0.27f);
                break;
            }
            case SidebarDestination.Pomodoro:
            {
                float r = w * 0.36f;
                float clockY = cy + h * 0.05f;
                g.DrawEllipse(pen, cx - r, clockY - r, r * 2f, r * 2f);
                g.DrawLine(pen, cx - w * 0.12f, y + h * 0.08f, cx + w * 0.12f, y + h * 0.08f);
                g.DrawLine(pen, cx, y + h * 0.08f, cx, clockY - r);
                g.DrawLine(pen, cx, clockY, cx, clockY - r * 0.56f);
                g.DrawLine(pen, cx, clockY, cx + r * 0.46f, clockY + r * 0.18f);
                break;
            }
            case SidebarDestination.Settings:
            {
                float rInner = w * 0.16f;
                float rOuter = w * 0.32f;
                float tip = w * 0.46f;
                g.DrawEllipse(pen, cx - rInner, cy - rInner, rInner * 2f, rInner * 2f);
                g.DrawEllipse(pen, cx - rOuter, cy - rOuter, rOuter * 2f, rOuter * 2f);
                for (int i = 0; i < 8; i++)
                {
                    double ang = i * Math.PI / 4.0;
                    float cos = (float)Math.Cos(ang);
                    float sin = (float)Math.Sin(ang);
                    g.DrawLine(pen, cx + cos * rOuter, cy + sin * rOuter, cx + cos * tip, cy + sin * tip);
                }
                break;
            }
        }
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
    protected override void OnMouseEnter(EventArgs e) { base.OnMouseEnter(e); _hover = true; Invalidate(); }
    protected override void OnMouseLeave(EventArgs e) { base.OnMouseLeave(e); _hover = false; Invalidate(); }

    protected override void OnMouseUp(MouseEventArgs e)
    {
        base.OnMouseUp(e);
        if (e.Button == MouseButtons.Left && ClientRectangle.Contains(e.Location))
        {
            OnClick(EventArgs.Empty);
        }
    }

    protected override void Dispose(bool disposing)
    {
        if (disposing)
        {
            _normalFont.Dispose();
            _selectedFont.Dispose();
            _countFont.Dispose();
        }
        base.Dispose(disposing);
    }
}

internal sealed class SidebarCollapseButton : Control
{
    private bool _hover;
    private bool _collapsed;

    public bool Collapsed
    {
        get => _collapsed;
        set { if (_collapsed != value) { _collapsed = value; Invalidate(); } }
    }

    public SidebarCollapseButton()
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
        Cursor = Cursors.Hand;
        TabStop = true;
        AccessibleRole = AccessibleRole.PushButton;
        AccessibleName = "Toggle sidebar";
        Size = new Size(28, 28);
    }

    private int S(int px) => LogicalToDeviceUnits(px);

    protected override void OnPaint(PaintEventArgs e)
    {
        var g = e.Graphics;
        g.SmoothingMode = SmoothingMode.AntiAlias;

        if (_hover)
        {
            FocusTheme.FillRounded(g, ClientRectangle, S(6), FocusTheme.SurfaceSubtle);
        }
        if (Focused || (FocusTheme.IsHighContrast && _hover))
        {
            FocusTheme.DrawRounded(
                g,
                new Rectangle(0, 0, Math.Max(1, Width - 1), Math.Max(1, Height - 1)),
                S(6),
                Focused ? FocusTheme.Primary : FocusTheme.OutlineStrong,
                Focused ? 1.3f : 1f);
        }

        Color ink = _hover || FocusTheme.IsHighContrast ? FocusTheme.Text : FocusTheme.TextMuted;
        using var pen = new Pen(ink, Math.Max(1.3f, S(13) / 10f))
        {
            StartCap = LineCap.Round,
            EndCap = LineCap.Round,
            LineJoin = LineJoin.Round,
        };

        float padX = Width * 0.22f;
        float padY = Height * 0.25f;
        float w = Width - padX * 2f;
        float h = Height - padY * 2f;
        g.DrawRectangle(pen, padX, padY, w, h);
        float splitX = padX + w * (_collapsed ? 0.34f : 0.38f);
        g.DrawLine(pen, splitX, padY, splitX, padY + h);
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
    protected override void OnMouseEnter(EventArgs e) { base.OnMouseEnter(e); _hover = true; Invalidate(); }
    protected override void OnMouseLeave(EventArgs e) { base.OnMouseLeave(e); _hover = false; Invalidate(); }

    protected override void OnMouseUp(MouseEventArgs e)
    {
        base.OnMouseUp(e);
        if (e.Button == MouseButtons.Left && ClientRectangle.Contains(e.Location))
        {
            OnClick(EventArgs.Empty);
        }
    }
}

internal sealed class SidebarTimerCard : Control
{
    private readonly Font _statusFont;
    private readonly Font _clockFont;
    private readonly Font _compactClockFont;
    private readonly Font _taskFont;
    private bool _hover;

    private string _statusText = "READY";
    private string _clockText = "25:00";
    private string _subtitleText = "No active task";
    private Color? _statusColor;
    private bool _isIdle = true;
    private bool _collapsed;

    public string StatusText
    {
        get => _statusText;
        set { if (_statusText != value) { _statusText = value; Invalidate(); } }
    }

    public string ClockText
    {
        get => _clockText;
        set { if (_clockText != value) { _clockText = value; Invalidate(); } }
    }

    public string SubtitleText
    {
        get => _subtitleText;
        set { if (_subtitleText != value) { _subtitleText = value; Invalidate(); } }
    }

    public Color StatusColor
    {
        get => _statusColor ?? FocusTheme.TextMuted;
        set { if (_statusColor != value) { _statusColor = value; Invalidate(); } }
    }

    public bool IsIdle
    {
        get => _isIdle;
        set { if (_isIdle != value) { _isIdle = value; Invalidate(); } }
    }

    public bool Collapsed
    {
        get => _collapsed;
        set { if (_collapsed != value) { _collapsed = value; Invalidate(); } }
    }

    public SidebarTimerCard()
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
        Cursor = Cursors.Hand;
        TabStop = true;
        AccessibleRole = AccessibleRole.PushButton;
        AccessibleName = "Open Pomodoro timer";
        _statusFont = FocusTheme.Ui(7.75f, FontStyle.Bold);
        _clockFont = FocusTheme.Mono(10.5f, FontStyle.Bold);
        _compactClockFont = FocusTheme.Mono(8.5f, FontStyle.Bold);
        _taskFont = FocusTheme.Ui(8.75f);
        Size = new Size(196, 56);
    }

    private int S(int px) => LogicalToDeviceUnits(px);

    protected override void OnPaint(PaintEventArgs e)
    {
        var g = e.Graphics;
        g.SmoothingMode = SmoothingMode.AntiAlias;
        g.TextRenderingHint = System.Drawing.Text.TextRenderingHint.ClearTypeGridFit;

        int radius = S(8);
        Color bg = _hover
            ? FocusTheme.Blend(FocusTheme.Surface, FocusTheme.Primary, FocusTheme.IsDark ? 0.08 : 0.05)
            : FocusTheme.Surface;
        FocusTheme.FillRounded(g, ClientRectangle, radius, bg);

        Color border = Focused
            ? FocusTheme.Primary
            : (FocusTheme.IsHighContrast ? FocusTheme.OutlineStrong : FocusTheme.Outline);
        FocusTheme.DrawRounded(
            g,
            new Rectangle(0, 0, Math.Max(1, Width - 1), Math.Max(1, Height - 1)),
            radius,
            border,
            Focused ? 1.3f : 1f);

        if (_collapsed)
        {
            int dot = S(7);
            using (var dotBrush = new SolidBrush(StatusColor))
            {
                g.FillEllipse(dotBrush, (Width - dot) / 2, S(8), dot, dot);
            }
            var compactRect = new Rectangle(S(2), S(18), Math.Max(10, Width - S(4)), Height - S(22));
            TextRenderer.DrawText(
                g,
                _clockText,
                _compactClockFont,
                compactRect,
                _isIdle ? FocusTheme.TextMuted : FocusTheme.Text,
                TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter | TextFormatFlags.NoPadding);
            return;
        }

        int padX = S(10);
        int dotSize = S(7);
        int topY = S(9);
        using (var brush = new SolidBrush(StatusColor))
        {
            g.FillEllipse(brush, padX, topY + S(5), dotSize, dotSize);
        }

        int clockW = Math.Max(S(50), TextRenderer.MeasureText(g, _clockText, _clockFont).Width + S(4));
        var clockRect = new Rectangle(Width - padX - clockW, topY - S(1), clockW, S(18));
        TextRenderer.DrawText(
            g,
            _clockText,
            _clockFont,
            clockRect,
            _isIdle ? FocusTheme.TextMuted : FocusTheme.Text,
            TextFormatFlags.Right | TextFormatFlags.VerticalCenter | TextFormatFlags.NoPadding);

        int statusLeft = padX + dotSize + S(6);
        var statusRect = new Rectangle(statusLeft, topY, Math.Max(10, clockRect.Left - statusLeft - S(4)), S(16));
        TextRenderer.DrawText(
            g,
            _statusText,
            _statusFont,
            statusRect,
            StatusColor,
            TextFormatFlags.Left | TextFormatFlags.VerticalCenter | TextFormatFlags.EndEllipsis | TextFormatFlags.NoPrefix);

        var subRect = new Rectangle(padX, S(29), Math.Max(10, Width - padX * 2), S(18));
        TextRenderer.DrawText(
            g,
            _subtitleText,
            _taskFont,
            subRect,
            _isIdle ? FocusTheme.TextMuted : FocusTheme.Text,
            TextFormatFlags.Left | TextFormatFlags.VerticalCenter | TextFormatFlags.EndEllipsis | TextFormatFlags.NoPrefix);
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
    protected override void OnMouseEnter(EventArgs e) { base.OnMouseEnter(e); _hover = true; Invalidate(); }
    protected override void OnMouseLeave(EventArgs e) { base.OnMouseLeave(e); _hover = false; Invalidate(); }

    protected override void OnMouseUp(MouseEventArgs e)
    {
        base.OnMouseUp(e);
        if (e.Button == MouseButtons.Left && ClientRectangle.Contains(e.Location))
        {
            OnClick(EventArgs.Empty);
        }
    }

    protected override void Dispose(bool disposing)
    {
        if (disposing)
        {
            _statusFont.Dispose();
            _clockFont.Dispose();
            _compactClockFont.Dispose();
            _taskFont.Dispose();
        }
        base.Dispose(disposing);
    }
}

internal sealed class SidebarSyncButton : Control
{
    private readonly Font _font;
    private bool _hover;
    private bool _collapsed;
    private string _label = "Local only";
    private Color? _dotColor;

    public string Label
    {
        get => _label;
        set { if (_label != value) { _label = value; Invalidate(); } }
    }

    public Color DotColor
    {
        get => _dotColor ?? FocusTheme.TextMuted;
        set { if (_dotColor != value) { _dotColor = value; Invalidate(); } }
    }

    public bool Collapsed
    {
        get => _collapsed;
        set { if (_collapsed != value) { _collapsed = value; Invalidate(); } }
    }

    public SidebarSyncButton()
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
        Cursor = Cursors.Hand;
        TabStop = true;
        AccessibleRole = AccessibleRole.PushButton;
        AccessibleName = "Sync status. Open Settings";
        _font = FocusTheme.Ui(8.5f);
        Size = new Size(196, 26);
    }

    private int S(int px) => LogicalToDeviceUnits(px);

    protected override void OnPaint(PaintEventArgs e)
    {
        var g = e.Graphics;
        g.SmoothingMode = SmoothingMode.AntiAlias;
        g.TextRenderingHint = System.Drawing.Text.TextRenderingHint.ClearTypeGridFit;

        int radius = S(6);
        if (_hover)
        {
            FocusTheme.FillRounded(g, ClientRectangle, radius, FocusTheme.SurfaceSubtle);
        }
        if (Focused || (FocusTheme.IsHighContrast && _hover))
        {
            FocusTheme.DrawRounded(
                g,
                new Rectangle(0, 0, Math.Max(1, Width - 1), Math.Max(1, Height - 1)),
                radius,
                Focused ? FocusTheme.Primary : FocusTheme.OutlineStrong,
                Focused ? 1.2f : 1f);
        }

        int dot = S(7);
        if (_collapsed)
        {
            using var brush = new SolidBrush(DotColor);
            g.FillEllipse(brush, (Width - dot) / 2, (Height - dot) / 2, dot, dot);
            return;
        }

        int padX = S(8);
        using (var brush = new SolidBrush(DotColor))
        {
            g.FillEllipse(brush, padX, (Height - dot) / 2, dot, dot);
        }

        int textLeft = padX + dot + S(7);
        var rect = new Rectangle(textLeft, 0, Math.Max(10, Width - textLeft - S(6)), Height);
        TextRenderer.DrawText(
            g,
            _label,
            _font,
            rect,
            _hover || FocusTheme.IsHighContrast ? FocusTheme.Text : FocusTheme.TextMuted,
            TextFormatFlags.Left | TextFormatFlags.VerticalCenter | TextFormatFlags.EndEllipsis | TextFormatFlags.NoPrefix);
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
    protected override void OnMouseEnter(EventArgs e) { base.OnMouseEnter(e); _hover = true; Invalidate(); }
    protected override void OnMouseLeave(EventArgs e) { base.OnMouseLeave(e); _hover = false; Invalidate(); }

    protected override void OnMouseUp(MouseEventArgs e)
    {
        base.OnMouseUp(e);
        if (e.Button == MouseButtons.Left && ClientRectangle.Contains(e.Location))
        {
            OnClick(EventArgs.Empty);
        }
    }

    protected override void Dispose(bool disposing)
    {
        if (disposing) _font.Dispose();
        base.Dispose(disposing);
    }
}

internal sealed class SearchBoxControl : RoundedPanel
{
    private readonly TextBox _input;
    private readonly Chip _clearBtn;
    private bool _suppressEvents;

    public string Query
    {
        get => _input.Text;
        set
        {
            if (_input.Text == value) return;
            _suppressEvents = true;
            _input.Text = value;
            _clearBtn.Visible = value.Length > 0;
            _suppressEvents = false;
        }
    }

    public event EventHandler? QueryChanged;

    public SearchBoxControl()
    {
        CornerRadius = 7;
        Role = RoundedPanelRole.Surface;
        Size = new Size(210, 30);

        _clearBtn = new Chip
        {
            Text = "×",
            FillWhenUnselected = false,
            Visible = false,
            Font = FocusTheme.Ui(9.5f, FontStyle.Bold),
            AccessibleName = "Clear search",
            TabStop = false,
        };

        _input = new TextBox
        {
            BorderStyle = BorderStyle.None,
            BackColor = FocusTheme.Surface,
            ForeColor = FocusTheme.Text,
            Font = FocusTheme.Ui(9f),
            PlaceholderText = "Search tasks…",
            AccessibleName = "Search tasks",
        };
        _input.TextChanged += (_, _) =>
        {
            _clearBtn.Visible = _input.Text.Length > 0;
            if (!_suppressEvents) QueryChanged?.Invoke(this, EventArgs.Empty);
        };
        _input.KeyDown += (_, e) =>
        {
            if (e.KeyCode == Keys.Escape && _input.Text.Length > 0)
            {
                _input.Text = string.Empty;
                e.Handled = true;
                e.SuppressKeyPress = true;
            }
        };
        Controls.Add(_input);

        _clearBtn.Click += (_, _) =>
        {
            _input.Text = string.Empty;
            _input.Focus();
        };
        Controls.Add(_clearBtn);

        Resize += (_, _) => LayoutChildren();
        LayoutChildren();
    }

    private int S(int px) => LogicalToDeviceUnits(px);

    public void FocusInput()
    {
        _input.Focus();
        _input.SelectAll();
    }

    public void LayoutChildren()
    {
        int iconArea = S(26);
        int clearW = S(22);
        int clearH = S(22);
        int padRight = S(4);
        _clearBtn.SetBounds(Width - clearW - padRight, Math.Max(2, (Height - clearH) / 2), clearW, clearH);
        int inputH = Math.Max(16, _input.PreferredHeight);
        int rightReserve = clearW + padRight + S(4);
        _input.SetBounds(iconArea, Math.Max(2, (Height - inputH) / 2), Math.Max(40, Width - iconArea - rightReserve), inputH);
    }

    protected override void OnPaint(PaintEventArgs e)
    {
        base.OnPaint(e);
        var g = e.Graphics;
        g.SmoothingMode = SmoothingMode.AntiAlias;
        using var pen = new Pen(FocusTheme.TextMuted, Math.Max(1.3f, S(13) / 10f))
        {
            StartCap = LineCap.Round,
            EndCap = LineCap.Round,
        };
        float r = S(4);
        float cx = S(13);
        float cy = Height / 2f - S(1);
        g.DrawEllipse(pen, cx - r, cy - r, r * 2f, r * 2f);
        g.DrawLine(pen, cx + r * 0.72f, cy + r * 0.72f, cx + r * 1.45f, cy + r * 1.45f);
    }
}

internal sealed class QuickAddBar : RoundedPanel
{
    private readonly Label _plusLabel;
    private readonly TextBox _input;
    private readonly Chip _repeatChip;
    private readonly RoundedButton _addButton;
    private readonly ToolTip _tip = new();
    private readonly string[] _repeatRules = { "none", "daily", "weekdays", "weekly", "monthly" };
    private int _repeatIndex;

    public string Placeholder
    {
        get => _input.PlaceholderText;
        set => _input.PlaceholderText = value;
    }

    public string InputText
    {
        get => _input.Text;
        set => _input.Text = value;
    }

    public event Action<string, string>? TaskSubmitted;

    public QuickAddBar()
    {
        CornerRadius = 14;
        Role = RoundedPanelRole.Surface;
        Height = 46;

        _plusLabel = new Label
        {
            Text = "+",
            Font = FocusTheme.Ui(12f, FontStyle.Bold),
            ForeColor = FocusTheme.Primary,
            BackColor = Color.Transparent,
            TextAlign = ContentAlignment.MiddleCenter,
            Tag = ThemeRole.PrimaryText,
        };
        Controls.Add(_plusLabel);

        _input = new TextBox
        {
            BorderStyle = BorderStyle.None,
            Font = FocusTheme.Ui(9.75f),
            BackColor = FocusTheme.Surface,
            ForeColor = FocusTheme.Text,
            PlaceholderText = "What do you want to focus on?",
            AccessibleName = "Add a task",
        };
        _input.KeyDown += (_, e) =>
        {
            if (e.KeyCode == Keys.Enter)
            {
                e.SuppressKeyPress = true;
                Submit();
            }
        };
        Controls.Add(_input);

        _repeatChip = new Chip
        {
            Text = "Once",
            FillWhenUnselected = true,
            Font = FocusTheme.Ui(8.75f),
            AccessibleName = "Repeat rule",
        };
        _repeatChip.Click += (_, _) => CycleRepeat();
        Controls.Add(_repeatChip);
        _tip.SetToolTip(_repeatChip, "Repeat: Once. Click to cycle.");

        _addButton = FocusTheme.PrimaryButton("Add");
        _addButton.Font = FocusTheme.Ui(9f, FontStyle.Bold);
        _addButton.Click += (_, _) => Submit();
        Controls.Add(_addButton);

        Resize += (_, _) => LayoutChildren();
        LayoutChildren();
    }

    private int S(int px) => LogicalToDeviceUnits(px);

    public void FocusInput(bool selectAll = false)
    {
        _input.Focus();
        if (selectAll) _input.SelectAll();
    }

    public void ResetAfterAdd()
    {
        _input.Text = string.Empty;
        _repeatIndex = 0;
        UpdateRepeatChip();
    }

    public void LayoutChildren()
    {
        int pad = S(10);
        int plusW = S(20);
        int plusH = S(22);
        _plusLabel.SetBounds(S(8), Math.Max(2, (Height - plusH) / 2), plusW, plusH);

        int addW = S(52);
        int addH = S(26);
        int repeatW = S(84);
        int repeatH = S(24);
        int gap = S(6);

        _addButton.SetBounds(Width - addW - pad, Math.Max(2, (Height - addH) / 2), addW, addH);
        _repeatChip.SetBounds(_addButton.Left - repeatW - gap, Math.Max(2, (Height - repeatH) / 2), repeatW, repeatH);

        int inputLeft = _plusLabel.Right + S(4);
        int inputH = Math.Max(16, _input.PreferredHeight);
        _input.SetBounds(inputLeft, Math.Max(2, (Height - inputH) / 2), Math.Max(60, _repeatChip.Left - inputLeft - S(8)), inputH);
    }

    private void Submit()
    {
        string title = _input.Text.Trim();
        if (title.Length == 0) return;
        string rule = _repeatRules[Math.Clamp(_repeatIndex, 0, _repeatRules.Length - 1)];
        TaskSubmitted?.Invoke(title, rule);
    }

    private void CycleRepeat()
    {
        _repeatIndex = (_repeatIndex + 1) % _repeatRules.Length;
        UpdateRepeatChip();
    }

    private void UpdateRepeatChip()
    {
        string rule = _repeatRules[_repeatIndex];
        string label = RepeatLabel(rule);
        _repeatChip.Text = label;
        _repeatChip.Selected = rule != "none";
        _repeatChip.Invalidate();
        _tip.SetToolTip(
            _repeatChip,
            rule == "none" ? "Repeat: Once. Click to cycle." : $"Repeat: {label}. Click to cycle.");
    }

    internal static string RepeatLabel(string rule) => rule switch
    {
        "daily" => "Daily",
        "weekdays" => "Weekdays",
        "weekly" => "Weekly",
        "monthly" => "Monthly",
        _ => "Once",
    };

    protected override void Dispose(bool disposing)
    {
        if (disposing) _tip.Dispose();
        base.Dispose(disposing);
    }
}
