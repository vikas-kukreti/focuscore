using System;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Windows.Forms;

namespace FocusCore.WinForms;

/// <summary>
/// Owner-drawn hairline task row: rounded-square checkbox, title + compact
/// metadata, and a play action revealed on hover/selection. The row also
/// supports Space (toggle), Enter (start) and Delete.
/// </summary>
internal sealed class TaskRow : Control
{
    private readonly Font _titleFont;
    private readonly Font _titleDoneFont;
    private readonly Font _metaFont;
    private readonly ToolTip _tip = new();
    private bool _hover;
    private bool _overCheck;
    private bool _overPlay;

    public TaskItem Task { get; }
    public bool IsActive { get; set; }
    public bool IsSelected { get; set; }
    public bool ShowDate { get; set; }

    public event Action<TaskItem>? ToggleRequested;
    public event Action<TaskItem>? PlayRequested;
    public event Action<TaskItem>? DeleteRequested;
    public event Action<TaskItem>? Selected;

    private Rectangle CheckRect => new(12, (Height - 15) / 2, 15, 15);
    private Rectangle PlayRect => new(Width - 40, (Height - 24) / 2, 26, 24);

    public TaskRow(TaskItem task)
    {
        Task = task;
        Height = 52;
        DoubleBuffered = true;
        SetStyle(
            ControlStyles.AllPaintingInWmPaint |
            ControlStyles.UserPaint |
            ControlStyles.OptimizedDoubleBuffer |
            ControlStyles.ResizeRedraw |
            ControlStyles.Selectable,
            true);
        BackColor = FocusTheme.Surface;
        TabStop = true;
        Cursor = Cursors.Default;
        AccessibleName = task.Title;
        AccessibleRole = AccessibleRole.ListItem;
        _titleFont = FocusTheme.Ui(9.75f);
        _titleDoneFont = FocusTheme.Ui(9.75f, FontStyle.Strikeout);
        _metaFont = FocusTheme.Ui(8.25f);
        _tip.SetToolTip(this, "Double-click to start focus");

        var menu = new ContextMenuStrip();
        var start = new ToolStripMenuItem("Start focus");
        start.Click += (_, _) => PlayRequested?.Invoke(Task);
        var delete = new ToolStripMenuItem("Delete task");
        delete.Click += (_, _) => DeleteRequested?.Invoke(Task);
        menu.Items.Add(start);
        menu.Items.Add(new ToolStripSeparator());
        menu.Items.Add(delete);
        menu.Opening += (_, _) => start.Enabled = !Task.Done;
        ContextMenuStrip = menu;
    }

    protected override void OnPaint(PaintEventArgs e)
    {
        var g = e.Graphics;
        g.SmoothingMode = SmoothingMode.AntiAlias;
        g.TextRenderingHint = System.Drawing.Text.TextRenderingHint.ClearTypeGridFit;

        Color background;
        if (IsActive)
        {
            background = FocusTheme.PrimaryContainer;
        }
        else if (IsSelected)
        {
            background = FocusTheme.Blend(FocusTheme.Surface, FocusTheme.PrimaryContainer, 0.55);
        }
        else if (_hover)
        {
            background = FocusTheme.SurfaceSubtle;
        }
        else
        {
            background = FocusTheme.Surface;
        }
        using (var brush = new SolidBrush(background))
        {
            g.FillRectangle(brush, ClientRectangle);
        }

        if (IsActive || IsSelected)
        {
            FocusTheme.FillRounded(
                g,
                new Rectangle(0, (Height - 26) / 2, 3, 26),
                2,
                IsActive ? FocusTheme.Primary : FocusTheme.OutlineStrong);
        }

        var check = CheckRect;
        if (Task.Done)
        {
            FocusTheme.FillRounded(g, check, 3, FocusTheme.Primary);
            using var pen = new Pen(FocusTheme.OnPrimary, 1.7f)
            {
                StartCap = LineCap.Round,
                EndCap = LineCap.Round,
            };
            g.DrawLines(pen, new[]
            {
                new PointF(check.Left + 3.8f, check.Top + 7.6f),
                new PointF(check.Left + 6.3f, check.Top + 10.3f),
                new PointF(check.Left + 11.2f, check.Top + 4.6f),
            });
        }
        else
        {
            FocusTheme.DrawRounded(g, check, 3, FocusTheme.OutlineStrong, 1.2f);
        }

        bool showPlay = (IsActive || IsSelected || _hover) && !Task.Done;
        int textRight = Width - (showPlay ? 52 : 12);
        var titleRect = new Rectangle(38, 7, Math.Max(10, textRight - 38), 20);
        TextRenderer.DrawText(
            g,
            Task.Title,
            Task.Done ? _titleDoneFont : _titleFont,
            titleRect,
            Task.Done ? FocusTheme.TextMuted : FocusTheme.Text,
            TextFormatFlags.Left | TextFormatFlags.VerticalCenter |
            TextFormatFlags.EndEllipsis | TextFormatFlags.NoPrefix | TextFormatFlags.SingleLine);

        string meta = MetaText();
        if (meta.Length > 0)
        {
            var metaRect = new Rectangle(38, 27, Math.Max(10, Width - 50), 15);
            TextRenderer.DrawText(
                g,
                meta,
                _metaFont,
                metaRect,
                FocusTheme.TextMuted,
                TextFormatFlags.Left | TextFormatFlags.VerticalCenter |
                TextFormatFlags.EndEllipsis | TextFormatFlags.NoPrefix | TextFormatFlags.SingleLine);
        }

        if (showPlay)
        {
            var play = PlayRect;
            FocusTheme.FillRounded(g, play, 5, FocusTheme.PrimaryContainer);
            using var brush = new SolidBrush(FocusTheme.Primary);
            float cx = play.Left + play.Width / 2f + 1f;
            float cy = play.Top + play.Height / 2f;
            g.FillPolygon(brush, new[]
            {
                new PointF(cx - 3f, cy - 4.5f),
                new PointF(cx + 4f, cy),
                new PointF(cx - 3f, cy + 4.5f),
            });
        }

        using (var hairline = new Pen(FocusTheme.Outline, 1f))
        {
            g.DrawLine(hairline, 38, Height - 1, Width - 12, Height - 1);
        }

        if (Focused)
        {
            FocusTheme.DrawRounded(
                g,
                new Rectangle(1, 1, Math.Max(1, Width - 3), Math.Max(1, Height - 3)),
                6,
                FocusTheme.Primary,
                1f);
        }
    }

