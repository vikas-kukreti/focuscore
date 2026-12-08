# FocusCore — Design Brief

**Revision:** 2 · **Version:** 0.3.9 · **Design direction:** Native OS surfaces & materials (Stone & Slate fallback) · **Updated:** 2026-12-08

This document is the source of truth for product context, feature scope, platform
differences, and visual direction. Share it with a design tool or designer as-is.
A ready-to-paste prompt is at the end.

The v2 direction incorporates the supplied UI kit in `design/ui-kit/`
(`DESIGN.md` plus Android, macOS, and Windows HTML specs). Where the kit and the
shipped 0.3.5 app differ, this brief states the target direction explicitly.

> **Direction in one line.** One calm vertical rhythm on every platform:
> header → hero focus card → inline quick-add → `Today | All` → hairline task
> list → honest footer. Each client inherits its host platform's native
> background, material, and control styling (with Stone & Slate as the calm
> fallback), paired with one restrained accent and status tokens, no neon.

---

## 1. What FocusCore is

FocusCore is a **local-first personal productivity suite** for people who want to
decide what to do, block time for it, and actually start. It combines:

- A clean task list with one level of subtasks and markdown notes.
- A daily timebox calendar.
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
   (Windows exe ≈ 5.3 MiB, Android APK ≈ 2.2 MiB, macOS DMG ≈ 7.4 MiB).
7. **Honest state.** If sync is off or stale, say so plainly. Never fake a
   connected state.

### What v2 changes from the 0.3.5 layout

- **Native surfaces first, Stone & Slate as fallback.** Each client inherits
  the host OS's own background, material, and semantic control colors — macOS
  popover/sheet material and AppKit semantic colors (`.controlAccentColor`),
  Windows `SystemColors` and .NET 11 `SystemColorMode.System` dark mode, and
  Android 12+ Material 3 dynamic color — falling back to Stone & Slate where
  dynamic/system dark themes are unavailable.
- **Unified layout.** All three platforms use the same vertical stack; the
  quick-add moves above the task list and the sync state moves into a quiet
  footer.
- **Android retires the bottom bar.** Timebox and Settings become top app bar
  icon buttons. `Today | All` becomes an in-screen segmented filter, and the
  separate Inbox tab is folded into `All`.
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
- "Let me reserve a realistic block for this task."
- "Start a focus session without configuring a project system."
- "Tell me when to stop and take a break."
- "Keep the same timer running when I move from my laptop to my phone."

---

## 4. Platforms and constraints

| Platform | Technology | Minimum OS | Distribution | Current size |
|---|---|---|---|---|
| Android | Kotlin + Jetpack Compose (Material 3) | Android 7.0 (API 24), targets API 37 | APK | ≈ 2.2 MB |
| Windows | C# + WinForms (.NET 11), styled to Fluent 2 proportions | Windows 10/11 x64 | Single framework-dependent `.exe`; needs .NET 11 Desktop Runtime | ≈ 5.3 MiB |
| macOS | Swift 6 + SwiftUI | macOS 13+ (universal: Apple Silicon + Intel) | DMG | ≈ 7.4 MB |

**Shared core:** Rust + SQLite (WAL), exposed to each client. The same data model,
repeat logic, and timer engine run everywhere.

**Design implications**

- Layouts must be achievable with native controls; avoid custom rendering that
  would force a heavier runtime.
- **Windows is WinForms, not WinUI 3.** Use Fluent 2 proportions, spacing, and
  control shapes, but approximate Mica with tonal surfaces. No Windows App SDK
  dependency, no Acrylic/Mica requirement, no 90 MB runtime payload.
- **macOS lives in the menu bar.** A 360 pt popover is the primary surface; it is
  not a full-window app.
- **Android is one main screen in v2.** Timebox and Settings are pushed from the
  top app bar; `Today | All` filters the same list. No bottom navigation.
- Android must survive process death and show a persistent foreground-service
  notification while a timer is active.
- Dark mode is a first-class theme on all three.

---

## 5. Feature inventory

### 5.1 Tasks and list

