using System;
using System.Drawing;
using System.Threading.Tasks;
using System.Windows.Forms;

namespace FocusCore.WinForms;

/// <summary>
/// Embedded sync and startup settings view hosted inside the main window's
/// Settings destination.
/// </summary>
internal sealed class SettingsPanel : UserControl
{
    private readonly Panel _header;
    private readonly Panel _headerDivider;
    private readonly Label _titleLabel;
    private readonly Label _subtitleLabel;
    private readonly Panel _scrollHost;
    private readonly Panel _contentCol;

    private readonly RoundedPanel _syncCard;
    private readonly Label _syncSectionLabel;
    private readonly Label _serverCaption;
    private readonly RoundedPanel _serverHost;
    private readonly TextBox _server = new();
    private readonly Label _tokenCaption;
    private readonly RoundedPanel _tokenHost;
    private readonly TextBox _token = new();
    private readonly StatusDot _statusDot = new();
    private readonly Label _statusText = new();
    private readonly Label _message = new();
    private readonly RoundedButton _disconnect;
    private readonly RoundedButton _sync;
    private readonly RoundedButton _save;

    private readonly RoundedPanel _startupCard;
    private readonly Label _startupSectionLabel;
    private readonly ToggleSwitch _autostart = new();
    private readonly Label _autostartTitle;
    private readonly Label _autostartDesc;
    private readonly RoundedButton _startMenuBtn;

    private readonly Label _versionLabel;

    private bool _syncSucceeded;
    private bool _syncError;
    private bool _syncBusy;

    public event Action<bool>? SyncSettingsApplied;

