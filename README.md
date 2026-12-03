# FocusCore

Native cross-platform personal productivity suite: tasks, subtasks, markdown notes,
daily timeboxing, and task-linked Pomodoro/time tracking.

**Local-first, zero WebViews.** Every client uses native OS UI toolkits
(<40 MB idle RAM, near-zero idle CPU).

```
core/              Rust shared library (SQLite, timer engine, sync client)
server/            Go single-binary REST sync server + SQLite
clients/windows/   C# + WinUI 3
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
| M3 — Windows client (WinUI 3) | in progress | passing |
| M4 — Android client (Compose) | in progress | passing |
| M5 — macOS client + CI | in progress | passing |

### Toolchains

| Platform | Stack |
|---|---|
| Android | API 37.1, AGP 9.5.3, Gradle 9.9.3, Kotlin 2.4.21, JDK 25 |
| Windows | .NET 11, Windows App SDK 2.7.0, Windows SDK 10.0.26100 |
| macOS | Swift 6 / SwiftPM, universal static Rust core |
| Core | Stable Rust, UniFFI + C ABI |

## Build

Each platform builds on GitHub Actions runners (this host has no macOS/Windows toolchains).
See `.github/workflows/`. Releases attach platform artifacts; download from the
[Releases](https://github.com/vikas-kukreti/focuscore/releases) page to test.

## Download

Latest release: **v0.2.0**

| Platform | Download |
|---|---|
| Android (7.0+) | [FocusCore-0.2.0-release.apk](https://github.com/vikas-kukreti/focuscore/releases/download/v0.2.0/FocusCore-0.2.0-release.apk) |
| Windows x64 | [FocusCore-0.2.0-windows-x64.zip](https://github.com/vikas-kukreti/focuscore/releases/download/v0.2.0/FocusCore-0.2.0-windows-x64.zip) |
| macOS 13+ (universal) | [FocusCore-0.2.0-macos.dmg](https://github.com/vikas-kukreti/focuscore/releases/download/v0.2.0/FocusCore-0.2.0-macos.dmg) |

Checksums are listed in the [release notes](https://github.com/vikas-kukreti/focuscore/releases/tag/v0.2.0).

## License

MIT
