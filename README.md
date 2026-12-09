# FocusCore

Native cross-platform personal productivity suite: tasks, subtasks, markdown notes,
and task-linked Pomodoro/time tracking.

**Local-first, zero WebViews.** Every client uses native OS UI toolkits
(<40 MB idle RAM, near-zero idle CPU).

### Navigation & views

All clients use the same five primary destinations:

- **Today** — open tasks scheduled for today or overdue (`scheduledDate <= today`), with quick add targeting today.
- **Inbox** — open unscheduled tasks (`scheduledDate == nil`), with quick add targeting Inbox.
- **Calendar** — month grid with weekday headers and task-count indicators, selected-day task list (including completed tasks checked off visibly), and date-targeted quick add.
- **Pomodoro** — expanded timer workspace drawing candidate tasks from Today first, then Inbox.
- **Settings** — optional sync and launch-at-login configuration.

**macOS (`⌘1`–`⌘4`, `⌘,`)** uses a standard app window with a collapsible Zen-style left sidebar and an inset content canvas. The compact menu bar popover shows the live timer, active task, and up to 3 open Today tasks (falling back to Inbox when Today is empty), with Today quick add (`⌃⇧Space` globally).

**Windows** uses the same left sidebar plus a native month calendar, tray icon, global quick-add hotkey, and in-window task detail. **Android** uses a permanent left sidebar on tablets/wide windows and a left navigation drawer on phones, with the same destinations and a Compose month calendar.

### Timer and breaks

- A five-second **Get ready** countdown starts every fresh Pomodoro.
- Choose **No breaks**, **5 minutes**, or **10 minutes**. Work rolls into the
  break automatically, then back to idle when the break ends.
- Break and session-end moments get a large above-windows celebration with a
  rotating quote, plus a native notification.
- With an optional sync server configured, the live work/break state follows
  you across Android, macOS, and Windows. Remaining time is derived from shared
  timestamps, so a break started on the laptop appears on the phone.

### Task scheduling

Each task can carry a local plan, synced across devices:

- **Date and optional start time** (`YYYY-MM-DD` + `HH:MM`)
- **Planned duration** in minutes; starting focus on the task uses it as the initial Pomodoro length
- **Reminder time** (default 09:00) with offsets: on the day, 1/2/3 days early, or 1 week early
- **Snooze** for 10 minutes or 1 hour from the reminder notification; snooze state syncs
- **Repeat**: none, daily, weekly, monthly, yearly, every weekday, or custom (interval + day/week/month/year, with selected weekdays for weekly rules)

Reminders are local notifications: Android uses AlarmManager, macOS uses `UNUserNotificationCenter`, and Windows shows a tray reminder popup. Each reminder offers **Snooze 10m**, **Snooze 1h**, and **Complete**. Rescheduling, completing, or changing the reminder clears an active snooze. If a platform cannot deliver a reminder while the app is not running (Windows tray app), it delivers it the next time the app is running.

```
core/              Rust shared library (SQLite, timer engine, sync client)
server/            Go single-binary REST sync server + SQLite
clients/windows/   C# + WinForms (.NET 11); WinUI 3 prototype kept for reference
clients/android/   Kotlin + Jetpack Compose
clients/macos/     Swift + SwiftUI (main desktop window + menu bar extra)
.github/workflows/ Cross-platform CI builds via GitHub Actions
```

## Status

| Milestone | Target | CI |
|---|---|---|
| M0 — Foundation (repo, schema, CI) | done | passing |
| M1 — Go sync server | in progress | passing |
| M2 — Rust shared core | done | passing |
| M3 — Windows client (WinForms) | in progress | passing |
| M4 — Android client (Compose) | in progress | passing |
| M5 — macOS client + CI | in progress | passing |

### Toolchains

