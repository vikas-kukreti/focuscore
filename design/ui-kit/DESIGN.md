# FocusCore — Calm Native UI/UX Design Specification

**Version:** 0.3.5 (Overhaul) · **Updated:** 2026-12-04  
**Tagline:** _One thing at a time._

> **Implementation note (2026-12-05):** The Windows section below describes a
> WinUI 3 / Fluent 2 visual target. Production ships a framework-dependent
> **WinForms** client to keep the download small; treat WinUI 3 and Mica as
> reference only. See `DESIGN-BRIEF.md` section 4 for the binding constraints.

---

## 1. Design Philosophy

FocusCore is a **local-first personal productivity suite** built with native OS toolkits (Android Jetpack Compose Material 3, macOS SwiftUI, Windows WinUI 3) over a shared Rust + SQLite (WAL) core.

- **Quiet Instrument, Not Gamified:** No streak counters, mascots, confetti storms, or neon SaaS gradients.
- **Unified Vertical Rhythm:** Every platform follows the same calm, single-column flow inspired by the macOS popover:
  1. **Header** (App title, date, quick utility actions)
  2. **Hero Focus Card** (Status dot + eyebrow, break chips, active task, tabular `MM:SS` clock, Start/Pause/Stop, hairline progress bar)
  3. **Inline Quick-Add** (`What do you want to focus on?` + one-tap repeat cycling)
  4. **Segmented `Today | All` Toggle** + open task count
  5. **Hairline Task List** (Native rounded-square checkbox, title, repeat/subtask metadata, hover/selection play button)
  6. **Honest Footer** (`Stored locally on this device` or live sync state)
- **Native Controls, Native Surfaces:** Each client uses its OS's real UI toolkit, inheriting native platform materials and system color roles as the base (macOS popover material + AppKit semantic colors, Windows `SystemColors` + .NET 11 `SystemColorMode.System`, Android 12+ Material 3 dynamic color), with FocusCore's low-saturation **Stone & Slate** / **Crisp Obsidian** palette as the calm fallback and shared status accent tokens.

---

## 2. Color Tokens

Base window, card, input, text, and hairline tokens come from the host OS when available:
- **macOS:** The popover backdrop stays transparent to reveal system material; inline settings render in the same popover; cards use `.thinMaterial` / `.regularMaterial` (or `.controlBackgroundColor` / `.windowBackgroundColor` under Increase Contrast); text, lines, and primary accent map to AppKit semantic colors (`.labelColor`, `.secondaryLabelColor`, `.separatorColor`, `.tertiaryLabelColor`, `.controlAccentColor`).
- **Windows (WinForms):** Window, surface, text, and hairline roles map to `SystemColors` (`Control`, `Window`, `WindowText`, `GrayText`, `ControlDark`, `ControlDarkDark`, `Highlight`/`HotTrack` in High Contrast) with `Application.SetColorMode(SystemColorMode.System)` on .NET 11 and DWM dark title bar / `AppsUseLightTheme` fallback.
- **Android:** Material 3 dynamic color (`dynamicLightColorScheme` / `dynamicDarkColorScheme` on Android 12+) supplies `background`, `surfaceContainer*`, `onSurface*`, `outline*`, and `primary*` roles.

The **Stone & Slate** tokens below serve as the fallback palette (Android 7–11 and static references) and define the restrained phase/status accents across all platforms:

### Dark Mode (Crisp Obsidian — fallback & status accents)
| Token | Value | Use |
|---|---|---|
| `bg` | `#0C0D10` | App / window / popover background |
| `surface` | `#15171C` | Elevated cards, task container, dialogs |
| `surfaceSubtle` | `#1F222A` | Tonal chips, segmented track, inputs |
| `text` | `#F4F5F7` | Primary text & clock numerals |
| `textMuted` | `#989DA8` | Secondary metadata, placeholders |
| `primary` | `#8B9FD9` | Calm periwinkle-slate primary accent |
| `primaryContainer` | `rgba(139, 159, 217, 0.16)` | Active chips & selected containers |
| `onPrimary` | `#0C0F17` | Text/icons on primary fill |
| `outline` | `rgba(255, 255, 255, 0.085)` | 1px card & row hairlines |
| `outlineStrong` | `rgba(255, 255, 255, 0.24)` | Unchecked checkbox borders |
| `breakAccent` | `#5BB59C` | Break phase & break celebration |
| `pauseAccent` | `#E0A952` | Paused, Get-Ready, session complete |
| `successAccent` | `#5CB88A` | Synced state, break complete |
| `errorAccent` | `#E07878` | Sync error, destructive confirm |

