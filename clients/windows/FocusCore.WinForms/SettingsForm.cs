using System;
using System.Drawing;
using System.Threading.Tasks;
using System.Windows.Forms;
using Microsoft.Win32;

namespace FocusCore.WinForms;

/// <summary>
/// Optional sync and startup settings. The main window keeps a one-click sync
/// chip; this dialog is the only place credentials are edited.
/// </summary>
internal sealed class SettingsForm : Form
{
    private readonly TextBox _server = new();
    private readonly TextBox _token = new();
    private readonly Label _statusText = new();
    private readonly StatusDot _statusDot = new();
    private readonly Label _message = new();
    private readonly ToggleSwitch _autostart = new();
    private readonly RoundedButton _disconnect;
    private readonly RoundedButton _save;
    private readonly RoundedButton _sync;

    public bool SyncSucceeded { get; private set; }
    public bool SettingsChanged { get; private set; }

    public SettingsForm()
    {
        Text = "FocusCore Settings";
        ClientSize = new Size(500, 480);
        FormBorderStyle = FormBorderStyle.FixedDialog;
        MaximizeBox = false;
        MinimizeBox = false;
        ShowInTaskbar = false;
        StartPosition = FormStartPosition.CenterParent;
        BackColor = FocusTheme.Bg;
        ForeColor = FocusTheme.Text;
        Font = FocusTheme.Ui(9.5f);
        KeyPreview = true;
        KeyDown += (_, e) => { if (e.KeyCode == Keys.Escape) Close(); };

        var mark = new FocusMarkControl
        {
            Location = new Point(24, 22),
            Size = new Size(28, 28),
        };
        Controls.Add(mark);

        Controls.Add(new Label
        {
            Text = "Settings",
            Location = new Point(62, 22),
            Size = new Size(300, 24),
            Font = FocusTheme.Ui(13.5f, FontStyle.Bold),
            ForeColor = FocusTheme.Text,
            BackColor = Color.Transparent,
            Tag = ThemeRole.PrimaryText,
        });
        Controls.Add(new Label
        {
            Text = "Local-first. Sync is optional and never a second account.",
            Location = new Point(62, 44),
            Size = new Size(410, 18),
            Font = FocusTheme.Ui(9f),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
            Tag = ThemeRole.MutedText,
        });

        AddRule(78);

        Controls.Add(SectionLabel("Cross-device sync", 92));
        Controls.Add(Caption("Server URL", 116));
        AddField(_server, 24, 134, 452, password: false);
        Controls.Add(Caption("Bearer token", 176));
        AddField(_token, 24, 194, 452, password: true);

        _statusDot.Location = new Point(24, 239);
        _statusDot.Size = new Size(7, 7);
        _statusDot.DotColor = FocusTheme.TextMuted;
        Controls.Add(_statusDot);

        _statusText.Text = "Local only — no server configured";
        _statusText.Location = new Point(38, 233);
        _statusText.Size = new Size(438, 20);
        _statusText.Font = FocusTheme.Ui(9f);
        _statusText.ForeColor = FocusTheme.TextMuted;
        _statusText.BackColor = Color.Transparent;
        Controls.Add(_statusText);

        _message.Text = "The active timer and break stay in sync across devices.";
        _message.Location = new Point(24, 256);
        _message.Size = new Size(452, 22);
        _message.Font = FocusTheme.Ui(8.75f);
        _message.ForeColor = FocusTheme.TextMuted;
        _message.BackColor = Color.Transparent;
        _message.AutoEllipsis = true;
        _message.Tag = ThemeRole.MutedText;
        Controls.Add(_message);

        AddRule(288);

        Controls.Add(SectionLabel("Startup", 302));

        _autostart.Location = new Point(24, 334);
        _autostart.Size = new Size(38, 20);
        _autostart.Checked = SystemIntegration.IsAutostartEnabled();
        _autostart.CheckedChanged += (_, _) =>
        {
            SystemIntegration.SetAutostart(_autostart.Checked);
            _message.Tag = null;
            _message.ForeColor = FocusTheme.SuccessAccent;
            _message.Text = _autostart.Checked
                ? "FocusCore will start with Windows."
                : "FocusCore will not start automatically.";
        };
        Controls.Add(_autostart);

        Controls.Add(new Label
        {
            Text = "Start with Windows",
            Location = new Point(72, 328),
            Size = new Size(200, 20),
            Font = FocusTheme.Ui(9.5f),
            ForeColor = FocusTheme.Text,
            BackColor = Color.Transparent,
            Tag = ThemeRole.PrimaryText,
        });
        Controls.Add(new Label
        {
            Text = "Registers under HKCU; no admin required.",
            Location = new Point(72, 345),
            Size = new Size(280, 18),
            Font = FocusTheme.Ui(8.5f),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
            Tag = ThemeRole.MutedText,
        });

        var startMenu = FocusTheme.SecondaryButton("Add Start menu shortcut");
        startMenu.Location = new Point(272, 330);
        startMenu.Size = new Size(204, 30);
        startMenu.Click += (_, _) =>
        {
            bool added = SystemIntegration.AddStartMenuShortcut();
            _message.Tag = added ? null : ThemeRole.ErrorText;
            _message.ForeColor = added ? FocusTheme.SuccessAccent : FocusTheme.ErrorAccent;
            _message.Text = added ? "Start menu shortcut added." : "Could not add the shortcut.";
        };
        Controls.Add(startMenu);

        AddRule(384);

        var close = FocusTheme.SecondaryButton("Close");
        close.Location = new Point(24, 404);
        close.Size = new Size(72, 32);
        close.Click += (_, _) => Close();
        Controls.Add(close);

        _disconnect = FocusTheme.SecondaryButton("Disconnect");
        _disconnect.Location = new Point(104, 404);
        _disconnect.Size = new Size(92, 32);
        _disconnect.Click += (_, _) => Disconnect();
        Controls.Add(_disconnect);

        _sync = FocusTheme.SecondaryButton("Sync now");
        _sync.Location = new Point(274, 404);
        _sync.Size = new Size(96, 32);
        _sync.Click += async (_, _) => await SyncNow();
        Controls.Add(_sync);

        _save = FocusTheme.PrimaryButton("Save");
        _save.Location = new Point(382, 404);
        _save.Size = new Size(94, 32);
        _save.Click += (_, _) => Save();
        Controls.Add(_save);
        AcceptButton = _save;
        CancelButton = close;

        Controls.Add(new Label
        {
            Text = "FocusCore 0.3.10 · One thing at a time.",
            Location = new Point(24, 446),
            Size = new Size(300, 18),
            Font = FocusTheme.Ui(8.25f),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
            Tag = ThemeRole.MutedText,
        });

        _server.Text = SystemIntegration.GetSyncServerURL();
        _token.Text = SystemIntegration.GetSyncToken();
        SystemEvents.UserPreferenceChanged += OnUserPreferenceChanged;
        ApplyTheme();
    }

