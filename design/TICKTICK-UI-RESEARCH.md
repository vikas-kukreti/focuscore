# TickTick & Zen Browser UI Research for FocusCore

**Date:** 2026-12-08  
**Scope:** Inform the unified FocusCore shell across macOS, Windows, and Android: the five-destination navigation model, desktop sidebar and inspector patterns, mobile drawer/rail behavior, and the compact menu-bar companion.

---

## 1. TickTick — Cross-Platform Task App Patterns

Across macOS, Windows, and Android, TickTick balances dense daily-execution tooling (tasks, smart lists, built-in Pomodoro timer) with platform-appropriate navigation and fast capture.

### Key Observations

- **Three-panel desktop layout (`Sidebar → Task List → Detail Inspector`):**  
  On macOS and Windows, TickTick organizes work in three horizontal columns: a collapsible left navigation sidebar for smart lists and custom collections, a center task list pane for scanning and checking off items, and a trailing right-hand inspector pane for task notes, subtasks, scheduling, and focus controls without forcing a full-screen context switch.
- **Smart lists as primary daily entry points:**  
  Predefined smart lists (*Today*, *Inbox*, *Tomorrow*, *Next 7 Days*, *Overdue*) automatically aggregate tasks by schedule and state so users start from what matters today instead of manually filing tasks into folders first.
- **Quick add & keyboard-first capture:**  
  TickTick prioritizes low-friction capture via an always-accessible inline add bar inside lists, keyboard-driven selection (`↑`/`↓`, `Enter` to submit, `Escape` to dismiss), and a global quick-add shortcut (`Cmd+Shift+A` / `Ctrl+Shift+A`) plus a lightweight menu-bar mini window (`Cmd+Shift+O` on macOS) so capturing a task never requires hunting for the full window.
- **Native titlebar/toolbar integration:**  
  Desktop clients embed actions and list headers directly into a compact, unified top region alongside native window chrome rather than stacking heavy toolbars.
- **Consistent cross-platform brand with platform-native navigation:**  
  The core data model, task semantics, and built-in Pomodoro timer stay consistent across macOS, Windows, and Android, while the shell adapts to each OS: a persistent collapsible sidebar + multi-pane inspector on desktop vs. a mobile-first single-column list with a customizable bottom tab bar, swipe gestures, interactive home widgets, and persistent timer notifications on Android.

---

## 2. Zen Browser — Calm Vertical Sidebar & Canvas Patterns