### Light Mode (Warm Stone & Slate — fallback & status accents)
| Token | Value | Use |
|---|---|---|
| `bg` | `#F6F5F2` | Warm alabaster paper background |
| `surface` | `#FFFFFF` | Crisp paper cards & rows |
| `surfaceSubtle` | `#ECEAE4` | Warm stone chips & inputs |
| `text` | `#1C1D20` | Soft charcoal ink |
| `textMuted` | `#6B6D76` | Secondary labels & metadata |
| `primary` | `#4A5D80` | Calm ink-slate primary accent |
| `primaryContainer` | `#E3E7F0` | Active chips & containers |
| `onPrimary` | `#FFFFFF` | Text/icons on primary fill |
| `outline` | `#E2E0DA` | 1px card & row hairlines |
| `outlineStrong` | `#A5A39C` | Unchecked checkbox borders |
| `breakAccent` | `#3D7A68` | Muted eucalyptus sage |
| `pauseAccent` | `#B07D2B` | Warm amber-ochre |
| `successAccent` | `#3B7A57` | Synced state, break complete |
| `errorAccent` | `#B54A44` | Sync error, destructive confirm |

---

## 3. Typography & Hierarchy

- **UI Sans:** Platform native (`Roboto` on Android, `SF Pro` on macOS, `Segoe UI Variable` on Windows).
- **Clock Numerals:** Tabular monospaced (`FontFamily.Monospace`, `.monospaced`, `Cascadia Mono` / `Consolas`).
- **Scale:**
  - **Clock:** `34–40 pt/sp` bold, tight tracking (`-0.02em`)
  - **Screen Title:** `19–20 pt/sp` semibold
  - **Task Row Title:** `13.5–14 pt/sp` medium (single-line truncation)
  - **Metadata / Sub-labels:** `11–12 pt/sp` regular
  - **Status Eyebrow:** `10–11 pt/sp` semibold, uppercase, `+0.06em` tracking

---

## 4. Micro-Interactions & Keyboard UX

1. **Breathing Status Dot:** Gentle 2.6s opacity pulse (`0.95 → 0.40`) during `FOCUSING` and `BREAK` phases (disabled under `prefers-reduced-motion`).
2. **5-Second Get-Ready Ring:** Calm radial SVG ring sweeping from `5 → 1` before work begins; `Esc` cancels cleanly back to `READY`.
3. **Tactile Checkbox & Repeating Tasks:** Checking a one-off task animates the SVG checkmark stroke (`200ms`); checking a repeating task (`Daily`, `Weekdays`, `Weekly`, `Monthly`) keeps it open and surfaces a non-intrusive `"Advanced to Tomorrow"` toast.
4. **Progressive Disclosure:** Secondary row actions (`Play`) stay hidden until hover/focus or row selection.
5. **Desktop Shortcuts:** `Space` toggles Pause/Resume, `Esc` dismisses Celebration/Get-Ready overlays, `Enter` submits inline Quick-Add, and `Ctrl/⌃+Shift+Space` summons the app.

---

## 5. Platform Implementations

### Android (`focuscore_android_ui.html`)
- **Toolkit:** Kotlin + Jetpack Compose (Material 3).
- **Layout:** No bottom navigation bar; **Settings** lives as a compact icon button in the `TopAppBar`.
- **Native Details:** Android 12+ Material 3 dynamic color (`dynamicLightColorScheme` / `dynamicDarkColorScheme`) with Stone & Slate fallback, `16dp` `surfaceContainerLow` tonal cards, `SingleChoiceSegmentedButtonRow` (`Today | All`), `FilterChip` selectors, `4dp` rounded-square checkboxes, Glance home widget, Quick Settings tile, and sticky foreground-service notification.

### macOS (`focuscore_macos_ui.html`)
- **Toolkit:** Swift 6 + SwiftUI.
- **Layout:** Menu bar extra (`MM:SS` + truncated task) opening a `360 pt` translucent popover.
- **Native Details:** Unpainted popover roots so system material shows through, `.thinMaterial` cards (solid `.controlBackgroundColor` under Increase Contrast), AppKit semantic text/line/accent colors (`.controlAccentColor`), native `.bordered`/`.borderedProminent` buttons, `NSSegmentedControl` (`Today | All` and `Off / 5m / 10m`), `3pt` checkboxes, inline Sync Settings route inside the same 360 pt popover, and a fullscreen dimmed celebration overlay with a centered `.regularMaterial` card across all spaces.

### Windows (`focuscore_windows_ui.html`)
- **Toolkit:** C# + WinForms (.NET 11), styled to Fluent 2 proportions without WinUI 3 / Windows App SDK dependencies.
- **Layout:** `760×820` native-chrome main window following the exact same vertical rhythm, including the `Today | All` segmented toggle above the task list.
- **Native Details:** `Application.SetColorMode(SystemColorMode.System)` + `SystemColors`-backed surfaces/text (`Control`, `Window`, `WindowText`, `GrayText`, `ControlDark`, `Highlight`/`HotTrack`), `AppsUseLightTheme` + DWM dark title bar fallback, `SystemInformation.HighContrast` & `UIEffectsEnabled` support, standard WinForms buttons/text boxes, custom owner-drawn task rows/controls, system tray menu, and a fullscreen dimmed overlay with a centered `560×320` celebration card.
