import SwiftUI

/// Optional sync configuration. FocusCore is local-first: nothing leaves the Mac
/// until a server URL and token are saved *and* a sync succeeds.
struct SyncSettingsView: View {
    @EnvironmentObject var service: FocusCoreService
    @Environment(\.dismiss) private var dismiss

    @State private var url: String = ""
    @State private var token: String = ""
    @State private var message: String?
    @State private var messageIsError = false
    @State private var isSyncing = false
    @State private var launchAtLogin = LaunchAgent.isEnabled

    private var trimmedURL: String { url.trimmingCharacters(in: .whitespacesAndNewlines) }
    private var trimmedToken: String { token.trimmingCharacters(in: .whitespacesAndNewlines) }

    private var urlValid: Bool {
        trimmedURL.isEmpty || trimmedURL.hasPrefix("http://") || trimmedURL.hasPrefix("https://")
    }

    private var canSync: Bool {
        !trimmedURL.isEmpty && !trimmedToken.isEmpty && urlValid && !isSyncing
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            HStack(spacing: 10) {
                Image(systemName: "arrow.triangle.2.circlepath.circle.fill")
                    .font(.system(size: 26))
                    .foregroundStyle(Color.accentColor)
                VStack(alignment: .leading, spacing: 1) {
                    Text("Settings")
                        .font(.headline)
                    Text("FocusCore is local-first. Sync is optional.")
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                }
            }

            Divider()

            Toggle(isOn: $launchAtLogin) {
                VStack(alignment: .leading, spacing: 1) {
                    Text("Launch at login")
                        .font(.callout)
                    Text("Adds a per-user LaunchAgent (no admin required).")
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                }
            }
            .toggleStyle(.switch)
            .onChange(of: launchAtLogin) { enabled in
                do {
                    try LaunchAgent.setEnabled(enabled)
                    message = enabled ? "Added to login items." : "Removed from login items."
                    messageIsError = false
                } catch {
                    launchAtLogin = LaunchAgent.isEnabled
                    message = error.localizedDescription
                    messageIsError = true
                }
            }

            Divider()

            VStack(alignment: .leading, spacing: 6) {
                Text("Server URL")
                    .font(.caption)
                    .fontWeight(.semibold)
                    .foregroundStyle(.secondary)
                TextField("https://focus.example.com", text: $url)
                    .textFieldStyle(.roundedBorder)
                if !urlValid {
                    Label("URL must start with http:// or https://", systemImage: "exclamationmark.triangle.fill")
                        .font(.caption2)
                        .foregroundStyle(.orange)
                }
            }

            VStack(alignment: .leading, spacing: 6) {
                Text("Access token")
                    .font(.caption)
                    .fontWeight(.semibold)
                    .foregroundStyle(.secondary)
                SecureField("Paste your token", text: $token)
                    .textFieldStyle(.roundedBorder)
            }

            HStack(spacing: 6) {
                Circle()
                    .fill(statusColor)
                    .frame(width: 6, height: 6)
                Text(statusText)
                    .font(.caption2)
                    .foregroundStyle(.secondary)
            }

            if let message {
                Label(message, systemImage: messageIsError
                      ? "exclamationmark.triangle.fill"
                      : "checkmark.circle.fill")
                    .font(.caption2)
                    .foregroundStyle(messageIsError ? .orange : .green)
                    .lineLimit(2)
            }

            Divider()

            HStack(spacing: 8) {
                Button("Close") { dismiss() }
                Spacer()
                if service.isSyncConfigured || !trimmedURL.isEmpty || !trimmedToken.isEmpty {
                    Button("Disconnect") {
                        service.saveSyncSettings(serverURL: "", token: "")
                        url = ""
                        token = ""
                        message = "Disconnected. Everything stays local."
                        messageIsError = false
                    }
                }
                Button("Sync Now") { runSync() }
                    .disabled(!canSync)
                Button("Save") { save(andSync: false) }
                    .keyboardShortcut(.defaultAction)
                    .disabled(!urlValid)
            }
        }
        .padding(20)
        .frame(width: 420)
        .onAppear {
            url = service.serverURL
            token = service.token
        }
    }

    private var statusColor: Color {
        switch service.syncStatus {
        case .connected: return .green
        case .syncing: return .yellow
        case .error: return .red
        case .disconnected, .localOnly: return .gray
        }
    }

    private var statusText: String {
        switch service.syncStatus {
        case .connected:
            if let last = service.lastSyncAt {
                let relative = RelativeDateTimeFormatter()
                relative.unitsStyle = .short
                return "Synced " + relative.localizedString(for: last, relativeTo: Date())
            }
            return "Synced"
        case .syncing: return "Syncing…"
        case .error: return "Sync failed"
        case .disconnected: return "Configured, not synced yet"
        case .localOnly: return "Local only — no server configured"
        }
    }

    private func save(andSync: Bool) {
        guard urlValid else { return }
        service.saveSyncSettings(serverURL: url, token: token)
        if trimmedURL.isEmpty || trimmedToken.isEmpty {
            message = "Saved. Sync stays off until both fields are filled."
            messageIsError = false
            return
        }
        message = "Saved. Press Sync Now to connect."
        messageIsError = false
        if andSync { runSync() }
    }

    private func runSync() {
        guard canSync else { return }
        service.saveSyncSettings(serverURL: url, token: token)
        isSyncing = true
        message = nil
        Task {
            await service.syncNow()
            isSyncing = false
            switch service.syncStatus {
            case .connected:
                message = "Sync complete."
                messageIsError = false
            case .error:
                message = service.errorMessage ?? "Sync failed."
                messageIsError = true
            default:
                message = service.errorMessage
                messageIsError = true
            }
        }
    }
}
