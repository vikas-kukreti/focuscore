import Foundation

/// Per-user login item implemented as a LaunchAgent in ~/Library/LaunchAgents.
/// This is the pre-notarization friendly path: no admin, no SMAppService
/// approval prompts, and removal is just a file delete + `launchctl bootout`.
enum LaunchAgent {
    static let label = "com.focuscore.macOS"

    static var plistURL: URL {
        FileManager.default.homeDirectoryForCurrentUser
            .appendingPathComponent("Library/LaunchAgents/\(label).plist")
    }

    static var isEnabled: Bool {
        FileManager.default.fileExists(atPath: plistURL.path)
    }

    static func setEnabled(_ enabled: Bool) throws {
        if enabled {
            try enable()
        } else {
            disable()
        }
    }

    private static func enable() throws {
        let executable = Bundle.main.executablePath
            ?? CommandLine.arguments.first
            ?? "/Applications/FocusCore.app/Contents/MacOS/FocusCore"
        let plist: [String: Any] = [
            "Label": label,
            "ProgramArguments": [executable],
            "RunAtLoad": true,
            "ProcessType": "Interactive",
        ]
        let data = try PropertyListSerialization.data(
            fromPropertyList: plist, format: .xml, options: 0
        )
        try FileManager.default.createDirectory(
            at: plistURL.deletingLastPathComponent(),
            withIntermediateDirectories: true
        )
        try data.write(to: plistURL, options: .atomic)

        // Reload if it is already bootstrapped; ignore "already loaded" errors.
        runLaunchctl(["bootout", "gui/\(getuid())/\(label)"])
        runLaunchctl(["bootstrap", "gui/\(getuid())", plistURL.path])
    }

    private static func disable() {
        runLaunchctl(["bootout", "gui/\(getuid())/\(label)"])
        try? FileManager.default.removeItem(at: plistURL)
    }

    private static func runLaunchctl(_ arguments: [String]) {
        let process = Process()
        process.executableURL = URL(fileURLWithPath: "/bin/launchctl")
        process.arguments = arguments
        process.standardOutput = FileHandle.nullDevice
        process.standardError = FileHandle.nullDevice
        try? process.run()
        process.waitUntilExit()
    }
}
