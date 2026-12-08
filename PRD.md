# Project: "FocusCore" — Native Cross-Platform Task & Pomodoro Suite

## 1. Objective & Philosophy
Build a local-first, ultra-low-resource personal productivity suite inspired by Super Productivity, focused strictly on daily execution: tasks, subtasks, markdown notes, and task-linked Pomodoro/time tracking.
- **Zero WebViews:** No Electron, Tauri, or browser wrappers. Every client must use native OS UI toolkits (<40 MB idle RAM, near-zero idle CPU).
- **Deep OS Shell Integration:** Each platform must feel like a first-class system utility (Main Window with collapsible sidebar + compact Menu Bar popover on macOS, System Tray + Windows Notifications on Windows, Sticky Foreground Notification on Android).
- **Offline-First & Multi-Device Sync:** Instant local SQLite read/write with background delta-sync to a lightweight single-user Go server.

---

## 2. Monorepo & Architecture

```text
/
├── core/                 # Rust shared library (SQLite DB, models, timer engine, sync client)
├── server/               # Go single-binary REST sync server + SQLite
├── clients/
│   ├── windows/          # C# + WinForms (.NET 11), styled to Fluent 2 proportions
│   ├── android/          # Kotlin + Jetpack Compose — Build Second on Windows
│   └── macos/            # Swift + SwiftUI — Built via GitHub Actions / macOS
└── .github/workflows/    # Automated cross-platform & macOS cloud build CI
```

### Shared Core (`/core` — Rust)
- **Bindings:** Uses `uniffi-rs` to auto-generate idiomatic C#, Kotlin, and Swift bindings from Rust structs/traits.
- **Storage:** `rusqlite` in WAL mode.
- **Deterministic Timer Engine:** Calculates remaining/elapsed time from monotonic UTC timestamps (`started_at`, `paused_duration`) rather than relying on fragile background sleep loops. Exposes lightweight state snapshots (`Idle`, `Running { task_id, mode, remaining_sec }`, `Paused`) so OS trays/notifications can render live countdowns cleanly.
- **Sync Engine:** Delta-sync over HTTPS (`POST /sync`) using Last-Write-Wins (LWW) conflict resolution (`updated_at` UTC ms) and soft deletes (`deleted_at`).

### Sync Server (`/server` — Go)
- Single static binary using Go standard library `net/http` + `modernc.org/sqlite` (pure Go, CGO-free).
- Static Bearer token auth (`SYNC_AUTH_TOKEN` env var).
- Endpoints: `POST /sync` (push dirty client rows, return server rows where `updated_at > client_last_sync`), `GET /health`.

---

## 3. Core Functional Requirements

1. **Task & Inbox Management:**
   - Global quick-add for one-off tasks into Inbox (`scheduled_date = NULL`), Today, or a selected Calendar date.
   - Single-level nested subtasks with completion toggles.
   - Plaintext/Markdown notes pane per parent task.
2. **Task-Linked Pomodoro & Time Tracking:**
   - Start/Pause/Stop Pomodoro (configurable work/short-break/long-break) or open-ended Stopwatch directly on any task.
   - Automatically logs completed/stopped intervals to `time_entries` and aggregates daily/task totals.

---

## 4. Platform-Specific Native OS Integrations (Mandatory)

### A. Windows Client (`/clients/windows` — C# & WinForms)
- **Native shell:** Single `1120×780` WinForms window with a `220 px` left sidebar (`68 px` collapsed rail) and five destinations: Today, Inbox, Calendar, Pomodoro, Settings. Today/Inbox use hairline task rows and inline quick add; Calendar uses a native `MonthCalendar` with selected-day tasks; Pomodoro hosts the timer workspace; Settings is embedded in the window rather than a modal dialog.
- **System Tray (Notification Area) Icon:** Persistent `NotifyIcon` displaying active timer status on hover, left-click to show the window, right-click menu (`Pause/Resume`, `Quick Add`, `Settings`, `Quit`).
- **Tray notifications:** Native balloon notifications for break and session moments.
- **Global Hotkey:** System-wide `Ctrl+Shift+Space` to summon the window and focus quick add. Destination shortcuts: `Ctrl+1` Today, `Ctrl+2` Inbox, `Ctrl+3` Calendar, `Ctrl+4` Pomodoro, `Ctrl+,` Settings, `Ctrl+B` sidebar toggle.

### B. Android Client (`/clients/android` — Kotlin & Jetpack Compose)
- **Sticky Foreground Service Notification:** Ongoing, high-priority `ForegroundService` notification (`NotificationCompat.MediaStyle` or custom chronometer) while a Pomodoro/Stopwatch is active—displaying live countdown (`setUsesChronometer(true)` / `setChronometerCountDown(true)`), active task title, and inline action buttons (`Pause`, `Stop`, `Done`) so Android never kills the timer in the background.
- **Quick Settings Tile & Home Screen Widget:** Android `TileService` to start/pause focus from the notification shade, plus a lightweight Glance (`androidx.glance`) home screen widget showing Today's top tasks.