Zen Browser (a Firefox/Gecko-based browser heavily influenced by Arc's spatial layout) demonstrates how a vertical-first shell creates calm focus on widescreen desktops.

### Key Observations

- **Vertical sidebar as primary navigation:**  
  Instead of crowding controls into horizontal top strips, Zen places navigation, pinned essentials, and workspace/context switches in a dedicated left vertical rail that suits modern desktop aspect ratios and leaves maximum vertical room for content.
- **Essentials / pinned items:**  
  High-frequency destinations stay anchored at the top or dedicated slots in the sidebar so the user's core daily surfaces are always one click or shortcut away regardless of what else is open.
- **Collapsible icon rail & compact mode:**  
  The sidebar toggles cleanly between a full-width labeled rail and a compact icon-only strip (or auto-hiding compact mode via keyboard shortcut), letting users trade navigation labels for distraction-free canvas space during deep work.
- **Rounded content canvas over warm/neutral surfaces:**  
  Zen frames the active workspace inside a rounded container inset slightly from the window edge, visually separating the translucent/tinted sidebar from the calm content surface.
- **Minimal chrome & calm focus:**  
  Window controls integrate cleanly into a thin, transparent/hidden titlebar region without redundant toolbars, heavy shadows, or decorative clutter, keeping attention squarely on the active task or content.

---

## 3. Applied to FocusCore macOS

| Principle (TickTick / Zen) | Concrete Decision in FocusCore macOS |
|---|---|
| **Normal desktop window + compact menu bar companion** (TickTick desktop + mini window) | Promote FocusCore to a regular Dock/window app (`LSUIElement = false`, `Window("FocusCore", id: "main")` at `1180×760` default, `900×600` min) while reducing `MenuBarExtra` to `MenuBarCoreView` (timer card, active + up to 3 Today tasks with Inbox fallback, inline quick add for Today, Open FocusCore, Quit). |
| **Keyboard-first global capture without hijacking workflow** (TickTick quick add) | Repurpose `PopoverCoordinator` (`Control+Shift+Space`) to open a compact `QuickAddPopoverView` near the menu bar that schedules into Today without forcing open the full main window. |
| **Three-pane desktop IA** (TickTick `Sidebar → List → Inspector`) | Structure `MainWindowView` with a collapsible left `WindowSidebar`, a central surface (`TaskListView` for Today/Inbox/Completed, `CalendarView`, `FocusView` for Pomodoro, or `SettingsView`), and a trailing `TaskDetailPopoverView` inspector (`340 pt`, via `TaskInspectorSplitView`) that automatically falls back to a sheet below `720 pt` canvas width. |
| **Unified FocusCore navigation & date mapping** (TickTick Smart Lists + Calendar) | Align the sidebar with five primary destinations (**Today**, **Inbox**, **Calendar**, **Pomodoro**, **Settings**) plus a low-emphasis secondary **Completed** row (retiring the separate "All Tasks" tab): **Today** shows open tasks scheduled today or overdue (`scheduledDate != nil && startOfDay <= today`); **Inbox** shows open unscheduled tasks (`scheduledDate == nil`); **Calendar** shows a 7-column month grid (`Calendar.current` + `firstWeekday`) with task-count indicators, a selected-day list including visibly checked-off completed tasks, and date-targeted quick add (`"Add a task for Mon, Dec 8…"`). |
| **Vertical sidebar with collapsible icon rail & pinned status** (Zen vertical sidebar + Essentials) | Build `WindowSidebar` at `244 pt` expanded, collapsible to a `68 pt` icon rail (persisted via `@AppStorage`), with brand header, live search bar (filtering the current destination with cross-list fallback), primary destination rows with counts/active indicator, a low-emphasis Completed row below a divider, tooltips when collapsed, and a pinned live timer/sync status card at the bottom. |
| **Rounded inset content canvas & minimal chrome** (Zen Browser surface framing) | Use `.windowStyle(.hiddenTitleBar)` with native traffic lights, a warm paper (`#F6F5F2`) / near-black (`#0C0D10`) window backdrop, translucent `.ultraThinMaterial` sidebar separation, and a 14 pt rounded content canvas inset 10 pt from the window edges with a 1 px hairline outline. |
| **Keyboard-driven desktop flow** (TickTick + native macOS) | Bind `Cmd+N` (context-aware quick add for Today, Inbox, or selected Calendar day), `Cmd+F` (sidebar search), `Cmd+1/2/3/4` (Today / Inbox / Calendar / Pomodoro), `Cmd+,` (Settings), `Ctrl+Cmd+S` (toggle sidebar), `Cmd+0` (open window), `Escape` (clear search or close inspector), and preserve bare `Space` pause/resume outside text fields alongside standard macOS `CommandGroup` menu items. |

---

## 4. Windows and Android Implementation

The same five primary destinations (**Today**, **Inbox**, **Calendar**, **Pomodoro**, **Settings**, plus low-emphasis access to **Completed**) now ship on all three clients while keeping each OS's native shell:

- **Windows (WinForms):** A `1120×780` window with a `220 px` left sidebar (`68 px` collapsed icon rail), Today/Inbox/Calendar/Pomodoro/Settings destinations, a native `MonthCalendar` with bolded task dates and a selected-day list, date-aware inline quick add, in-window task detail, embedded settings, and the existing tray icon, global hotkey, notifications, and timer. No WinUI/WPF or new dependencies.
- **Android (Jetpack Compose):** A responsive `FocusAppShell`: a permanent left sidebar at `>= 840 dp`; on phones, a four-item bottom navigation (`Tasks`, `Calendar`, `Pomodoro`, `Settings`) plus a left drawer for Today/Inbox/Completed. The reference-driven polish adds an AMOLED black dark theme with a periwinkle-blue accent, grouped task cards, FAB task composer, date/repeat bottom sheets with rescheduling, a full-screen ring Pomodoro workspace, a searchable task picker sheet, Focus Statistics, and grouped settings. Reference features that require unsupported fields (Time, Duration, Reminder times, Snooze, Yearly/Custom repeat, profiles/Premium/AI/integrations) were intentionally skipped. QR pairing, deep links, widgets, foreground service, and notifications remain.
- **Shared behavior:** Today shows tasks scheduled today or overdue; Inbox shows unscheduled tasks; Calendar shows the selected day including completed tasks; Pomodoro draws from Today first, then Inbox; quick add schedules to the active context.

---

## 5. Sources Cited

- TidBITS — *TickTick Provides a Focused Daily Task List and More* (2025-08-14): https://tidbits.com/2025/08/14/ticktick-provides-a-focused-daily-task-list-and-more/
- PCMag — *TickTick Review*: https://www.pcmag.com/reviews/ticktick
- Mac App Store — *TickTick: To-Do List & Calendar*: https://apps.apple.com/us/app/ticktick-to-do-list-calendar/id966085870?mt=12
- Upbase — *TickTick Review*: https://upbase.io/blog/ticktick-review/
- Zen Browser Documentation — *FAQ*: https://docs.zen-browser.app/faq
- OMG! Ubuntu — *Zen Browser is What Mozilla Firefox Should Be* (2025-08): https://www.omgubuntu.co.uk/2025/08/zen-browser-is-what-mozilla-firefox-should-be
- Wikipedia — *Zen Browser*: https://en.wikipedia.org/wiki/Zen_Browser
