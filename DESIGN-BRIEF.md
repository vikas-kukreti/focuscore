# FocusCore — Design Brief

**Revision:** 2 · **Version:** 0.3.10 · **Design direction:** Native OS surfaces & materials (Stone & Slate fallback) · **Updated:** 2026-12-08

This document is the source of truth for product context, feature scope, platform
differences, and visual direction. Share it with a design tool or designer as-is.
A ready-to-paste prompt is at the end.

The v2 direction incorporates the supplied UI kit in `design/ui-kit/`
(`DESIGN.md` plus Android, macOS, and Windows HTML specs). Where the kit and the
shipped 0.3.5 app differ, this brief states the target direction explicitly.

> **Direction in one line.** One calm rhythm on every platform:
> unified FocusCore destinations (`Today`, `Inbox`, `Calendar`, `Pomodoro`,
> `Settings`), inline quick-add, hairline task list, and honest sync state.
> Each client inherits its host platform's native background, material, and
> control styling (with Stone & Slate as the calm fallback), paired with one
> restrained accent and status tokens, no neon.

---

## 1. What FocusCore is

FocusCore is a **local-first personal productivity suite** for people who want to
decide what to do and actually start. It combines:

- A clean task list with one level of subtasks and markdown notes.
- A task-linked Pomodoro timer and stopwatch.
- Configurable breaks and celebratory moments.
- Optional cross-device sync.

It is a **native desktop and mobile app**, not a web app in a wrapper. Every
client uses the operating system's real UI toolkit and the shared Rust core.
There is no Electron, Tauri, or embedded browser.

**Tagline:** _One thing at a time._

**One-sentence pitch:** FocusCore turns a task list into a calm daily plan, then
keeps one timer — and one break — in sync across your phone, laptop, and desktop.

---

## 2. Product principles

1. **Calm, not gamified.** No streak guilt, no coins, no cartoon mascots. The app
   should feel like a quiet utility that respects attention.
2. **One obvious next action.** The primary screen always answers: _what am I
   working on, and how long is left?_
3. **One vertical rhythm.** The same stack works everywhere: focus card first,
   then capture, then the list, then the truth. Learn it once, use it on every
   platform.
4. **Native by default.** Real menus, real notifications, real tray/menu-bar
   presence, real OS shortcuts. The app should feel installed, not visited.
5. **Local-first, sync optional.** Everything works offline. Sync is an opt-in
   convenience, never a requirement or a second account.
6. **Tiny and fast.** Under 40 MB idle RAM, near-zero idle CPU, small downloads
   (Windows exe ≈ 5.7 MiB, Android APK ≈ 3.0 MiB, macOS DMG ≈ 9.3 MiB).
7. **Honest state.** If sync is off or stale, say so plainly. Never fake a
   connected state.

### What v2 changes from the 0.3.5 layout

- **Native surfaces first, Stone & Slate as fallback.** Each client inherits
  the host OS's own background, material, and semantic control colors — macOS
  window/sidebar/popover materials and AppKit semantic colors (`.controlAccentColor`),
  Windows `SystemColors` and .NET 11 `SystemColorMode.System` dark mode, and
  Android 12+ Material 3 dynamic color — falling back to Stone & Slate where
  dynamic/system dark themes are unavailable.
- **Unified task surface.** All three platforms use the same five-destination
  model and the same task/calendar surface rhythm; the shell adapts to each OS
  (windowed sidebar, permanent rail, or mobile drawer) and sync state lives in
  the sidebar/footer.
- **Unified FocusCore navigation.** Desktop and mobile clients are converging
  on five primary destinations — **Today** (scheduled today or overdue),
  **Inbox** (unscheduled), **Calendar** (month grid + per-day view),
  **Pomodoro** (timer workspace), and **Settings** — plus a low-emphasis way to
  inspect completed tasks. (The initial Android/Windows v2 baseline shipped with
  `Today | All` segmented filtering before aligning to the unified model.)
- **Micro-interactions get names.** Breathing status dot, 5-second get-ready
  ring, animated checkmark, `Advanced to Tomorrow` toast, and progressive
  disclosure on desktop row actions.
- **Windows targets Fluent 2 proportions in WinForms.** The reference kit is
  labelled WinUI 3; that is a visual target only. Production stays WinForms to
  keep the exe small. Do not introduce Windows App SDK, WinUI 3, or a hard Mica
  dependency.

---

## 3. Who it is for

- Knowledge workers and indie makers who plan their day in blocks.
- Students and deep-work practitioners who use Pomodoro but dislike bloated apps.
- People who work across two or three devices and want the timer to follow them.
- Users on older or low-spec hardware who notice when an app eats battery or RAM.

**Jobs to be done**

- "Help me get everything out of my head quickly."
- "Show me what matters today, not my entire backlog."
- "Start a focus session without configuring a project system."
- "Tell me when to stop and take a break."
- "Keep the same timer running when I move from my laptop to my phone."

---

## 4. Platforms and constraints

| Platform | Technology | Minimum OS | Distribution | Current size |
|---|---|---|---|---|
| Android | Kotlin + Jetpack Compose (Material 3) | Android 7.0 (API 24), targets API 37 | APK | ≈ 3.0 MB |
| Windows | C# + WinForms (.NET 11), styled to Fluent 2 proportions | Windows 10/11 x64 | Single framework-dependent `.exe`; needs .NET 11 Desktop Runtime | ≈ 5.7 MiB |
| macOS | Swift 6 + SwiftUI | macOS 13+ (universal: Apple Silicon + Intel) | DMG | ≈ 9.3 MB |

**Shared core:** Rust + SQLite (WAL), exposed to each client. The same data model,
repeat logic, and timer engine run everywhere.

**Design implications**

