# FocusCore

Native cross-platform personal productivity suite: tasks, subtasks, markdown notes,
daily timeboxing, and task-linked Pomodoro/time tracking.

**Local-first, zero WebViews.** Every client uses native OS UI toolkits
(<40 MB idle RAM, near-zero idle CPU).

### Timer and breaks

- A five-second **Get ready** countdown starts every fresh Pomodoro.
- Choose **No breaks**, **5 minutes**, or **10 minutes**. Work rolls into the
  break automatically, then back to idle when the break ends.
- Break and session-end moments get a large above-windows celebration with a
  rotating quote, plus a native notification.
- With an optional sync server configured, the live work/break state follows
  you across Android, macOS, and Windows. Remaining time is derived from shared
  timestamps, so a break started on the laptop appears on the phone.

```
core/              Rust shared library (SQLite, timer engine, sync client)
server/            Go single-binary REST sync server + SQLite
clients/windows/   C# + WinForms (.NET 11); WinUI 3 prototype kept for reference
clients/android/   Kotlin + Jetpack Compose
clients/macos/     Swift + SwiftUI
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

Latest release: **v0.3.6**

| Platform | Download |
|---|---|
| Android (7.0+) | [FocusCore-0.3.6-release.apk](https://github.com/vikas-kukreti/focuscore/releases/download/v0.3.6/FocusCore-0.3.6-release.apk) |
| Windows x64 | [FocusCore-0.3.6-windows-x64.exe](https://github.com/vikas-kukreti/focuscore/releases/download/v0.3.6/FocusCore-0.3.6-windows-x64.exe) |
| macOS 13+ (universal) | [FocusCore-0.3.6-macos.dmg](https://github.com/vikas-kukreti/focuscore/releases/download/v0.3.6/FocusCore-0.3.6-macos.dmg) |

Checksums are listed in the [release notes](https://github.com/vikas-kukreti/focuscore/releases/tag/v0.3.6).

### Windows prerequisites

The Windows download is a small framework-dependent executable. Install the
[.NET 11 Desktop Runtime](https://dotnet.microsoft.com/download/dotnet/11.0)
once before launching it on a clean PC. There is no Windows App SDK, ONNX, or
DirectML requirement. Most Windows 10 and 11 development machines already have
the .NET Desktop Runtime; without it Windows shows the standard install prompt
instead of starting.

## Design

Product and UI direction live in [DESIGN-BRIEF.md](DESIGN-BRIEF.md). The v2
Stone & Slate reference kit is in [design/ui-kit](design/ui-kit).

## License

MIT