- **Inline quick-add** at the top of the main screen: one field, plus a compact
  repeat chip and submit on Enter.
- **`Today | All` segmented filter** on the main screen, with an open-task count
  on the right. `All` replaces the separate Inbox tab and includes unscheduled
  tasks.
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

### 5.3 Daily timeboxing

- Reached from the **clock icon** in the Android top app bar, or the **Timebox**
  link in the footer elsewhere.
- A vertical day timeline from **06:00 to 23:00** in **30-minute slots**.
- Each slot can be free or assigned a task name.
- Assigned slots show the task title and “30 min”.
- The current slot is highlighted with an accent dot, border, tinted background,
  and **“Now · 30m”**.
- Tap a slot to assign the active task or clear it.
- Timebox metadata can also appear on a task row (start time, duration).
- Android can fire an **exact alarm** when a scheduled block begins.

### 5.4 Focus timer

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

### 5.5 Breaks and celebrations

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
- Celebrations appear as a **large floating card above other windows**, with a
  native notification as backup.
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
- The macOS celebration panel is ≈ 400 pt wide; the Windows celebration window
  stays 560×320 and topmost; Android uses a large elevated dialog.

### 5.6 Time tracking

- Completed or stopped intervals are logged automatically.
- Each entry records task, mode (`pomodoro` / `stopwatch`), start, end, duration.
- Aggregate daily and per-task totals.
- Time is local and syncs like any other data.

### 5.7 Optional cross-device sync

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

### 5.8 OS integrations

**Android**

- **Main screen top app bar:** brand + date on the left; **Timebox** (clock) and
  **Settings** (gear) icon buttons on the right. No bottom navigation in v2.
- Sticky foreground-service notification with a live countdown, task title, and
  inline **Pause / Stop / Done** actions.
- Notification states: `Focusing · N min left`, `Paused · N min left`,
  `Get ready · starting in N`.
- Exact-time timebox reminders: “Timebox starting — Your timebox for ‘…’ begins now.”
- **Quick Settings tile** to start/pause focus from the shade.
- **Home screen widget** (Glance): “Today”, open count, active timer line, up to
  5 task rows with play buttons.
- Full-screen celebration notification for break/session moments.

**Windows**

- Single **760×820** main window, Fluent 2-inspired but WinForms-achievable:
  title bar with app mark, sync chip, and standard window controls; stacked
  timer card, quick-add, `Today | All` list, and sync drawer.
- **Timer card** is horizontal: status dot + eyebrow + active task + 3 px
  progress on the left; 38 pt tabular clock in the middle; Start/Pause and break
  selector on the right.
- **Task list** is a `ListView`-style table: 3 px vertical selection pill,
  rounded-square checkbox, task title, compact timebox/repeat metadata, and a
  hover-revealed play action.
- Persistent **system tray icon** with a context menu: Show FocusCore,
  Pause / Resume, Quick add, Quit.
- Tray/Windows notifications for break/session moments.
- Global hotkey **Ctrl+Shift+Space** to summon the window and focus quick-add.
- Per-user **Start menu shortcut** and optional **start with Windows**.

**macOS**

- **Menu bar extra** showing a live `MM:SS` countdown and truncated active task.
- Clicking opens a **360 pt wide popover** with the same vertical rhythm:
  timer card, inline quick-add, `Today | All` segmented control, hairline task
  list, and honest footer.
- Global hotkey **Ctrl+Shift+Space**.
- Native **UserNotifications** for timer and timebox moments.
- Floating celebration panel that can join all spaces and appear above
  full-screen apps.
- Optional **LaunchAgent** autostart. No main window or Dock-centric workflow.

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
4. The row remains in `Today` if the next date qualifies; otherwise it moves to
   `All`.

### Flow D — Plan the day

1. Open **Timebox** from the top bar (Android) or footer link.
2. Scan 06:00–23:00 in 30-minute rows.
3. Tap a slot to assign the active task; the current slot is highlighted.
4. Return to the main screen to see the scheduled list.
5. At the slot start, receive a timebox reminder (Android exact alarm; native
   notification elsewhere).

### Flow E — Move between devices