    protected override void OnHandleCreated(EventArgs e)
    {
        base.OnHandleCreated(e);
        FocusTheme.ApplyWindowChrome(this);
    }

    protected override void OnSystemColorsChanged(EventArgs e)
    {
        base.OnSystemColorsChanged(e);
        ApplyTheme();
    }

    private void OnUserPreferenceChanged(object? sender, UserPreferenceChangedEventArgs e)
    {
        if (IsDisposed) return;
        BeginInvoke(ApplyTheme);
    }

    private void ApplyTheme()
    {
        FocusTheme.Refresh();
        FocusTheme.ApplyThemeTree(this);
        UpdateConfiguredStatus();
    }

    protected override void OnFormClosed(FormClosedEventArgs e)
    {
        SystemEvents.UserPreferenceChanged -= OnUserPreferenceChanged;
        base.OnFormClosed(e);
    }

    private static Label SectionLabel(string text, int y) => new()
    {
        Text = text.ToUpperInvariant(),
        Location = new Point(24, y),
        Size = new Size(452, 16),
        Font = FocusTheme.Ui(8.25f, FontStyle.Bold),
        ForeColor = FocusTheme.TextMuted,
        BackColor = Color.Transparent,
        Tag = ThemeRole.MutedText,
    };

    private static Label Caption(string text, int y) => new()
    {
        Text = text,
        Location = new Point(24, y),
        Size = new Size(300, 16),
        Font = FocusTheme.Ui(8.75f),
        ForeColor = FocusTheme.TextMuted,
        BackColor = Color.Transparent,
        Tag = ThemeRole.MutedText,
    };

    private void AddField(TextBox box, int x, int y, int width, bool password)
    {
        var host = new RoundedPanel
        {
            Location = new Point(x, y),
            Size = new Size(width, 32),
            CornerRadius = 6,
            Role = RoundedPanelRole.Surface,
        };
        box.BorderStyle = BorderStyle.None;
        box.BackColor = FocusTheme.Surface;
        box.ForeColor = FocusTheme.Text;
        box.Font = FocusTheme.Ui(9.75f);
        box.Location = new Point(8, 6);
        box.Width = width - 16;
        box.UseSystemPasswordChar = password;
        box.PlaceholderText = password ? "Paste your token" : "https://focus.example.com";
        host.Controls.Add(box);
        Controls.Add(host);
    }