    public SettingsPanel()
    {
        Dock = DockStyle.Fill;
        BackColor = FocusTheme.Bg;
        ForeColor = FocusTheme.Text;
        Font = FocusTheme.Ui(9.5f);
        Tag = ThemeRole.BgPanel;

        _header = new Panel
        {
            Dock = DockStyle.Top,
            Height = 68,
            BackColor = FocusTheme.Bg,
            Tag = ThemeRole.BgPanel,
        };
        Controls.Add(_header);

        _headerDivider = new Panel
        {
            Dock = DockStyle.Bottom,
            Height = 1,
            BackColor = FocusTheme.Outline,
            Tag = ThemeRole.Hairline,
        };
        _header.Controls.Add(_headerDivider);

        _titleLabel = new Label
        {
            Text = "Settings",
            Font = FocusTheme.Ui(15f, FontStyle.Bold),
            ForeColor = FocusTheme.Text,
            BackColor = Color.Transparent,
            Tag = ThemeRole.PrimaryText,
        };
        _header.Controls.Add(_titleLabel);

        _subtitleLabel = new Label
        {
            Text = "Local-first. Sync is optional and never a second account.",
            Font = FocusTheme.Ui(9f),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
            AutoEllipsis = true,
            Tag = ThemeRole.MutedText,
        };
        _header.Controls.Add(_subtitleLabel);

        _scrollHost = new Panel
        {
            Dock = DockStyle.Fill,
            AutoScroll = true,
            BackColor = FocusTheme.Bg,
            Tag = ThemeRole.BgPanel,
        };
        Controls.Add(_scrollHost);
        _scrollHost.BringToFront();

        _contentCol = new Panel
        {
            BackColor = FocusTheme.Bg,
            Tag = ThemeRole.BgPanel,
        };
        _scrollHost.Controls.Add(_contentCol);

        // Sync card -----------------------------------------------------------
        _syncCard = new RoundedPanel
        {
            CornerRadius = 10,
            Role = RoundedPanelRole.Surface,
        };
        _contentCol.Controls.Add(_syncCard);

        _syncSectionLabel = new Label
        {
            Text = "CROSS-DEVICE SYNC",
            Font = FocusTheme.Ui(8.25f, FontStyle.Bold),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
            Tag = ThemeRole.MutedText,
        };
        _syncCard.Controls.Add(_syncSectionLabel);

        _serverCaption = new Label
        {
            Text = "Server URL",
            Font = FocusTheme.Ui(8.75f),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
            Tag = ThemeRole.MutedText,
        };
        _syncCard.Controls.Add(_serverCaption);

        _serverHost = CreateFieldHost(_server, password: false, "https://focus.example.com");
        _server.AccessibleName = "Sync server URL";
        _server.KeyDown += Field_KeyDown;
        _syncCard.Controls.Add(_serverHost);

        _tokenCaption = new Label
        {
            Text = "Bearer token",
            Font = FocusTheme.Ui(8.75f),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
            Tag = ThemeRole.MutedText,
        };
        _syncCard.Controls.Add(_tokenCaption);

        _tokenHost = CreateFieldHost(_token, password: true, "Paste your token");
        _token.AccessibleName = "Bearer token";
        _token.KeyDown += Field_KeyDown;
        _syncCard.Controls.Add(_tokenHost);

        _statusDot.DotColor = FocusTheme.TextMuted;
        _syncCard.Controls.Add(_statusDot);

        _statusText.Text = "Local only — no server configured";
        _statusText.Font = FocusTheme.Ui(9f);
        _statusText.ForeColor = FocusTheme.TextMuted;
        _statusText.BackColor = Color.Transparent;
        _statusText.AutoEllipsis = true;
        _syncCard.Controls.Add(_statusText);

        _message.Text = "The active timer and break stay in sync across devices.";
        _message.Font = FocusTheme.Ui(8.75f);
        _message.ForeColor = FocusTheme.TextMuted;
        _message.BackColor = Color.Transparent;
        _message.AutoEllipsis = true;
        _message.Tag = ThemeRole.MutedText;
        _syncCard.Controls.Add(_message);

        _disconnect = FocusTheme.SecondaryButton("Disconnect");
        _disconnect.Role = ButtonRole.Destructive;
        _disconnect.Click += (_, _) => Disconnect();
        _syncCard.Controls.Add(_disconnect);

        _sync = FocusTheme.SecondaryButton("Sync now");
        _sync.Click += async (_, _) => await SyncNow();
        _syncCard.Controls.Add(_sync);

        _save = FocusTheme.PrimaryButton("Save");
        _save.Click += (_, _) => Save();
        _syncCard.Controls.Add(_save);

        // Startup card --------------------------------------------------------
        _startupCard = new RoundedPanel
        {
            CornerRadius = 10,
            Role = RoundedPanelRole.Surface,
        };
        _contentCol.Controls.Add(_startupCard);

        _startupSectionLabel = new Label
        {
            Text = "STARTUP",
            Font = FocusTheme.Ui(8.25f, FontStyle.Bold),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
            Tag = ThemeRole.MutedText,
        };
        _startupCard.Controls.Add(_startupSectionLabel);

        _autostart.Checked = SystemIntegration.IsAutostartEnabled();
        _autostart.AccessibleName = "Start with Windows";
        _autostart.CheckedChanged += (_, _) =>
        {
            SystemIntegration.SetAutostart(_autostart.Checked);
            _message.Tag = null;
            _message.ForeColor = FocusTheme.SuccessAccent;
            _message.Text = _autostart.Checked
                ? "FocusCore will start with Windows."
                : "FocusCore will not start automatically.";
        };
        _startupCard.Controls.Add(_autostart);

        _autostartTitle = new Label
        {
            Text = "Start with Windows",
            Font = FocusTheme.Ui(9.5f),
            ForeColor = FocusTheme.Text,
            BackColor = Color.Transparent,
            Tag = ThemeRole.PrimaryText,
        };
        _startupCard.Controls.Add(_autostartTitle);

        _autostartDesc = new Label
        {
            Text = "Registers under HKCU; no admin required.",
            Font = FocusTheme.Ui(8.5f),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
            AutoEllipsis = true,
            Tag = ThemeRole.MutedText,
        };
        _startupCard.Controls.Add(_autostartDesc);

        _startMenuBtn = FocusTheme.SecondaryButton("Add Start menu shortcut");
        _startMenuBtn.Click += (_, _) =>
        {
            bool added = SystemIntegration.AddStartMenuShortcut();
            _message.Tag = added ? null : ThemeRole.ErrorText;
            _message.ForeColor = added ? FocusTheme.SuccessAccent : FocusTheme.ErrorAccent;
            _message.Text = added ? "Start menu shortcut added." : "Could not add the shortcut.";
        };
        _startupCard.Controls.Add(_startMenuBtn);

        var ver = typeof(SettingsPanel).Assembly.GetName().Version;
        string verText = ver is null ? "0.3.12" : $"{ver.Major}.{ver.Minor}.{ver.Build}";
        _versionLabel = new Label
        {
            Text = $"FocusCore {verText} · One thing at a time.",
            Font = FocusTheme.Ui(8.5f),
            ForeColor = FocusTheme.TextMuted,
            BackColor = Color.Transparent,
            Tag = ThemeRole.MutedText,
        };
        _contentCol.Controls.Add(_versionLabel);

        ReloadFieldsFromIntegration();
        _scrollHost.Resize += (_, _) => LayoutContent();
        Resize += (_, _) => LayoutContent();
        LayoutContent();
    }