    private string MetaText()
    {
        var parts = new System.Collections.Generic.List<string>();
        if (Task.TimeboxStartMin is int start)
        {
            string time = $"{start / 60}:{start % 60:00}";
            if (Task.TimeboxDurationMin is int duration) time += $" · {duration} min";
            parts.Add(time);
        }
        if (Task.RepeatRule != "none")
        {
            parts.Add(Task.RepeatText);
        }
        if (!string.IsNullOrWhiteSpace(Task.Notes))
        {
            string notes = Task.Notes.Replace('\r', ' ').Replace('\n', ' ').Trim();
            if (notes.Length > 0) parts.Add(notes);
        }
        if (ShowDate && !string.IsNullOrWhiteSpace(Task.ScheduledDate))
        {
            parts.Add(DateTime.TryParse(Task.ScheduledDate, out var day)
                ? day.ToString("MMM d")
                : Task.ScheduledDate!);
        }
        return string.Join(" · ", parts);
    }

    protected override void OnMouseMove(MouseEventArgs e)
    {
        base.OnMouseMove(e);
        bool overCheck = CheckRect.Contains(e.Location);
        bool overPlay = !Task.Done && PlayRect.Contains(e.Location);
        bool hover = ClientRectangle.Contains(e.Location);
        if (hover != _hover || overCheck != _overCheck || overPlay != _overPlay)
        {
            _hover = hover;
            _overCheck = overCheck;
            _overPlay = overPlay;
            Cursor = overCheck || overPlay ? Cursors.Hand : Cursors.Default;
            Invalidate();
        }
    }

    protected override void OnMouseLeave(EventArgs e)
    {
        base.OnMouseLeave(e);
        _hover = false;
        _overCheck = false;
        _overPlay = false;
        Cursor = Cursors.Default;
        Invalidate();
    }

    protected override void OnMouseDown(MouseEventArgs e)
    {
        base.OnMouseDown(e);
        if (e.Button == MouseButtons.Left) Focus();
    }

    protected override void OnMouseUp(MouseEventArgs e)
    {
        base.OnMouseUp(e);
        if (e.Button != MouseButtons.Left || !ClientRectangle.Contains(e.Location)) return;
        if (CheckRect.Contains(e.Location))
        {
            ToggleRequested?.Invoke(Task);
        }
        else if (!Task.Done && PlayRect.Contains(e.Location))
        {
            PlayRequested?.Invoke(Task);
        }
        else
        {
            Selected?.Invoke(Task);
        }
    }

    protected override void OnMouseDoubleClick(MouseEventArgs e)
    {
        base.OnMouseDoubleClick(e);
        if (e.Button != MouseButtons.Left) return;
        if (CheckRect.Contains(e.Location) || PlayRect.Contains(e.Location)) return;
        if (!Task.Done) PlayRequested?.Invoke(Task);
    }

    protected override void OnKeyDown(KeyEventArgs e)
    {
        base.OnKeyDown(e);
        if (e.KeyCode == Keys.Space)
        {
            ToggleRequested?.Invoke(Task);
            e.Handled = true;
        }
        else if (e.KeyCode == Keys.Enter && !Task.Done)
        {
            PlayRequested?.Invoke(Task);
            e.Handled = true;
        }
        else if (e.KeyCode == Keys.Delete)
        {
            DeleteRequested?.Invoke(Task);
            e.Handled = true;
        }
    }

    protected override void OnGotFocus(EventArgs e)
    {
        base.OnGotFocus(e);
        Invalidate();
    }

    protected override void OnLostFocus(EventArgs e)
    {
        base.OnLostFocus(e);
        Invalidate();
    }

    protected override void Dispose(bool disposing)
    {
        if (disposing)
        {
            _titleFont.Dispose();
            _titleDoneFont.Dispose();
            _metaFont.Dispose();
            _tip.Dispose();
        }
        base.Dispose(disposing);
    }
}
