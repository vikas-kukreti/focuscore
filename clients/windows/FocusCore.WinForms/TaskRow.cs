using System;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Windows.Forms;

namespace FocusCore.WinForms;

/// <summary>
/// Owner-drawn hairline task row: rounded-square checkbox with animated check
/// stroke, title + compact metadata (repeat, subtasks, notes), and
/// progressive-disclosure Edit + Play actions revealed on hover/selection.
/// </summary>
internal sealed class TaskRow : Control
{
    private readonly Font _titleFont;
    private readonly Font _titleDoneFont;
    private readonly Font _metaFont;
    private readonly ToolTip _tip = new();
    private readonly System.Windows.Forms.Timer _anim = new() { Interval = 20 };

    private bool _hover;
    private bool _overCheck;
    private bool _overEdit;
    private bool _overPlay;
    private float _actionAlpha;
    private float _checkProgress;

    public TaskItem Task { get; }
    public bool IsActive { get; set; }
    public bool IsSelected { get; set; }
    public bool ShowDate { get; set; }
    public bool IsOverdue { get; set; }
    public int SubtaskDone { get; set; }
    public int SubtaskTotal { get; set; }
    public int PreferredRowHeight => S(54);

    public event Action<TaskItem>? ToggleRequested;
    public event Action<TaskItem>? PlayRequested;
    public event Action<TaskItem>? EditRequested;
    public event Action<TaskItem>? DeleteRequested;
    public event Action<TaskItem>? Selected;

    private int S(int px) => LogicalToDeviceUnits(px);

    private Rectangle CheckRect => new(S(12), (Height - S(17)) / 2, S(17), S(17));
    private Rectangle EditRect => new(Width - S(70), (Height - S(24)) / 2, S(26), S(24));
    private Rectangle PlayRect => new(Width - S(40), (Height - S(24)) / 2, S(26), S(24));

    public TaskRow(TaskItem task)
    {
        Task = task;
        _checkProgress = task.Done ? 1f : 0f;
        Height = 54;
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
        _titleFont = FocusTheme.Ui(10.25f);
        _titleDoneFont = FocusTheme.Ui(10.25f, FontStyle.Strikeout);
        _metaFont = FocusTheme.Ui(8.5f);
        _tip.SetToolTip(this, "Double-click to start focus · Right-click for options");

        _anim.Tick += (_, _) => StepAnimation();

        var menu = new ContextMenuStrip();
        var start = new ToolStripMenuItem("Start focus");
        start.Click += (_, _) => PlayRequested?.Invoke(Task);
        var edit = new ToolStripMenuItem("Edit details…");
        edit.Click += (_, _) => EditRequested?.Invoke(Task);
        var delete = new ToolStripMenuItem("Delete task");
        delete.Click += (_, _) => DeleteRequested?.Invoke(Task);
        menu.Items.Add(start);
        menu.Items.Add(edit);
        menu.Items.Add(new ToolStripSeparator());
        menu.Items.Add(delete);
        menu.Opening += (_, _) => start.Enabled = !Task.Done;
        ContextMenuStrip = menu;
    }

    public void AnimateCompletion(bool done)
    {
        float target = done ? 1f : 0f;
        if (!SystemInformation.UIEffectsEnabled)
        {
            _checkProgress = target;
            Invalidate();
            return;
        }
        _checkProgress = done ? 0.05f : 0.95f;
        if (!_anim.Enabled) _anim.Start();
    }

    private void TriggerActionFade()
    {
        float target = ShouldShowActions() ? 1f : 0f;
        if (!SystemInformation.UIEffectsEnabled)
        {
            _actionAlpha = target;
            Invalidate();
            return;
        }
        if (!_anim.Enabled) _anim.Start();
    }

    private bool ShouldShowActions() => IsActive || IsSelected || _hover || Focused;

    private void StepAnimation()
    {
        bool dirty = false;

        float actionTarget = ShouldShowActions() ? 1f : 0f;
        float actionDelta = actionTarget - _actionAlpha;
        if (Math.Abs(actionDelta) < 0.04f)
        {
            _actionAlpha = actionTarget;
        }
        else
        {
            _actionAlpha += actionDelta * 0.35f;
            dirty = true;
        }

        float checkTarget = Task.Done ? 1f : 0f;
        float checkDelta = checkTarget - _checkProgress;
        if (Math.Abs(checkDelta) < 0.04f)
        {
            _checkProgress = checkTarget;
        }
        else
        {
            _checkProgress += checkDelta * 0.30f;
            dirty = true;
        }

        if (!dirty) _anim.Stop();
        Invalidate();
    }