- Layouts must be achievable with native controls; avoid custom rendering that
  would force a heavier runtime.
- **Windows is WinForms, not WinUI 3.** Use Fluent 2 proportions, spacing, and
  control shapes, but approximate Mica with tonal surfaces. No Windows App SDK
  dependency, no Acrylic/Mica requirement, no 90 MB runtime payload.
- **macOS uses a main desktop window plus a compact menu-bar extra.** The primary
  surface is a resizable macOS window (`1180×760` default, `900×600` minimum)
  with a Dock icon, Zen-inspired collapsible left sidebar (`Today`, `Inbox`,
  `Calendar`, `Pomodoro`, `Settings`, plus secondary `Completed`), rounded inset
  content canvas, and trailing task detail inspector; the `360 pt` menu bar
  popover stays focused on glanceable timer controls, active/Today tasks (with
  Inbox fallback), and Today quick add.
- **Windows and Android follow the same unified destination model** (`Today`,
  `Inbox`, `Calendar`, `Pomodoro`, `Settings`, plus secondary `Completed`) using
  platform-native shells in follow-up passes.
- Android must survive process death and show a persistent foreground-service
  notification while a timer is active.
- Dark mode is a first-class theme on all three.

---

## 5. Feature inventory

### 5.1 Tasks and list

- **Inline quick-add** at the top of task lists and the selected Calendar day:
  one field, plus a compact repeat chip and submit on Enter. Quick add targets
  today in `Today`, unscheduled (`nil`) in `Inbox`, and the selected date on
  `Calendar`.
- **Unified smart views (`Today`, `Inbox`, `Calendar`)** plus a low-emphasis
  `Completed` view:
  - **Today:** open tasks scheduled for today or overdue (`scheduledDate != nil && startOfDay <= today`).
  - **Inbox:** open unscheduled tasks (`scheduledDate == nil`).
  - **Calendar:** 7-column month grid (`Calendar.current`, `firstWeekday`) with
    task-count dots/badges, plus the selected day's task list (including
    completed tasks checked off visibly) and date-targeted quick add.
  - **Completed:** low-emphasis secondary access for finished one-off tasks.
- Complete / uncomplete with a rounded-square checkbox.
- Delete with confirmation (destructive action is always confirmed).
- Edit title and notes in a task detail screen.
- **Notes:** plain text / markdown, per parent task. No rendered preview required.
- **Subtasks:** single-level nesting (parent → child) supported by the shared data
  model; keep the UI lightweight and optional.
- Sort: incomplete first, then manual sort order, then title.
- Selecting a row arms it for the timer; the play action starts focus.
- On desktop, row play actions use progressive disclosure: hidden until hover,
  keyboard focus, or selection. Always visible on touch.

### 5.2 Repeat rules

Five options, presented as compact chips or a menu:

| Rule | Behavior |
|---|---|
| None | One-off task |
| Daily | Repeats every day |
| Weekdays | Monday–Friday |
| Weekly | Same weekday next week |
| Monthly | Same day next month (clamped to month length) |

Compact UI labels the first option **Once**; full-width forms may use **No
repeat**. The quick-add chip cycles `Once → Daily → Weekdays → Weekly → Monthly`
on tap so capture stays one-handed.

Completing a **repeating** task advances its scheduled date and keeps it open.
Show a short, non-blocking toast: **“Advanced to Tomorrow”** (or the matching
next date). Completing a **one-off** task marks it done.

### 5.3 Focus timer

- Task-linked **Pomodoro** or open-ended **Stopwatch**.
- Pomodoro lengths: **15, 25, 45, 60 minutes** (default 25).
- Controls: **Start, Pause, Resume, Stop**.
- Every fresh timer begins with a **5-second “Get ready” countdown**: a calm
  radial ring sweeps from 5 → 1 around a large numeral, with “Start working in a
  moment.” The timer does not count work until the ring reaches zero.
- **Esc** cancels the get-ready countdown cleanly back to `READY`.
- Remaining time is derived from timestamps, not a fragile tick loop, so it stays
  correct after sleep, backgrounding, or a device switch.
- Live states: `Idle`, `Starting` (get ready), `Running`, `Paused`.
- Status labels: **READY / GET READY / FOCUSING / BREAK / PAUSED / BREAK PAUSED**.
- A **breathing status dot** (2.6 s opacity pulse, 0.95 → 0.40) accompanies
  `FOCUSING` and `BREAK`. It is decorative; the text label always carries the
  state.
- **Space** toggles pause/resume on desktop when focus is not in a text field.

### 5.4 Breaks and celebrations

- Break length per session: **Off**, **5m**, **10m** in compact chips; full labels
  **No breaks**, **5 minutes**, **10 minutes** where space allows.
- Work rolls automatically into the break, then back to **idle** when the break
  ends. No manual “start break” step is required; the celebration’s `Start
  break` action acknowledges the moment and reveals the already-running break
  timer.
- Three celebration moments:
  1. **Break time** — work finished, break begins.
  2. **Break complete** — break ended.
  3. **Session complete** — a session with breaks disabled ends.
- Celebrations appear as a **fullscreen dimmed overlay with a centered card**
  above other windows, with a native notification as backup.
- Each celebration shows a title, a short subtitle, a **rotating quote**, and a
  single primary action (`Start break` or `Got it`).
- Titles and subcopy:
  - `Break time` · “5-minute break begins now.”
  - `Break complete` · “Ready when you are.”
  - `Session complete` · “25m logged · {task}”
- **100 break quotes** and **100 end-of-session quotes** per platform. Quotes are
  short, dry, human, and never repeat the immediately previous one.
- Celebration accents: break = sage/teal, break complete = green, session
  complete = amber.