1. Configure the same sync server/token on two devices.
2. Start a session on the laptop.
3. Open the phone; the same task and phase appear with time already elapsed.
4. Pause on the phone; the laptop reflects the pause.
5. Finish the break; both return to idle.

### Flow F — Recover from a stale or broken state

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
| **Main (`Today` / `All`)** | Today’s plan, backlog, and the active timer | Top app bar (brand, date, Timebox and Settings icons); hero focus card (breathing status dot, eyebrow, `Off / 5m / 10m` chips, active task, 34 sp tabular clock, Start/Pause/Stop, 1 px progress); inline quick-add with repeat chip; `Today \| All` segmented control + open count; hairline task list with 4 dp rounded-square checkbox, title, compact metadata (timebox, repeat, subtask count), play action; honest footer |
| **Timebox** | Day planning | Back; “06:00–23:00”; “30-minute blocks · Tap to assign”; 30-minute rows with current-slot tint, dot, border, “Now · 30m”; assign/clear dialog |
| **Task detail** | Edit one task | Back, Delete; title; Pomodoro chips 15/25/45/60; repeat chips; notes field; primary `Start {n}m focus`; inline delete confirmation |
| **Settings** | Local + sync config | Back; “Cross-device sync” card; server URL; Bearer token; Save; Sync now; status/help text |
| **Get-ready overlay** | Pre-work countdown | Dimmed background, centered card, `GET READY`, 5→1 radial ring and numeral, “Start working in a moment.”, Esc to cancel |
| **Celebration dialog** | Break/session moment | Dimmed background, elevated card, colored title, subtitle, quote, primary action |
| **Home widget** | Glanceable today | “Today”, open count, active timer line, up to 5 task rows with play buttons |
| **Quick Settings tile** | One-tap focus | Tile label “FocusCore”, start/pause state |
| **Foreground notification** | Live session | Task title, countdown, `Focusing / Paused / Get ready`, Pause/Stop/Done |

### macOS (menu bar popover)

| Surface | Purpose | Key elements |
|---|---|---|
| **Menu bar label** | Always-visible status | `MM:SS` + truncated task title; idle state compact |
| **Popover — timer card** | Control the session | Status dot + eyebrow, active task, monospaced clock, 1 px progress, break segmented control (`Off / 5m / 10m`), Start/Resume, Pause, Stop |
| **Popover — quick add** | Capture | `NSTextField` with plus icon, repeat cycling chip, `⌃⇧␣` hint |
| **Popover — list** | Today / All | `NSSegmentedControl`, open count, hairline rows with 3 pt checkbox, title, hover play action |
| **Popover — footer** | Trust + exit | “Stored locally on this Mac.” or sync state, Quit |
| **Sync settings sheet** | Configure sync | Server URL, token, Save & Sync, status |
| **Celebration panel** | Break/session moment | 400 pt floating `NSPanel`: title, subtitle, quote, Got it; joins all spaces |
| **Notification** | Background alert | Native title/body with quote |

### Windows (single window + tray)

| Surface | Purpose | Key elements |
|---|---|---|
| **Main window** | Everything | 760×820 default; Fluent 2-inspired title bar with app mark, sync chip, window controls; stacked cards |
| **Timer card** | Control the session | Horizontal: status dot + eyebrow + task + 3 px progress left; 38 pt tabular clock center; Start/Pause + `No breaks / 5 minutes / 10 minutes` selector right |
| **Quick-add card** | Capture | Text field with plus icon, repeat cycling chip, Enter to add |
| **Task list** | Today / All | Segmented filter + open count; `ListView` rows with 3 px vertical selection pill, rounded-square checkbox, title, compact metadata (timebox, repeat, subtask count), hover play |
| **Sync drawer** | Optional sync | Server URL, Bearer token, Save, Sync now, “Start with Windows” toggle |
| **Tray menu** | Background control | Show FocusCore, Pause/Resume, Quick add, Quit |
| **Tray notification** | Break/session alert | Title + rotating quote |
| **Celebration window** | Break/session moment | Topmost 560×320 floating card, large title, subtitle, quote, Got it |