    protected override void OnPaint(PaintEventArgs e)
    {
        var g = e.Graphics;
        g.SmoothingMode = SmoothingMode.AntiAlias;
        g.TextRenderingHint = System.Drawing.Text.TextRenderingHint.ClearTypeGridFit;

        if (!SystemInformation.UIEffectsEnabled)
        {
            _actionAlpha = ShouldShowActions() ? 1f : 0f;
            _checkProgress = Task.Done ? 1f : 0f;
        }

        Color background;
        bool activeHighContrast = FocusTheme.IsHighContrast && IsActive;
        if (activeHighContrast)
        {
            background = SystemColors.Highlight;
        }
        else if (IsActive)
        {
            background = FocusTheme.PrimaryContainer;
        }
        else if (IsSelected)
        {
            background = FocusTheme.IsHighContrast
                ? SystemColors.Control
                : FocusTheme.Blend(FocusTheme.Surface, FocusTheme.PrimaryContainer, 0.55);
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

        Color primaryInk = activeHighContrast ? SystemColors.HighlightText : FocusTheme.Text;
        Color mutedInk = activeHighContrast ? SystemColors.HighlightText : FocusTheme.TextMuted;
        Color checkStroke = activeHighContrast ? SystemColors.HighlightText : FocusTheme.Primary;
        Color checkTick = activeHighContrast ? SystemColors.Highlight : FocusTheme.OnPrimary;

        if (IsActive || IsSelected)
        {
            FocusTheme.FillRounded(
                g,
                new Rectangle(0, (Height - S(26)) / 2, Math.Max(2, S(3)), S(26)),
                2,
                activeHighContrast ? SystemColors.HighlightText : (IsActive ? FocusTheme.Primary : FocusTheme.OutlineStrong));
        }

        var check = CheckRect;
        if (_checkProgress > 0.05f)
        {
            int fillAlpha = (int)Math.Clamp(255 * _checkProgress, 0, 255);
            FocusTheme.FillRounded(g, check, 3, Color.FromArgb(fillAlpha, checkStroke));
        }
        FocusTheme.DrawRounded(
            g,
            check,
            3,
            Task.Done ? checkStroke : (activeHighContrast ? SystemColors.HighlightText : FocusTheme.OutlineStrong),
            1.2f);

        if (_checkProgress > 0.08f)
        {
            using var pen = new Pen(checkTick, Math.Max(1.5f, S(17) / 10f))
            {
                StartCap = LineCap.Round,
                EndCap = LineCap.Round,
                LineJoin = LineJoin.Round,
            };
            var p0 = new PointF(check.Left + check.Width * 0.24f, check.Top + check.Height * 0.50f);
            var p1 = new PointF(check.Left + check.Width * 0.41f, check.Top + check.Height * 0.68f);
            var p2 = new PointF(check.Left + check.Width * 0.74f, check.Top + check.Height * 0.30f);
            float t = Math.Clamp(_checkProgress, 0f, 1f);
            if (t <= 0.45f)
            {
                float s = t / 0.45f;
                var mid = new PointF(p0.X + (p1.X - p0.X) * s, p0.Y + (p1.Y - p0.Y) * s);
                g.DrawLine(pen, p0, mid);
            }
            else
            {
                float s = (t - 0.45f) / 0.55f;
                var end = new PointF(p1.X + (p2.X - p1.X) * s, p1.Y + (p2.Y - p1.Y) * s);
                g.DrawLines(pen, new[] { p0, p1, end });
            }
        }

        bool actionsVisible = ShouldShowActions() || _actionAlpha > 0.04f;
        int textLeft = S(38);
        int reservedRight = actionsVisible ? (Task.Done ? S(50) : S(82)) : S(12);
        int textRight = Width - reservedRight;
        string meta = MetaText();
        int titleH = S(20);
        int titleY = meta.Length > 0 ? S(7) : Math.Max(S(4), (Height - titleH) / 2);
        var titleRect = new Rectangle(textLeft, titleY, Math.Max(10, textRight - textLeft), titleH);
        TextRenderer.DrawText(
            g,
            Task.Title,
            Task.Done ? _titleDoneFont : _titleFont,
            titleRect,
            Task.Done ? mutedInk : primaryInk,
            TextFormatFlags.Left | TextFormatFlags.VerticalCenter |
            TextFormatFlags.EndEllipsis | TextFormatFlags.NoPrefix | TextFormatFlags.SingleLine);

        if (meta.Length > 0)
        {
            var metaRect = new Rectangle(textLeft, S(27), Math.Max(10, textRight - textLeft), S(16));
            Color metaColor = IsOverdue && !Task.Done && !activeHighContrast
                ? FocusTheme.ErrorAccent
                : mutedInk;
            TextRenderer.DrawText(
                g,
                meta,
                _metaFont,
                metaRect,
                metaColor,
                TextFormatFlags.Left | TextFormatFlags.VerticalCenter |
                TextFormatFlags.EndEllipsis | TextFormatFlags.NoPrefix | TextFormatFlags.SingleLine);
        }

        int alpha = (int)Math.Clamp(255 * _actionAlpha, 0, 255);
        if (alpha > 8)
        {
            var editRect = Task.Done ? PlayRect : EditRect;
            Color editBg = _overEdit
                ? FocusTheme.Blend(FocusTheme.SurfaceSubtle, FocusTheme.Primary, 0.14)
                : FocusTheme.SurfaceSubtle;
            FocusTheme.FillRounded(g, editRect, 5, Color.FromArgb(alpha, editBg));
            if (FocusTheme.IsHighContrast)
            {
                FocusTheme.DrawRounded(g, editRect, 5, Color.FromArgb(alpha, FocusTheme.OutlineStrong), 1f);
            }
            using (var dotBrush = new SolidBrush(Color.FromArgb(alpha, FocusTheme.IsHighContrast ? FocusTheme.Text : FocusTheme.TextMuted)))
            {
                float cy = editRect.Top + editRect.Height / 2f;
                float cx = editRect.Left + editRect.Width / 2f;
                float dotSize = Math.Max(2.5f, editRect.Width * 0.115f);
                float half = dotSize / 2f;
                float step = dotSize * 1.5f;
                g.FillEllipse(dotBrush, cx - step - half, cy - half, dotSize, dotSize);
                g.FillEllipse(dotBrush, cx - half, cy - half, dotSize, dotSize);
                g.FillEllipse(dotBrush, cx + step - half, cy - half, dotSize, dotSize);
            }

            if (!Task.Done)
            {
                var play = PlayRect;
                Color playBg = _overPlay
                    ? FocusTheme.Blend(FocusTheme.PrimaryContainer, FocusTheme.Primary, 0.18)
                    : FocusTheme.PrimaryContainer;
                FocusTheme.FillRounded(g, play, 5, Color.FromArgb(alpha, playBg));
                Color playGlyph = FocusTheme.IsHighContrast ? SystemColors.HighlightText : FocusTheme.Primary;
                using var brush = new SolidBrush(Color.FromArgb(alpha, playGlyph));
                float cx = play.Left + play.Width / 2f + 1f;
                float cy = play.Top + play.Height / 2f;
                float rx = Math.Max(3f, play.Width * 0.13f);
                float ry = Math.Max(4f, play.Height * 0.19f);
                g.FillPolygon(brush, new[]
                {
                    new PointF(cx - rx, cy - ry),
                    new PointF(cx + rx + 1f, cy),
                    new PointF(cx - rx, cy + ry),
                });
            }
        }

        using (var hairline = new Pen(activeHighContrast ? SystemColors.HighlightText : FocusTheme.Outline, 1f))
        {
            g.DrawLine(hairline, textLeft, Height - 1, Width - S(12), Height - 1);
        }

        if (Focused)
        {
            FocusTheme.DrawRounded(
                g,
                new Rectangle(1, 1, Math.Max(1, Width - 3), Math.Max(1, Height - 3)),
                6,
                activeHighContrast ? SystemColors.HighlightText : FocusTheme.Primary,
                1.2f);
        }
    }

    private string MetaText()
    {
        var parts = new System.Collections.Generic.List<string>();
        if (!string.IsNullOrWhiteSpace(Task.ScheduleText))
        {
            parts.Add(Task.ScheduleText);
        }
        if (Task.ReminderTimeMin is int reminderMin)
        {
            parts.Add($"Reminder {reminderMin / 60:00}:{reminderMin % 60:00}");
        }
        if (Task.SnoozedUntilMs is long snoozeMs && snoozeMs > DateTimeOffset.UtcNow.ToUnixTimeMilliseconds())
        {
            parts.Add("Snoozed");
        }
        if (Task.RepeatRule != "none")
        {
            parts.Add(Task.RepeatText);
        }
        if (SubtaskTotal > 0)
        {
            parts.Add($"{SubtaskDone}/{SubtaskTotal}");
        }
        if (!string.IsNullOrWhiteSpace(Task.Notes))
        {
            string notes = Task.Notes.Replace('\r', ' ').Replace('\n', ' ').Trim();
            if (notes.Length > 0) parts.Add(notes);
        }
        if (ShowDate && !string.IsNullOrWhiteSpace(Task.ScheduledDate))
        {
            string formatted = DateTime.TryParseExact(
                    Task.ScheduledDate,
                    "yyyy-MM-dd",
                    System.Globalization.CultureInfo.InvariantCulture,
                    System.Globalization.DateTimeStyles.None,
                    out var day)
                || DateTime.TryParse(
                    Task.ScheduledDate,
                    System.Globalization.CultureInfo.InvariantCulture,
                    System.Globalization.DateTimeStyles.AllowWhiteSpaces,
                    out day)
                ? day.ToString("MMM d")
                : Task.ScheduledDate!;
            parts.Add(IsOverdue && !Task.Done ? $"Overdue · {formatted}" : formatted);
        }
        return string.Join(" · ", parts);
    }

    protected override void OnMouseMove(MouseEventArgs e)
    {
        base.OnMouseMove(e);
        bool overCheck = CheckRect.Contains(e.Location);
        var activeEditRect = Task.Done ? PlayRect : EditRect;
        bool overEdit = activeEditRect.Contains(e.Location);
        bool overPlay = !Task.Done && PlayRect.Contains(e.Location);
        bool hover = ClientRectangle.Contains(e.Location);
        if (hover != _hover || overCheck != _overCheck || overEdit != _overEdit || overPlay != _overPlay)
        {
            bool prevHover = _hover;
            _hover = hover;
            _overCheck = overCheck;
            _overEdit = overEdit;
            _overPlay = overPlay;
            Cursor = overCheck || overEdit || overPlay ? Cursors.Hand : Cursors.Default;
            if (prevHover != hover) TriggerActionFade();
            else Invalidate();
        }
    }

    protected override void OnMouseLeave(EventArgs e)
    {
        base.OnMouseLeave(e);
        _hover = false;
        _overCheck = false;
        _overEdit = false;
        _overPlay = false;
        Cursor = Cursors.Default;
        TriggerActionFade();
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
        var activeEditRect = Task.Done ? PlayRect : EditRect;
        if (CheckRect.Contains(e.Location))
        {
            ToggleRequested?.Invoke(Task);
        }
        else if (activeEditRect.Contains(e.Location))
        {
            EditRequested?.Invoke(Task);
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
        var activeEditRect = Task.Done ? PlayRect : EditRect;
        if (CheckRect.Contains(e.Location) || activeEditRect.Contains(e.Location) || PlayRect.Contains(e.Location)) return;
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
        else if (e.KeyCode == Keys.F2)
        {
            EditRequested?.Invoke(Task);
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
        TriggerActionFade();
    }

    protected override void OnLostFocus(EventArgs e)
    {
        base.OnLostFocus(e);
        TriggerActionFade();
    }

    protected override void Dispose(bool disposing)
    {
        if (disposing)
        {
            _anim.Stop();
            _anim.Dispose();
            _titleFont.Dispose();
            _titleDoneFont.Dispose();
            _metaFont.Dispose();
            _tip.Dispose();
        }
        base.Dispose(disposing);
    }
}