    private void AddRule(int y)
    {
        Controls.Add(new Panel
        {
            Location = new Point(24, y),
            Size = new Size(452, 1),
            BackColor = FocusTheme.Outline,
            Tag = ThemeRole.Hairline,
        });
    }

    private bool Configured =>
        !string.IsNullOrWhiteSpace(_server.Text) && !string.IsNullOrWhiteSpace(_token.Text);

    private bool UrlValid
    {
        get
        {
            string url = _server.Text.Trim();
            return url.Length == 0 ||
                url.StartsWith("http://", StringComparison.OrdinalIgnoreCase) ||
                url.StartsWith("https://", StringComparison.OrdinalIgnoreCase);
        }
    }

    private void UpdateConfiguredStatus()
    {
        _disconnect.Visible = Configured;
        if (Configured)
        {
            _statusText.Text = SyncSucceeded
                ? "Synced just now"
                : "Sync configured — press Sync now to connect";
            _statusText.ForeColor = SyncSucceeded ? FocusTheme.SuccessAccent : FocusTheme.PauseAccent;
            _statusDot.DotColor = SyncSucceeded ? FocusTheme.SuccessAccent : FocusTheme.PauseAccent;
        }
        else
        {
            _statusText.Text = "Local only — no server configured";
            _statusText.ForeColor = FocusTheme.TextMuted;
            _statusDot.DotColor = FocusTheme.TextMuted;
        }
    }

    private void Disconnect()
    {
        _server.Text = string.Empty;
        _token.Text = string.Empty;
        SystemIntegration.SaveSyncSettings(string.Empty, string.Empty);
        SettingsChanged = true;
        SyncSucceeded = false;
        _message.Tag = null;
        _message.ForeColor = FocusTheme.SuccessAccent;
        _message.Text = "Disconnected. Everything stays on this PC.";
        UpdateConfiguredStatus();
    }

    private void Save()
    {
        if (!UrlValid)
        {
            _message.Tag = ThemeRole.ErrorText;
            _message.ForeColor = FocusTheme.ErrorAccent;
            _message.Text = "Server URL must start with http:// or https://.";
            return;
        }
        SystemIntegration.SaveSyncSettings(_server.Text, _token.Text);
        SettingsChanged = true;
        SyncSucceeded = false;
        _message.Tag = null;
        _message.ForeColor = FocusTheme.SuccessAccent;
        _message.Text = Configured
            ? "Saved. Press Sync now to connect."
            : "Saved. Everything stays on this PC.";
        UpdateConfiguredStatus();
    }

    private async Task SyncNow()
    {
        string server = _server.Text.Trim();
        string token = _token.Text.Trim();
        if (!UrlValid)
        {
            _message.Tag = ThemeRole.ErrorText;
            _message.ForeColor = FocusTheme.ErrorAccent;
            _message.Text = "Server URL must start with http:// or https://.";
            return;
        }
        if (server.Length == 0 || token.Length == 0)
        {
            _message.Tag = ThemeRole.ErrorText;
            _message.ForeColor = FocusTheme.ErrorAccent;
            _message.Text = "Add both a server URL and a token first.";
            return;
        }

        SystemIntegration.SaveSyncSettings(server, token);
        SettingsChanged = true;
        _save.Enabled = false;
        _sync.Enabled = false;
        _statusText.Text = "Syncing…";
        _statusText.ForeColor = FocusTheme.PauseAccent;
        _statusDot.DotColor = FocusTheme.PauseAccent;
        _message.Tag = ThemeRole.MutedText;
        _message.ForeColor = FocusTheme.TextMuted;
        _message.Text = "Talking to the server…";

        bool ok = await Task.Run(() =>
            CoreService.Instance.Sync(server, token) == 0 &&
            CoreService.Instance.SyncTimer(server, token) == 0);

        _save.Enabled = true;
        _sync.Enabled = true;
        SyncSucceeded = ok;
        _statusText.Text = ok ? "Synced just now" : "Sync failed";
        _statusText.ForeColor = ok ? FocusTheme.SuccessAccent : FocusTheme.ErrorAccent;
        _statusDot.DotColor = ok ? FocusTheme.SuccessAccent : FocusTheme.ErrorAccent;
        _message.Tag = ok ? null : ThemeRole.ErrorText;
        _message.ForeColor = ok ? FocusTheme.SuccessAccent : FocusTheme.ErrorAccent;
        _message.Text = ok
            ? "Sync complete. The live timer follows your other devices."
            : "Check the server URL and token, then try again.";
    }
}