- The macOS celebration card is ≈ 400 pt wide; the Windows card stays 560×320;
  Android uses a large elevated card. All three sit centered on a fullscreen
  dimmed scrim.

### 5.5 Time tracking

- Completed or stopped intervals are logged automatically.
- Each entry records task, mode (`pomodoro` / `stopwatch`), start, end, duration.
- Aggregate daily and per-task totals.
- Time is local and syncs like any other data.

### 5.6 Optional cross-device sync

- Configure a **server URL** and **Bearer token** in Settings.
- Sync states: **Local only / Synced / Syncing… / Sync error / Not synced**.
- Show “last synced” relative time.
- One live timer per account, shared by every device.
- Starting, pausing, stopping, or entering a break on one device updates the
  others; remaining time is recomputed from shared timestamps.
- Conflict resolution is last-write-wins by `updated_at`.
- Sync must be explainable in one short settings section; it is not a core
  onboarding step.
- The truth lives in a quiet footer chip: “Stored locally on this phone.” /
  “Stored locally on this Mac.” / the live sync state. Tapping it opens Settings.

### 5.7 OS integrations

**Android**

- **Responsive shell:** a permanent `232 dp` left sidebar on tablets/wide
  windows with `Today`, `Inbox`, `Calendar`, `Pomodoro`, `Settings` (plus
  low-emphasis `Completed`), search, live timer status, and sync status. On
  phones, a four-item bottom navigation (`Tasks`, `Calendar`, `Pomodoro`,
  `Settings`) sits alongside a left `ModalNavigationDrawer` for
  `Today`/`Inbox`/`Completed`, search, and sync/timer status.
- **Top app bar (narrow):** menu button, current destination title/subtitle,
  compact timer chip, and search toggle. Wide windows use the persistent
  sidebar instead of a menu button.
- **Capture & editing:** circular FAB opens a task composer sheet with title,
  notes, contextual date, and repeat. Task rows expose Schedule/Repeat sheets;
  a date picker can move tasks between Today, Inbox, and Calendar days.
- **Dark mode:** AMOLED pure-black canvas with elevated charcoal cards/sheets
  and a periwinkle-blue accent; light mode keeps the warm paper palette.
- **Pomodoro:** full-screen ring timer with Pomo/Stopwatch tabs, task picker
  sheet, and Focus Statistics (summary cards, range breakdown, recent records).
- Sticky foreground-service notification with a live countdown, task title, and
  inline **Pause / Stop / Done** actions.
- Notification states: `Focusing · N min left`, `Paused · N min left`,
  `Get ready · starting in N`.
- **Quick Settings tile** to start/pause focus from the shade.
- **Home screen widget** (Glance): “Today”, open count, active timer line, up to
  5 task rows with play buttons.
- Full-screen celebration notification for break/session moments.

**Windows**

- Single **1120×780** main window, Fluent 2-inspired but WinForms-achievable:
  native title bar, a `220 px` left sidebar (`68 px` collapsed rail), and a
  native content canvas. The sidebar carries the five destinations
  (`Today`, `Inbox`, `Calendar`, `Pomodoro`, `Settings`), counts, live timer
  status, and sync status.
- **Today / Inbox** pages: header with title, count, search, Start focus, and
  New Task; inline quick add; hairline task list with 3 px selection pill,
  rounded-square checkbox, metadata, and hover play action; in-window detail.
- **Calendar** page: native `MonthCalendar` with bolded task dates, selected-day
  header and task list, and date-aware quick add.
- **Pomodoro** page: the horizontal timer card (status dot + eyebrow + active
  task + progress left; 38 pt tabular clock center; Start/Pause and break
  selector right), focus summary, and up-next tasks from Today then Inbox.
- **Settings** page: embedded sync and startup settings, no modal dialog.
- Persistent **system tray icon** with a context menu: Show FocusCore,
  Pause / Resume, Quick add, Settings, Quit.
- Tray/Windows notifications for break/session moments.
- Global hotkey **Ctrl+Shift+Space** to summon the window and focus quick-add;
  `Ctrl+1…4` switch destinations, `Ctrl+B` toggles the sidebar.
- Per-user **Start menu shortcut** and optional **start with Windows**.

**macOS**

- **Main desktop window** (`1180×760` default, `900×600` minimum) with Dock
  icon, hidden/transparent titlebar with native traffic lights, collapsible
  Zen-inspired left sidebar (`Today`, `Inbox`, `Calendar`, `Pomodoro`,
  `Settings`, plus a low-emphasis `Completed` row, search, and live timer/sync
  status), rounded inset content canvas, `CalendarView` month grid + per-day
  task list, and a trailing task detail inspector (or sheet when narrow).
- **Menu bar extra** showing a live `MM:SS` countdown and truncated active task.
  Clicking opens a compact **360 pt wide core popover** with the running timer
  card, the active task plus up to 3 open Today tasks (falling back to Inbox
  when Today is empty), one-line Today quick-add, an "Open FocusCore" action,
  and Quit.
- Closing the main window hides it without quitting so the menu bar extra and
  timer keep running.
- Global hotkey **Ctrl+Shift+Space** opens a compact quick-add popover near the
  menu bar without forcing open the full window.
- Native **UserNotifications** for timer and break moments.
- Fullscreen celebration overlay that can join all spaces and appear above
  full-screen apps.
- Optional **LaunchAgent** autostart.

---

## 6. Core user flows

### Flow A — Capture and start

1. Open the app (or press `Ctrl+Shift+Space`).
2. Type into the inline quick-add; tap the repeat chip if the task repeats.
3. Press Enter.
4. Tap the play action on the new row (or the selected row).
5. See the **5-second Get ready ring** count down.
6. Work begins; the ring becomes a live timer and the OS shows a live
   notification / menu-bar label.

