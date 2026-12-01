// swift-tools-version: 6.0
import PackageDescription

let package = Package(
    name: "FocusCore",
    // MenuBarExtra needs macOS 13; keep the deployment target broad so the
    // app also launches on Monterey-era hardware instead of dying in dyld.
    platforms: [.macOS(.v13)],
    products: [
        .executable(name: "FocusCore", targets: ["FocusCore"]),
    ],
    dependencies: [],
    targets: [
        .executableTarget(
            name: "FocusCore",
            dependencies: [],
            path: "Sources/FocusCore",
            linkerSettings: [
                .linkedLibrary("focuscore"),
                .unsafeFlags(["-L", "Frameworks", "-lfocuscore"])
            ]
        ),
    ]
)

// CI build notes:
//   * The Rust core builds `libfocuscore.a` (aarch64 + x86_64) via CI and exposes the C ABI
//     declared in FocusCoreService.swift (focuscore_open/close/quick_add/version).
//   * Link the static lib into this target on CI (linker flags or an `.systemLibrary`
//     target with a module map) before `swift build --release`.
//   * Artifact: .build/release/FocusCore