    private int S(int px) => LogicalToDeviceUnits(px);

    private static RoundedPanel CreateFieldHost(TextBox box, bool password, string placeholder)
    {
        var host = new RoundedPanel
        {
            CornerRadius = 6,
            Role = RoundedPanelRole.Subtle,
        };
        box.BorderStyle = BorderStyle.None;
        box.BackColor = FocusTheme.SurfaceSubtle;
        box.ForeColor = FocusTheme.Text;
        box.Font = FocusTheme.Ui(9.75f);
        box.UseSystemPasswordChar = password;
        box.PlaceholderText = placeholder;
        host.Controls.Add(box);
        return host;
    }

    private void Field_KeyDown(object? sender, KeyEventArgs e)
    {
        if (e.KeyCode == Keys.Enter)
        {
            e.Handled = true;
            e.SuppressKeyPress = true;
            Save();
        }
    }

    public void ReloadFieldsFromIntegration()
    {
        _server.Text = SystemIntegration.GetSyncServerURL();
        _token.Text = SystemIntegration.GetSyncToken();
        _autostart.Checked = SystemIntegration.IsAutostartEnabled();
        UpdateConfiguredStatus();
    }

    public void SyncFromExternalState(bool isSynced, bool isError)
    {
        if (_syncBusy) return;
        _syncSucceeded = isSynced;
        _syncError = isError;
        UpdateConfiguredStatus();
    }

    public void ApplyTheme()
    {
        FocusTheme.ApplyThemeTree(this);
        _server.BackColor = FocusTheme.SurfaceSubtle;
        _server.ForeColor = FocusTheme.Text;
        _token.BackColor = FocusTheme.SurfaceSubtle;
        _token.ForeColor = FocusTheme.Text;
        UpdateConfiguredStatus();
    }