### Flow B — Complete a Pomodoro with a break

1. Timer reaches zero.
2. **Break time** celebration appears with a quote and `Start break`.
3. Break countdown runs; status becomes **BREAK** and the dot breathes.
4. Break ends; **Break complete** celebration appears.
5. App returns to **READY** and the task remains selected.

### Flow C — Complete a repeating task

1. Check a task with a repeat rule.
2. The task stays open with its next scheduled date.
3. A short toast confirms **“Advanced to Tomorrow”**.
4. The row remains in `Today` if the next date qualifies; otherwise its next
   scheduled date appears on `Calendar`.

### Flow D — Move between devices

1. Configure the same sync server/token on two devices.
2. Start a session on the laptop.
3. Open the phone; the same task and phase appear with time already elapsed.
4. Pause on the phone; the laptop reflects the pause.
5. Finish the break; both return to idle.

### Flow E — Recover from a stale or broken state

1. If sync fails, show a clear, non-blocking error chip.
2. Keep local data usable.
3. Never show a fake “Synced” state.
4. If a legacy local database is missing newer columns, upgrade it silently and
   continue — do not block task creation.

---

## 7. Screen inventory

### Android (phone, portrait-first)

| Screen | Purpose | Key elements |
|---|---|---|
| **Shell / navigation** | Primary navigation | Permanent left sidebar at `>= 840 dp`; phone bottom navigation (`Tasks`, `Calendar`, `Pomodoro`, `Settings`) plus a left drawer for Today/Inbox/Completed, search, and sync/timer status |
| **Today** | Today’s plan | Top app bar (menu/title/subtitle/compact timer/search); inline quick-add for today; open/overdue counts; `Show completed` filter; grouped rounded task cards with checkbox, metadata, play/overflow actions; FAB composer; contextual empty state pointing to Inbox |
| **Inbox** | Unscheduled capture | Inline quick-add with null date; open/completed filter; grouped task cards; FAB composer; contextual empty state pointing to Today |
| **Calendar** | Month planning | Month header (`prev / Today / next`), 7-column grid with dimmed adjacent days, today/selection states, blue task dots, selected-day task group including completed, date-aware quick add, FAB composer |
| **Pomodoro** | Deep work | Pomo/Stopwatch tabs; full-screen circular ring and large monospaced clock; task selector row; Start/Pause/Resume/Stop; task picker bottom sheet; Today summary; Focus Statistics entry |
| **Task composer sheet** | Capture | Auto-focused title (“What would you like to do?”), description, date chip (Today/Inbox/selected date), repeat chip, Save |
| **Date / Repeat sheets** | Reschedule | Month calendar with Today / No date / Clear; repeat options restricted to None/Daily/Weekly/Monthly/Every Weekday |
| **Task detail** | Edit one task | Close/complete; schedule and repeat pills; title/notes; Pomodoro chips; subtasks; Save/Complete |
| **Focus Statistics** | Review focus | Today’s Pomo, Today’s Focus, Total Pomo, Total Focus Duration; Day/Week/Month ring and task ranking; recent focus records |
| **Settings** | Local + sync config | Grouped cards: Cross-device sync + QR scanner; notifications/default break; About/version; status/help text |
| **Get-ready overlay** | Pre-work countdown | Dimmed background, centered card, `GET READY`, 5→1 radial ring and numeral, “Start working in a moment.”, Esc to cancel |
| **Celebration dialog** | Break/session moment | Dimmed background, elevated card, colored title, subtitle, quote, primary action |
| **Home widget** | Glanceable today | “Today”, open count, active timer line, up to 5 task rows with play buttons |
| **Quick Settings tile** | One-tap focus | Tile label “FocusCore”, start/pause state |
| **Foreground notification** | Live session | Task title, countdown, `Focusing / Paused / Get ready`, Pause/Stop/Done |

### macOS (main window + compact menu bar)

| Surface | Purpose | Key elements |
|---|---|---|
| **Main window** | Primary workspace | `1180×760` default (`900×600` min); hidden/transparent titlebar with native traffic lights; warm paper / near-black backdrop framing an inset 14 pt rounded content canvas |
| **Left sidebar** | Navigation & live status | `244 pt` expanded / `68 pt` collapsed icon rail; FocusMark + wordmark, search field, five primary destinations (`Today`, `Inbox`, `Calendar`, `Pomodoro`, `Settings`) with counts/timer indicator, low-emphasis `Completed` secondary row, bottom live timer + sync status |
| **Task list & inspector** | Daily execution & editing | Header with view title, open/unscheduled/completed count, `New Task`, compact timer chip; date-aware inline quick-add (`Today` or `Inbox`); hairline task rows; `340 pt` trailing detail inspector (sheet when `< 720 pt`) |
| **Calendar view** | Month planning & day view | Month header (prev / Today / next), 7-column month grid (`Calendar.current`, `firstWeekday`) with dimmed adjacent days, today badge, selected highlight, task-count dots/badges, date-targeted quick add (`"Add a task for Mon, Dec 8…"`), and selected-day tasks (including checked-off completed tasks) |
| **Pomodoro view** | Deep-work timer | Large focus card with active task, session mode/length, break selector (`Off / 5m / 10m`), Start/Pause/Resume/Stop, today's focused total, and up-next tasks from Today first, then Inbox |
| **Settings view** | Local + sync config | Launch at login toggle, server URL, access token, Save, Sync Now, Disconnect, honest status |
| **Menu bar label** | Always-visible status | `MM:SS` + truncated task title; idle state compact |
| **Menu bar core popover** | Glanceable control | Compact `360 pt` popover: header + Open FocusCore, timer card, active task + up to 3 Today tasks (falling back to Inbox when Today is empty), one-line Today quick-add, Open FocusCore button, sync status, Quit |
| **Quick-add popover** | Global capture (`⌃⇧␣`) | Compact floating popover near menu bar with one-line input, repeat chip, and Enter to add |
| **Celebration overlay** | Break/session moment | Fullscreen dimmed scrim with a centered 400 pt card: title, subtitle, quote, Got it; joins all spaces |
| **Notification** | Background alert | Native title/body with quote |