| Platform | Stack |
|---|---|
| Android | API 37.1, AGP 9.5.3, Gradle 9.9.3, Kotlin 2.4.21, JDK 25 |
| Windows | .NET 11, WinForms (framework-dependent), Windows SDK 10.0.26100 |
| macOS | Swift 6 / SwiftPM, universal static Rust core |
| Core | Stable Rust, UniFFI + C ABI |

## Build

Each platform builds on GitHub Actions runners (this host has no macOS/Windows toolchains).
See `.github/workflows/`. Releases attach platform artifacts; download from the
[Releases](https://github.com/vikas-kukreti/focuscore/releases) page to test.

## Download

Latest release: **v0.3.15**

| Platform | Download |
|---|---|
| Android (7.0+) | [FocusCore-0.3.15-release.apk](https://github.com/vikas-kukreti/focuscore/releases/download/v0.3.15/FocusCore-0.3.15-release.apk) |
| Windows x64 | [FocusCore-0.3.15-windows-x64.exe](https://github.com/vikas-kukreti/focuscore/releases/download/v0.3.15/FocusCore-0.3.15-windows-x64.exe) |
| macOS 13+ (universal) | [FocusCore-0.3.15-macos.dmg](https://github.com/vikas-kukreti/focuscore/releases/download/v0.3.15/FocusCore-0.3.15-macos.dmg) |

Checksums are listed in the [release notes](https://github.com/vikas-kukreti/focuscore/releases/tag/v0.3.15).

### Windows prerequisites

The Windows download is a small framework-dependent executable. Install the
[.NET 11 Desktop Runtime](https://dotnet.microsoft.com/download/dotnet/11.0)
once before launching it on a clean PC. There is no Windows App SDK, ONNX, or
DirectML requirement. Most Windows 10 and 11 development machines already have
the .NET Desktop Runtime; without it Windows shows the standard install prompt
instead of starting.

## Sync Server

FocusCore works completely locally without a server. If you want cross-device
task and live timer/break sync, install the standalone `fcs` sync server on any
machine on your home network or tailnet (no root or admin privileges required).

### Install

**Linux / WSL / macOS:**

```bash
curl -fsSL https://github.com/vikas-kukreti/focuscore/releases/latest/download/install-server.sh | bash
```

**Windows (PowerShell):**

```powershell
irm https://github.com/vikas-kukreti/focuscore/releases/latest/download/install-server.ps1 | iex
```

Both installers verify the binary against `focuscore-server-SHA256SUMS`, install
`fcs` to a user-local directory (`~/.local/bin/fcs` or `%LOCALAPPDATA%\FocusCore\bin\fcs.exe`),
generate a random Bearer token, configure login autostart, and start the server.

To inspect an installer before running it:

```bash
curl -fsSLO https://github.com/vikas-kukreti/focuscore/releases/latest/download/install-server.sh
less install-server.sh
bash install-server.sh
```

```powershell
Invoke-WebRequest https://github.com/vikas-kukreti/focuscore/releases/latest/download/install-server.ps1 -OutFile install-server.ps1
Get-Content .\install-server.ps1
.\install-server.ps1
```

Installer flags:
- Linux/WSL/macOS: `--no-autostart`, `--bind <addr>`, `--version <tag>`, `--help` (when piping to `bash`, pass flags after `bash -s -- ...`).
- Windows: `-NoAutostart`, `-Bind <addr>`, `-Version <tag>`, `-Help`.

### Management commands

| Command | Purpose |
|---|---|
| `fcs install` | Create config/data dirs, pick port (`5123` or random free port), generate token, optionally enable autostart, start, and show pairing QR |
| `fcs pair` | Display pairing QR code, URI, server URL, and token (`--no-qr` suppresses QR graphic) |
| `fcs start` | Start the sync server in the background (pass `--foreground` to stay attached) |
| `fcs stop` | Stop the background server cleanly and remove its PID file |
| `fcs restart` | Stop and start the server |
| `fcs status` | Show running state, bind address, LAN URL(s), token, paths, autostart state, and version |
| `fcs serve` | Run the HTTP sync server in the foreground |
| `fcs autostart [on\|off\|status]` | Enable (default), disable, or inspect login autostart |
| `fcs update` | Check latest GitHub release, verify SHA-256, and update `fcs` in place |
| `fcs uninstall` | Stop server, remove autostart and binary (`--purge` also deletes config, DB, and logs) |
| `fcs version` / `fcs help` | Print version or command help |

### Config and data locations

| Platform | Config (`server.json`) | Database & PID | Logs (`server.log`) |
|---|---|---|---|
| Linux / WSL | `~/.config/focuscore/server.json` | `~/.local/share/focuscore/` | `~/.local/state/focuscore/server.log` |
| macOS | `~/Library/Application Support/FocusCore/server.json` | `~/Library/Application Support/FocusCore/` | `~/Library/Logs/FocusCore/server.log` |
| Windows | `%LOCALAPPDATA%\FocusCore\server.json` | `%LOCALAPPDATA%\FocusCore\` | `%LOCALAPPDATA%\FocusCore\server.log` |

Config files are created with `0600` permissions on Unix. Environment variables
`FOCUSCORE_ADDR`, `FOCUSCORE_DB`, and `SYNC_AUTH_TOKEN` override `server.json`
when set. On Linux/WSL without systemd (for example, WSL2 before systemd is
enabled), `fcs autostart` exits with a message while `fcs start` / `fcs stop`
continue to work manually.

### Connect your clients

`fcs install` prints a **Scan to connect** QR code at the end of setup. To show it again anytime, run `fcs pair` (or `fcs pair --no-qr` for scripts). The pairing payload uses `focuscore://pair?v=1&url=<url>&token=<token>` and selects your primary LAN URL (default port `5123`, or a persisted random free port in `49152–65535` if `5123` was occupied at install time).

- **Android:** Open **Settings → Cross-device sync**, tap **Scan QR code** and point the camera at the terminal QR code (or open a `focuscore://pair?...` link), or enter **Server URL** and **Bearer token** manually, tap **Save**, then **Sync now**.
- **macOS:** Run `fcs status` or `fcs pair --no-qr` to copy **Server URL** and **Auth token**, open **Settings** in the main FocusCore window (`Cmd+,`), enter **Server URL** and **Access token**, click **Save**, then **Sync Now**.
- **Windows:** Run `fcs status` or `fcs pair --no-qr` to copy **Server URL** and **Auth token**, open **Settings → Cross-device sync**, enter **Server URL** and **Bearer token**, click **Save**, then **Sync now**.

Existing installs whose `server.json` already specifies `0.0.0.0:8080` keep working unchanged; to switch an existing install to port `5123`, run `fcs install --bind 0.0.0.0:5123`.

### Network and security guidance

- **Local network (LAN):** By default `fcs` binds `0.0.0.0:5123` (falling back to a persisted free port in `49152–65535` if `5123` is busy) over plain HTTP and requires a generated 256-bit Bearer token (`fcs` refuses to bind a non-loopback address with an empty token). On Windows, allow the Windows Defender Firewall prompt for Private networks if prompted.
- **Public internet / remote access:** Do **not** port-forward the server's raw HTTP port directly to the internet. Use [Tailscale](https://tailscale.com/) (recommended) or put `fcs` behind an HTTPS reverse proxy (Caddy, Nginx, Cloudflare Tunnel) bound to `127.0.0.1:5123`.
- **Keep tokens out of shell history:** Read your token from `fcs status` or `fcs pair` instead of passing secrets inline in interactive shell commands. Tokens are never written to `server.log`.

## Design

Product and UI direction live in [DESIGN-BRIEF.md](DESIGN-BRIEF.md). The v2
Stone & Slate reference kit is in [design/ui-kit](design/ui-kit).

## License

MIT