    public void LayoutContent()
    {
        int padX = S(22);
        _header.Height = S(68);
        _titleLabel.SetBounds(padX, S(12), Math.Max(S(160), _header.ClientSize.Width - padX * 2), S(26));
        _subtitleLabel.SetBounds(padX, S(39), Math.Max(S(200), _header.ClientSize.Width - padX * 2), S(18));

        int availW = Math.Max(S(460), _scrollHost.ClientSize.Width);
        int colW = Math.Min(S(640), availW - padX * 2);
        int colX = Math.Max(padX, (availW - colW) / 2);
        int cardPad = S(18);
        int innerW = colW - cardPad * 2;

        // Sync card layout
        _syncSectionLabel.SetBounds(cardPad, S(16), innerW, S(16));
        _serverCaption.SetBounds(cardPad, S(40), innerW, S(18));
        _serverHost.SetBounds(cardPad, S(60), innerW, S(34));
        int serverTextH = Math.Max(16, _server.PreferredHeight);
        _server.SetBounds(S(10), Math.Max(2, (_serverHost.Height - serverTextH) / 2), innerW - S(20), serverTextH);

        _tokenCaption.SetBounds(cardPad, S(104), innerW, S(18));
        _tokenHost.SetBounds(cardPad, S(124), innerW, S(34));
        int tokenTextH = Math.Max(16, _token.PreferredHeight);
        _token.SetBounds(S(10), Math.Max(2, (_tokenHost.Height - tokenTextH) / 2), innerW - S(20), tokenTextH);

        int dotSize = S(7);
        _statusDot.SetBounds(cardPad, S(175), dotSize, dotSize);
        _statusText.SetBounds(cardPad + dotSize + S(8), S(168), innerW - dotSize - S(8), S(20));
        _message.SetBounds(cardPad, S(192), innerW, S(20));

        int btnY = S(222);
        int btnH = S(32);
        int saveW = S(92);
        int syncW = S(98);
        int discW = S(102);
        _save.SetBounds(cardPad + innerW - saveW, btnY, saveW, btnH);
        _sync.SetBounds(_save.Left - syncW - S(8), btnY, syncW, btnH);
        _disconnect.SetBounds(cardPad, btnY, discW, btnH);

        int syncCardH = btnY + btnH + S(18);
        _syncCard.SetBounds(0, 0, colW, syncCardH);

        // Startup card layout
        int startupY = _syncCard.Bottom + S(14);
        _startupSectionLabel.SetBounds(cardPad, S(16), innerW, S(16));
        int swW = S(38);
        int swH = S(20);
        _autostart.SetBounds(cardPad, S(46), swW, swH);

        int shortcutW = S(198);
        int shortcutH = S(30);
        _startMenuBtn.SetBounds(cardPad + innerW - shortcutW, S(41), shortcutW, shortcutH);

        int textLeft = _autostart.Right + S(12);
        int textW = Math.Max(S(120), _startMenuBtn.Left - textLeft - S(12));
        _autostartTitle.SetBounds(textLeft, S(38), textW, S(20));
        _autostartDesc.SetBounds(textLeft, S(58), textW, S(18));

        int startupCardH = S(92);
        _startupCard.SetBounds(0, startupY, colW, startupCardH);

        _versionLabel.SetBounds(0, _startupCard.Bottom + S(14), colW, S(20));
        _contentCol.SetBounds(colX, S(20), colW, _versionLabel.Bottom + S(20));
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
            if (_syncSucceeded)
            {
                _statusText.Text = "Synced";
                _statusText.ForeColor = FocusTheme.SuccessAccent;
                _statusDot.DotColor = FocusTheme.SuccessAccent;
            }
            else if (_syncError)
            {
                _statusText.Text = "Sync error — check connection and try again";
                _statusText.ForeColor = FocusTheme.ErrorAccent;
                _statusDot.DotColor = FocusTheme.ErrorAccent;
            }
            else
            {
                _statusText.Text = "Sync configured — press Sync now to connect";
                _statusText.ForeColor = FocusTheme.PauseAccent;
                _statusDot.DotColor = FocusTheme.PauseAccent;
            }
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
        _syncSucceeded = false;
        _syncError = false;
        _message.Tag = null;
        _message.ForeColor = FocusTheme.SuccessAccent;
        _message.Text = "Disconnected. Everything stays on this PC.";
        UpdateConfiguredStatus();
        SyncSettingsApplied?.Invoke(false);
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
        _syncSucceeded = false;
        _syncError = false;
        _message.Tag = null;
        _message.ForeColor = FocusTheme.SuccessAccent;
        _message.Text = Configured
            ? "Saved. Press Sync now to connect."
            : "Saved. Everything stays on this PC.";
        UpdateConfiguredStatus();
        SyncSettingsApplied?.Invoke(false);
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
        _syncBusy = true;
        _save.Enabled = false;
        _sync.Enabled = false;
        _disconnect.Enabled = false;
        _statusText.Text = "Syncing…";
        _statusText.ForeColor = FocusTheme.PauseAccent;
        _statusDot.DotColor = FocusTheme.PauseAccent;
        _message.Tag = ThemeRole.MutedText;
        _message.ForeColor = FocusTheme.TextMuted;
        _message.Text = "Talking to the server…";

        bool ok = await Task.Run(() =>
            CoreService.Instance.Sync(server, token) == 0 &&
            CoreService.Instance.SyncTimer(server, token) == 0);

        _syncBusy = false;
        _save.Enabled = true;
        _sync.Enabled = true;
        _disconnect.Enabled = true;
        _syncSucceeded = ok;
        _syncError = !ok;
        _statusText.Text = ok ? "Synced just now" : "Sync failed";
        _statusText.ForeColor = ok ? FocusTheme.SuccessAccent : FocusTheme.ErrorAccent;
        _statusDot.DotColor = ok ? FocusTheme.SuccessAccent : FocusTheme.ErrorAccent;
        _message.Tag = ok ? null : ThemeRole.ErrorText;
        _message.ForeColor = ok ? FocusTheme.SuccessAccent : FocusTheme.ErrorAccent;
        _message.Text = ok
            ? "Sync complete. The live timer follows your other devices."
            : "Check the server URL and token, then try again.";

        SyncSettingsApplied?.Invoke(ok);
    }
}