### Windows (single window + tray)

| Surface | Purpose | Key elements |
|---|---|---|
| **Main window** | Primary workspace | 1120×780 default (`980×680` min); native title bar; `220 px` left sidebar (`68 px` collapsed rail) + content canvas |
| **Sidebar** | Navigation & live status | FocusMark + wordmark, Personal badge, Today/Inbox counts, Calendar/Pomodoro/Settings, bottom live timer + sync status |
| **Today / Inbox** | Daily execution & capture | Header with title, count, search, Start focus, New Task; inline quick add; open/completed filter; hairline `TaskRow` list; in-window detail |
| **Calendar** | Month planning | Native `MonthCalendar` with bolded task dates, selected-day header/count, date-aware quick add, selected-day task list |
| **Pomodoro** | Deep work | Horizontal timer card + focus summary + up-next tasks; reuses the single timer control set |
| **Settings** | Optional sync | Embedded `SettingsPanel`: server URL, Bearer token, Save, Sync now, Disconnect, launch at login |
| **Tray menu** | Background control | Show FocusCore, Pause/Resume, Quick add, Settings, Quit |
| **Tray notification** | Break/session alert | Title + rotating quote |
| **Celebration overlay** | Break/session moment | Fullscreen dimmed scrim with a centered 560×320 card, large title, subtitle, quote, Got it |

---

## 8. Required states and edge cases

Design these explicitly; they are part of the product, not afterthoughts.

- **Empty `Today` / `Inbox` / `Calendar`:** Clear context-aware empty states
  (`Today` points to `Inbox` when unscheduled tasks exist; `Inbox` points to
  `Today`; `Calendar` invites adding a task on the selected day).
- **No active task:** timer is `READY` with a 25:00 default and a clear way to
  pick a task.
- **Get ready:** ring sweeps 5 → 1 around a large numeral; `Esc` cancels back to
  `READY` without starting work.
- **Running:** breathing dot, `FOCUSING`, clock counting down, progress filling.
- **Paused mid-session:** clock freezes, status turns amber, Resume is primary.
- **Break:** sage accent, “Take a break”, break options still visible but the
  session is not a work session.
- **Break paused:** amber accent, `BREAK PAUSED`, Resume returns to break.
- **Breaks disabled:** no break phase; session ends with a session-complete
  celebration.
- **Repeating task completed:** stays open with the next date; show the
  `Advanced to Tomorrow` toast; never mark it done forever.
- **Selected vs hovered row:** selection uses a persistent tint or 3 px pill;
  play actions reveal on hover/focus only on desktop.
- **Sync off:** neutral “Local only” chip; no red alarm.
- **Sync error:** amber/red chip with a short, actionable message; data remains
  usable.
- **Offline:** everything works; sync catches up later.
- **Long task title:** single-line truncation in rows and menu bar.
- **Delete:** always confirm; name the task in the dialog.
- **Process death / app restart:** timer state is reconstructed from timestamps.
- **Reduced motion / screen reader:** breathing dot and ring become static;
  meaning must survive without animation; provide labels for icon-only controls.
- **High contrast:** hairlines strengthen; status colors keep text labels.

---

## 9. Visual direction

### 9.1 Mood

Quiet instrument, not a productivity dashboard. Inherit the host OS's native
materials and semantic surfaces — translucent sidebar and popover materials on
macOS, `SystemColors` light/dark/high-contrast surfaces on Windows, and
Material 3 dynamic color on Android — with Stone & Slate as the calm fallback.
Pair generous breathing room and tabular numerals for time with one restrained
primary accent and clear status accents. The celebration is the one moment
allowed to be loud — a single elevated card with a human quote.

Avoid: neon gradients, heavy glassmorphism, dense charts, mascots, streaks,
confetti storms, stock photography, and saturated “AI purple.”

### 9.2 Color tokens

**Base surfaces and text** inherit from the platform:

- **macOS:** The main window uses warm paper (`#F6F5F2`) in light mode and
  near-black (`#0C0D10`) in dark mode behind a translucent `.ultraThinMaterial`
  sidebar and an inset rounded content canvas; menu-bar and quick-add popover
  backgrounds stay uncolored so system material shows through; cards use
  `.thinMaterial` (or `.controlBackgroundColor` under Increase Contrast) and
  `.regularMaterial` for the centered celebration card over a dimmed fullscreen
  scrim; text, lines, and primary accent map to `.labelColor`,
  `.secondaryLabelColor`, `.separatorColor`, `.tertiaryLabelColor`, and
  `.controlAccentColor`.
- **Windows (WinForms):** Window, card, input, text, and line tokens map to
  `SystemColors` (`Control`, `Window`, `ControlLight`, `WindowText`,
  `GrayText`, `ControlDark`, `ControlDarkDark`, `Highlight`/`HotTrack` in High
  Contrast), backed by `Application.SetColorMode(SystemColorMode.System)` on
  .NET 11 (plus `AppsUseLightTheme` registry detection and DWM dark title bar
  for Windows 10 / live switches), keeping the restrained slate primary in
  standard themes.
- **Android:** Material 3 dynamic color (`dynamicLightColorScheme` /
  `dynamicDarkColorScheme` on Android 12+) supplies `background`,
  `surfaceContainer*`, `onSurface*`, `outline*`, and `primary*` roles.