---

## 8. Required states and edge cases

Design these explicitly; they are part of the product, not afterthoughts.

- **Empty `Today` / `All`:** “Nothing scheduled” + “Type above to add a task.”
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
materials and semantic surfaces — translucent menu-bar popover material on
macOS, `SystemColors` light/dark/high-contrast surfaces on Windows, and
Material 3 dynamic color on Android — with Stone & Slate as the calm fallback.
Pair generous breathing room and tabular numerals for time with one restrained
primary accent and clear status accents. The celebration is the one moment
allowed to be loud — a single elevated card with a human quote.

Avoid: neon gradients, heavy glassmorphism, dense charts, mascots, streaks,
confetti storms, stock photography, and saturated “AI purple.”

### 9.2 Color tokens

**Base surfaces and text** inherit from the platform:

- **macOS:** Popover and sheet backgrounds are left uncolored so system
  material shows through; cards use `.thinMaterial` (or `.controlBackgroundColor`
  under Increase Contrast) and `.regularMaterial` for the floating celebration
  panel; text, lines, and primary accent map to `.labelColor`,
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
- **Clock and timebox numerals:** tabular monospaced — `FontFamily.Monospace` on
  Android, `.monospaced` on macOS, `Cascadia Mono` / `Consolas` on Windows.
- **Scale:**
  - Clock: **34–40 sp/pt**, bold, tight tracking (`−0.02em`), leading none.
  - Screen title: **19–20 sp/pt**, semibold.
  - Task row title: **13.5–14 sp/pt**, medium, single-line truncation.
  - Metadata / sub-labels: **11–12 sp/pt**, regular.
  - Status eyebrow: **10–11 sp/pt**, semibold, uppercase, `+0.06em` tracking.
- Keep the clock visually dominant; everything else is supporting.

### 9.4 Layout and vertical rhythm

Every platform follows the same order:

1. **Header** — app title/mark, date or sync chip, utility actions.
2. **Hero focus card** — status dot + eyebrow, break chips, active task,
   tabular clock, controls, hairline progress.
3. **Inline quick-add** — one field, repeat cycling chip, Enter to submit.
4. **`Today | All` segmented control** — with open count on the right.
5. **Hairline task list** — checkbox, title, compact metadata (timebox, repeat,
   subtask progress), and play action.
6. **Honest footer** — local-only or sync state; Timebox/Quit as appropriate.
   On Windows the sync state lives in the title-bar chip instead.

Widths and padding:

- Android: full-width phone layout, 16 dp outer padding, 16 dp card padding.
- macOS: 360 pt popover, 12–14 pt outer margin, 10 pt card padding.
- Windows: 760×820 default window, 16 pt outer padding, 16 pt card padding.

### 9.5 Spacing, shape, elevation

- Base spacing unit: **4 dp/pt**; common steps 4, 8, 12, 16, 20, 24, 32.
- Corner radii by platform:
  - Android: 16 dp cards, 8 dp chips/buttons, 4 dp checkboxes, 16 dp segmented,
    24–28 dp overlays.
  - macOS: 10 pt cards, 6 pt buttons/fields, 4 pt segmented, 3 pt checkboxes,
    16 pt celebration panel.
  - Windows: 8 px cards, 4 px buttons/fields, 6 px segmented, 3 px checkboxes,
    12 px celebration window.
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
- Timebox: “30-minute blocks · Tap to assign” · “Free” · “Now · 30m”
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
- Calendars beyond the daily 06:00–23:00 timebox view.
- Habit streaks, points, leaderboards, or gamified rewards.
- AI planning, chat assistants, or automatic task generation.
- Web or browser clients.
- Multi-level subtasks deeper than one level.
- Rendered markdown preview or rich-text editing.
- Accounts, passwords, OAuth, or cloud sign-in. Sync is a server URL + token.
- Long-break cycles beyond Off / 5 / 10 minutes.
- A WinUI 3 / Windows App SDK rewrite, real Mica/Acrylic dependency, or any
  change that pushes the Windows download toward 90 MB.