### C. macOS Client (`/clients/macos` — Swift & SwiftUI)
- **Main Desktop Window:** Normal macOS app window (`1180×760` default, Dock icon, hidden/transparent titlebar with native traffic lights) with a Zen-inspired collapsible left sidebar aligned with the unified FocusCore navigation (`Today`, `Inbox`, `Calendar`, `Pomodoro`, `Settings`, plus a low-emphasis secondary `Completed` row, search, and live timer/sync status), rounded inset content canvas, `CalendarView` (month grid + selected-day task list including completed tasks + date-targeted quick add), trailing task detail inspector, and keyboard shortcuts (`Cmd+N`, `Cmd+F`, `Cmd+1/2/3/4` for Today/Inbox/Calendar/Pomodoro, `Cmd+,` Settings, `Ctrl+Cmd+S` sidebar toggle, `Cmd+0` open window, `Space` pause/resume). Closing the window keeps the menu bar extra running.
- **Menu Bar Extra (`MenuBarExtra` / `NSStatusItem`):** Native menu bar item displaying the live `MM:SS` countdown and truncated active task title directly in the macOS top bar. Clicking opens a compact `360 pt` core popover (`MenuBarCoreView`) with the running timer card, active task plus up to 3 Today tasks (falling back to Inbox when Today is empty), quick-add input for Today, and an **Open FocusCore** action.
- **Native macOS Notifications:** `UNUserNotificationCenter` actionable notifications for Pomodoro completion and breaks.
- **Global Shortcut:** System-wide hotkey (`Control+Shift+Space`) to open a compact quick-add popover near the menu bar without forcing open the full window.

---

## 5. Shared SQLite Schema (UUIDv7 PKs, Unix Epoch ms UTC)

```sql
CREATE TABLE tasks (
    id TEXT PRIMARY KEY,
    parent_id TEXT NULL REFERENCES tasks(id) ON DELETE CASCADE,
    title TEXT NOT NULL,
    notes TEXT NOT NULL DEFAULT '',
    status TEXT NOT NULL DEFAULT 'todo', -- 'todo' | 'done'
    scheduled_date TEXT NULL,            -- 'YYYY-MM-DD', NULL = backlog/inbox
    timebox_start_min INTEGER NULL,      -- Legacy compatibility column (unused)
    timebox_duration_min INTEGER NULL,   -- Legacy compatibility column (unused)
    reminder_enabled INTEGER NOT NULL DEFAULT 1,
    sort_order INTEGER NOT NULL DEFAULT 0,
    created_at INTEGER NOT NULL,
    updated_at INTEGER NOT NULL,
    deleted_at INTEGER NULL,
    is_dirty INTEGER NOT NULL DEFAULT 1
);

CREATE TABLE time_entries (
    id TEXT PRIMARY KEY,
    task_id TEXT NOT NULL REFERENCES tasks(id) ON DELETE CASCADE,
    mode TEXT NOT NULL,                  -- 'pomodoro' | 'stopwatch'
    started_at INTEGER NOT NULL,
    ended_at INTEGER NOT NULL,
    duration_sec INTEGER NOT NULL,
    created_at INTEGER NOT NULL,
    updated_at INTEGER NOT NULL,
    deleted_at INTEGER NULL,
    is_dirty INTEGER NOT NULL DEFAULT 1
);

CREATE TABLE sync_meta (
    key TEXT PRIMARY KEY,
    value TEXT NOT NULL
);
```

---

## 6. Execution Milestones (Windows Development Host)

Execute strictly in order. Verify compilation and tests before moving to the next milestone:

1. **Milestone 1 — Go Sync Server (`/server`):** Build Go binary, SQLite schema, Bearer auth, `POST /sync` handler, and conflict-resolution tests.
2. **Milestone 2 — Rust Shared Core (`/core`):** Implement SQLite store, timer state machine, sync client, and `uniffi` bindings (`C#`, `Kotlin`, `Swift`). Run `cargo test` on Windows.
3. **Milestone 3 — Windows Native Client (`/clients/windows`):** Build the WinForms app with the left sidebar (Today, Inbox, Calendar, Pomodoro, Settings), native month calendar, embedded settings, system tray, notifications, and global quick-add hotkey.
4. **Milestone 4 — Android Native Client (`/clients/android`):** Build Jetpack Compose app, Foreground Service sticky timer notification, and Glance widget.
5. **Milestone 5 — macOS Native Client + CI (`/clients/macos` & `.github/workflows/macos.yml`):** Write SwiftUI desktop window + compact `MenuBarExtra` popover + quick-add hotkey popover + `UNUserNotificationCenter` integration, and create a GitHub Actions workflow (`macos-latest`) that compiles the Rust `.xcframework` and packages the macOS `.app` bundle automatically.

**First Action:** Inspect the local Windows environment (`rustc`, `cargo`, `go`, `dotnet`, `java`/`gradle`), report any missing SDKs, and start implementing **Milestone 1 (Go Sync Server)** and **Milestone 2 (Rust Shared Core)**.