The **Stone & Slate** tokens below serve as the **fallback palette** (Android
7–11 and static reference kits) and define the **status accent tokens** shared
across platforms:

**Light — Warm Stone & Slate (fallback & status accents)**

| Token | Value | Use |
|---|---|---|
| `bg` | `#F6F5F2` | App / window / popover background |
| `surface` | `#FFFFFF` | Cards, rows, dialogs |
| `surfaceSubtle` | `#ECEAE4` | Chips, segmented track, inputs |
| `text` | `#1C1D20` | Primary text and clock |
| `textMuted` | `#6B6D76` | Secondary metadata, placeholders |
| `primary` | `#4A5D80` | Accent, active states, primary buttons |
| `primaryContainer` | `#E3E7F0` | Active chips, selected containers |
| `onPrimary` | `#FFFFFF` | Text/icons on primary fill |
| `onPrimaryContainer` | `#222E44` | Text on primary container |
| `outline` | `#E2E0DA` | 1 px card and row hairlines |
| `outlineStrong` | `#A5A39C` | Unchecked checkbox borders |
| `breakAccent` | `#3D7A68` | Break phase, break celebration |
| `breakSoft` | `#E3EFEA` | Break tint |
| `pauseAccent` | `#B07D2B` | Paused, get-ready, session complete |
| `pauseSoft` | `#F4ECDD` | Pause tint |
| `successAccent` | `#3B7A57` | Synced, break complete |
| `successSoft` | `#E3EFE7` | Success tint |
| `errorAccent` | `#B54A44` | Sync error, destructive confirm |
| `errorSoft` | `#F5E4E3` | Error tint |

**Dark — Crisp Obsidian (fallback & status accents)**

| Token | Value | Use |
|---|---|---|
| `bg` | `#0C0D10` | App / window / popover background |
| `surface` | `#15171C` | Elevated cards, task container, dialogs |
| `surfaceSubtle` | `#1F222A` | Tonal chips, segmented track, inputs |
| `text` | `#F4F5F7` | Primary text and clock |
| `textMuted` | `#989DA8` | Secondary metadata, placeholders |
| `primary` | `#8B9FD9` | Calm periwinkle-slate accent |
| `primaryContainer` | `rgba(139, 159, 217, 0.16)` | Active chips, selected containers |
| `onPrimary` | `#0C0F17` | Text/icons on primary fill |
| `onPrimaryContainer` | `#DCE4FA` | Text on primary container |
| `outline` | `rgba(255, 255, 255, 0.085)` | 1 px card and row hairlines |
| `outlineStrong` | `rgba(255, 255, 255, 0.24)` | Unchecked checkbox borders |
| `breakAccent` | `#5BB59C` | Break phase, break celebration |
| `breakSoft` | `rgba(91, 181, 156, 0.14)` | Break tint |
| `pauseAccent` | `#E0A952` | Paused, get-ready, session complete |
| `pauseSoft` | `rgba(224, 169, 82, 0.14)` | Pause tint |
| `successAccent` | `#5CB88A` | Synced, break complete |
| `successSoft` | `rgba(92, 184, 138, 0.14)` | Success tint |
| `errorAccent` | `#E07878` | Sync error, destructive confirm |
| `errorSoft` | `rgba(224, 120, 120, 0.14)` | Error tint |

**Icon.** Calm slate rounded-square tile with an off-white three-quarter focus
ring and a centered dot. Use `#4A5D80` in light mode and `#8B9FD9` in dark mode;
the ring is warm paper `#F6F5F2` in both. Retire the old saturated indigo
gradient in the v2 pass; the ring-and-dot motif stays.

### 9.3 Typography

- **UI sans:** the platform's native sans — Segoe UI Variable on Windows, SF Pro
  on Apple, Roboto on Android.
- **Clock numerals:** tabular monospaced — `FontFamily.Monospace` on
  Android, `.monospaced` on macOS, `Cascadia Mono` / `Consolas` on Windows.
- **Scale:**
  - Clock: **34–40 sp/pt**, bold, tight tracking (`−0.02em`), leading none.
  - Screen title: **19–20 sp/pt**, semibold.
  - Task row title: **13.5–14 sp/pt**, medium, single-line truncation.
  - Metadata / sub-labels: **11–12 sp/pt**, regular.
  - Status eyebrow: **10–11 sp/pt**, semibold, uppercase, `+0.06em` tracking.
- Keep the clock visually dominant; everything else is supporting.

### 9.4 Layout and vertical rhythm

Within a task or calendar surface, keep the same vertical order:

1. **Surface header** — destination title, count/subtitle, search, timer chip,
   and primary action.
2. **Contextual summary/focus** — the Pomodoro card on its destination, or the
   Today/Inbox/Calendar day summary.
3. **Inline quick-add** — one field, repeat cycling chip, Enter to submit.
4. **Contextual filter** — open/completed or selected-day context; no universal
   `Today | All` control.
5. **Hairline task list** — checkbox, title, compact metadata (overdue, repeat,
   subtask progress), and play action.
6. **Honest footer/status** — local-only or sync state in the sidebar; Quit on
   desktop.

Widths and padding:

- Android: phone single-column, 16 dp outer padding, 16 dp card padding; wide
  windows use the permanent `232 dp` sidebar plus a rounded content canvas.
- **macOS:** `1180×760` default main window (`244 pt` / `68 pt` collapsible sidebar, `10 pt` inset content canvas, `340 pt` trailing inspector) + `360 pt` compact menu-bar popover (`12–14 pt` outer margin, `10–12 pt` card padding).
- Windows: `1120×780` default window (`220 px` / `68 px` sidebar, `980×680` minimum), 16 px outer padding, 16 px card padding.