- A separate Inbox tab in the v2 layout; `All` covers it.
- Bottom navigation on Android in the v2 layout; the top app bar owns utility
  navigation.

---

## 13. Deliverables to produce

For each platform, produce:

1. **High-fidelity screens** for every surface in section 7.
2. **Light and dark** variants using native system surfaces/materials and the
   Stone & Slate fallback/status tokens.
3. **State sheet** covering: ready, get-ready, running, paused, break, break
   paused, breaks-off, empty `Today`, empty `All`, sync off, sync error, long
   title, selected/hovered row, repeating-task toast.
4. **Celebration** in all three moments (break start, break end, session end).
5. **Component library:** focus card, break chips, repeat chip, segmented
   `Today | All`, task row, checkbox, progress bar, status eyebrow/breathing dot,
   quick-add field, celebration card, settings field, sync chip, empty state,
   toast.
6. **Platform adaptations:**
   - Android: portrait phone, safe areas, top app bar, status/navigation bars,
     get-ready overlay, celebration dialog, notification and widget previews.
   - macOS: 360 pt popover, menu bar label at 1x/2x, sync sheet, 400 pt
     celebration panel.
   - Windows: 760×820 Fluent 2-inspired WinForms window, resizable behavior,
     title bar, selection pill, tray menu, notification, 560×320 celebration.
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
> tagline “One thing at a time.” It combines a task list, a daily timebox
> planner, and a task-linked Pomodoro timer. The mood is a quiet instrument:
> inherit native OS materials and semantic system colors as the base (with warm
> alabaster `#F6F5F2` light / crisp obsidian `#0C0D10` dark and slate-blue
> `#4A5D80` / `#8B9FD9` as the calm fallback), 1 px hairlines, flat cards,
> generous spacing, and large tabular monospaced time numerals. No neon, no
> gradients, no heavy glassmorphism, no mascots, no confetti.
>
> Use **one vertical rhythm on every platform**: header → hero focus card →
> inline quick-add → `Today | All` segmented control → hairline task list →
> honest footer. The focus card carries a breathing status dot, uppercase
> eyebrow, break chips (`Off / 5m / 10m`), active task, 34–40 pt clock,
> Start/Pause/Stop, and a 1 px progress bar.
>
> Create high-fidelity light and dark screens for **Android** (single main
> screen with top-app-bar Timebox and Settings icons, no bottom navigation;
> Timebox; Task detail; Settings; 5-second GET READY overlay with a 5→1 radial
> ring; break/session celebration; home widget; Quick Settings tile; foreground
> notification), **macOS** (360 pt menu-bar popover with timer card, quick-add,
> `NSSegmentedControl` Today/All, hairline list, sync footer; sync sheet; 400 pt
> floating celebration panel), and **Windows** (760×820 Fluent 2-inspired window
> — visual target only, implemented in WinForms; horizontal timer card, inline
> quick-add, segmented list with a 3 px selection pill, sync drawer; tray menu
> and notification; 560×320 topmost celebration).
>
> Core states: READY, GET READY (5→1 ring), FOCUSING, PAUSED, BREAK, BREAK
> PAUSED. Break options are Off / 5m / 10m. Every fresh timer starts with a
> 5-second get-ready countdown. Work rolls automatically into a break, then back
> to idle. Break start, break end, and session end show a large floating
> celebration with a rotating dry, human quote and a native notification. Tasks
> support one level of subtasks, markdown notes, and repeat rules: Once, Daily,
> Weekdays, Weekly, Monthly. Checking a repeating task keeps it open and shows
> “Advanced to Tomorrow.” The timebox is 06:00–23:00 in 30-minute slots with the
> current slot highlighted. Sync is optional (server URL + Bearer token) and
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
- `design/ui-kit/focuscore_macos_ui.html` — SwiftUI popover, sheet, celebration.
- `design/ui-kit/focuscore_windows_ui.html` — Fluent 2-inspired window and tray.

Treat the HTML as the visual reference, not as production code. It loads
Tailwind and Lucide from CDNs and is intended for review only. Where the kit
says WinUI 3, substitute the WinForms constraints in section 4.