### 9.5 Spacing, shape, elevation

- Base spacing unit: **4 dp/pt**; common steps 4, 8, 12, 16, 20, 24, 32.
- Corner radii by platform:
  - Android: 16 dp cards, 8 dp chips/buttons, 4 dp checkboxes, 16 dp segmented,
    24–28 dp overlays.
  - macOS: 14 pt inset content canvas, 10 pt cards, 6 pt buttons/fields, 4 pt segmented, 3 pt checkboxes,
    16 pt celebration card.
  - Windows: 8 px cards, 4 px buttons/fields, 6 px segmented, 3 px checkboxes,
    12 px celebration card.
- Cards are flat: 1 px hairline borders, tinted fills, minimal shadow. The
  celebration is the only strongly elevated surface.
- Hairlines use `outline`; interactive borders use `outlineStrong` only for
  unchecked checkboxes and focus rings.

### 9.6 Motion and micro-interactions

- **Breathing status dot:** 2.6 s opacity pulse `0.95 → 0.40` during `FOCUSING`
  and `BREAK`; static under reduced motion.
- **Get-ready ring:** radial sweep from 5 → 1 with a tabular numeral in the
  center; one update per second, no bounce.
- **Checkmark:** SVG stroke draw over 200 ms; repeat tasks do not check out,
  they advance.
- **Calm enter:** 180 ms fade + 4 pt rise for overlays and toast; no spring.
- **Progress:** smooth, linear, continuous.
- **Progressive disclosure:** desktop row play buttons fade in over 140 ms on
  hover/focus/selection; always visible on touch.
- **Keyboard:** `Space` pause/resume, `Esc` dismiss celebration or cancel
  get-ready, `Enter` submit quick-add, `Ctrl/⌃+Shift+Space` summon the app.
- Respect `prefers-reduced-motion`; never rely on animation to convey state.

---

## 10. Voice and copy

**Tone:** direct, dry, warm, slightly funny. Short sentences. No corporate
cheerleading, no “crush your goals,” no exclamation-mark spam.

**Real UI copy to match**

- Tagline: “One thing at a time.”
- Ready: “READY” · “No active task”
- Get ready: “GET READY” · “Start working in a moment.”
- Focusing: “FOCUSING” · active task title
- Break: “BREAK” · “Take a break”
- Paused: “PAUSED” · “BREAK PAUSED”
- Break picker: “Off” · “5m” · “10m” (compact); “No breaks” · “5 minutes” ·
  “10 minutes” (full)
- Repeat: “Once” · “Daily” · “Weekdays” · “Weekly” · “Monthly”
- Repeat completion toast: “Advanced to Tomorrow”
- Celebration buttons: “Start break” · “Got it”
- Celebration subcopy: “5-minute break begins now.” · “Ready when you are.” ·
  “25m logged · {task}”
- Settings: “Cross-device sync” · “Local-first. Sync is optional and powers
  cross-device breaks.”
- Footer: “Stored locally on this phone.” · “Stored locally on this Mac.” ·
  “Synced” · “Sync error”
- Empty list: “Nothing scheduled” · “Type above to add a task.”
- Quick add placeholder: “What do you want to focus on?”
- Task detail primary action: “Start 25m focus”

**Quote style examples**

> “Go outside. The sun is not going to touch your grass for you.”

> “Stand up. Your chair has seen enough of you today.”

> “Touch grass. It is low-tech, offline, and surprisingly effective.”

> “Drink water. You are not a cactus, despite the evidence.”

> “Session complete. Progress is rarely loud. That was progress.”

Keep new quotes in this register: one or two sentences, concrete, kind, lightly
absurd. Never preachy or medical.

---

## 11. Accessibility

- Minimum touch target 44×44 pt/dp; Android Material defaults are fine.
- Contrast: body text ≥ 4.5:1, large text ≥ 3:1, in both themes.
- Do not encode state by color alone — pair sage/amber/slate with text labels and
  icons. The breathing dot is never the only running indicator.
- The get-ready ring always carries a readable numeral and “GET READY” label.
- All icon-only buttons need content descriptions / accessible names.
- Support dynamic type / font scaling without clipping the clock or primary action.
- Celebration must be dismissible by keyboard (Escape) and screen reader.
- Timer announcements should be polite, not every second.
- Respect reduce-motion and high-contrast settings; disable the breathing pulse
  and ring sweep but keep the numerals updating.
- Focus order follows the vertical rhythm: timer controls → quick-add → filter →
  task list → footer.

---

## 12. Non-goals for this design pass

Do not design these; they are out of scope for 0.3.x:

- Projects, tags, boards, kanban, or nested folder hierarchies.
- Team collaboration, shared workspaces, comments, or assignments.
- Hourly/minute daily timebox schedules or multi-calendar external account sync (CalDAV/Google Calendar).
- Habit streaks, points, leaderboards, or gamified rewards.
- AI planning, chat assistants, or automatic task generation.
- Web or browser clients.
- Multi-level subtasks deeper than one level.
- Rendered markdown preview or rich-text editing.
- Accounts, passwords, OAuth, or cloud sign-in. Sync is a server URL + token.
- Long-break cycles beyond Off / 5 / 10 minutes.
- A WinUI 3 / Windows App SDK rewrite, real Mica/Acrylic dependency, or any
  change that pushes the Windows download toward 90 MB.
- A primary "All Tasks" sidebar destination; `Today`, `Inbox`, and `Calendar` partition open work clearly.
- Bottom navigation on Android in the v2 layout; the top app bar owns utility
  navigation.

---

## 13. Deliverables to produce

For each platform, produce:

1. **High-fidelity screens** for every surface in section 7.
2. **Light and dark** variants using native system surfaces/materials and the
   Stone & Slate fallback/status tokens.
3. **State sheet** covering: ready, get-ready, running, paused, break, break
   paused, breaks-off, empty `Today`, empty `Inbox`, empty `Calendar` day, sync
   off, sync error, long title, selected/hovered row, repeating-task toast.
4. **Celebration** in all three moments (break start, break end, session end).
5. **Component library:** focus card, break chips, repeat chip, sidebar/drawer
   navigation, calendar month grid, task row, checkbox, progress bar, status
   eyebrow/breathing dot, quick-add field, celebration card, settings field,
   sync chip, empty state, toast.
6. **Platform adaptations:**
   - Android: responsive sidebar/drawer shell, safe areas, top app bar, status/navigation bars, get-ready overlay, celebration dialog, notification and widget previews.
   - macOS: 1180×760 main window (collapsible sidebar with Today/Inbox/Calendar/Pomodoro/Settings + secondary Completed, task list + inspector, Calendar month/day view, Pomodoro, Settings), 360 pt core menu-bar popover, compact quick-add popover, menu bar label at 1x/2x, fullscreen
     celebration overlay with a 400 pt card.
   - Windows: 1120×780 Fluent 2-inspired WinForms window with a 220 px sidebar, resizable behavior, title bar, native month calendar, embedded settings, tray menu, notification, 560×320 celebration.
7. **Redlines / tokens** for color, type, spacing, radii, hairline rules, motion,
   and states.
8. **Prototype** of Flow A (capture → get ready → focus), Flow B (session →
   break → idle), and Flow C (repeat → advance toast).
9. **A static reference kit** in the same format as `design/ui-kit/`: one
   `DESIGN.md` plus one self-contained HTML spec per platform, with light/dark
   toggles and state controls.

---

## 14. Ready-to-paste prompt for a design tool

> Design a native, local-first productivity app called **FocusCore** with the
> tagline “One thing at a time.” It combines a task list and a task-linked
> Pomodoro timer. The mood is a quiet instrument:
> inherit native OS materials and semantic system colors as the base (with warm
> alabaster `#F6F5F2` light / crisp obsidian `#0C0D10` dark and slate-blue
> `#4A5D80` / `#8B9FD9` as the calm fallback), 1 px hairlines, flat cards,
> generous spacing, and large tabular monospaced time numerals. No neon, no
> gradients, no heavy glassmorphism, no mascots, no confetti.
>
> Use **one vertical rhythm on every platform**: unified destinations (`Today`,
> `Inbox`, `Calendar`, `Pomodoro`, `Settings`), inline quick-add, hairline task
> list, and honest footer. The focus card carries a breathing status dot,
> uppercase eyebrow, break chips (`Off / 5m / 10m`), active task, 34–40 pt clock,
> Start/Pause/Stop, and a 1 px progress bar.
>
> Create high-fidelity light and dark screens for **Android** (responsive
> left sidebar at tablet widths / navigation drawer on phones with Today, Inbox,
> Calendar, Pomodoro, Settings; task detail; settings; month calendar; 5-second
> GET READY overlay with a 5→1 radial ring; break/session celebration; home
> widget; Quick Settings tile; foreground notification), **macOS** (1180×760 main window with collapsible Zen-inspired
> sidebar for Today, Inbox, Calendar, Pomodoro, Settings, plus low-emphasis
> Completed, rounded content canvas, task list + trailing inspector, Calendar
> month grid + selected day tasks, Pomodoro view, and Settings, plus a 360 pt
> core menu-bar popover with timer card, active/Today tasks with Inbox fallback,
> quick-add, and Open FocusCore, a compact quick-add hotkey popover, and
> a fullscreen celebration overlay with a 400 pt card), and **Windows** (1120×780 Fluent 2-inspired window
> — visual target only, implemented in WinForms; 220 px left sidebar, horizontal
> timer card, Today/Inbox/Calendar/Pomodoro/Settings pages, native month
> calendar, embedded settings, tray menu and notification; fullscreen
> celebration overlay with a centered 560×320 card).
>
> Core states: READY, GET READY (5→1 ring), FOCUSING, PAUSED, BREAK, BREAK
> PAUSED. Break options are Off / 5m / 10m. Every fresh timer starts with a
> 5-second get-ready countdown. Work rolls automatically into a break, then back
> to idle. Break start, break end, and session end show a fullscreen dimmed
> celebration overlay with a centered card, a rotating dry human quote, and a
> native notification. Tasks
> support one level of subtasks, markdown notes, and repeat rules: Once, Daily,
> Weekdays, Weekly, Monthly. Checking a repeating task keeps it open and shows
> “Advanced to Tomorrow.” Sync is optional (server URL + Bearer token) and
> shows Local only / Synced / Syncing / Sync error honestly in the footer.
>
> Keep controls native and uncluttered. The primary question on every screen is
> “what am I working on, and how long is left?” Use the exact copy and color
> tokens in this brief. Deliver components, states, redlines, and a static HTML
> reference kit for all three platforms.

---

## 15. Reference kit

The supplied v2 UI kit is checked into the repo at:

- `design/ui-kit/DESIGN.md` — palette, type, micro-interactions, platform notes.
- `design/ui-kit/focuscore_android_ui.html` — Material 3 screens and states.
- `design/ui-kit/focuscore_macos_ui.html` — v2 SwiftUI popover, inline settings, and celebration reference.
- `design/ui-kit/focuscore_windows_ui.html` — Fluent 2-inspired window and tray.

Treat the HTML as the visual reference, not as production code. It loads
Tailwind and Lucide from CDNs and is intended for review only. Where the kit
says WinUI 3, substitute the WinForms constraints in section 4.
