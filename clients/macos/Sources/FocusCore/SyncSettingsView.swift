import SwiftUI

/// Optional sync and startup configuration embedded inside the main window's
/// Settings view (or standalone with an optional Back button).
/// FocusCore is local-first: nothing leaves the Mac until a server URL and
/// token are saved *and* a sync succeeds.
struct SyncSettingsView: View {
    @EnvironmentObject var service: FocusCoreService

    var showsBackButton: Bool = true
    var onBack: (() -> Void)? = nil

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
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                if showsBackButton, let onBack {
                    HStack(spacing: 8) {
                        Button {
                            onBack()
                        } label: {
                            Label("Back", systemImage: "chevron.left")
                        }
                        .buttonStyle(.bordered)
                        .keyboardShortcut(.cancelAction)

                        Spacer()
                    }
                    .controlSize(.small)

                    HStack(spacing: 10) {
                        FocusMark(size: 26)
                        VStack(alignment: .leading, spacing: 1) {
                            Text("Settings")
                                .font(.system(size: 15, weight: .semibold))
                                .foregroundStyle(FocusTheme.text)
                            Text("FocusCore is local-first. Sync is optional.")
                                .font(.system(size: 10.5))
                                .foregroundStyle(FocusTheme.textMuted)
                                .fixedSize(horizontal: false, vertical: true)
                        }
                    }

                    Rectangle()
                        .fill(FocusTheme.outline)
                        .frame(height: 1)
                }

                Toggle(isOn: $launchAtLogin) {
                    VStack(alignment: .leading, spacing: 1) {
                        Text("Launch at login")
                            .font(.system(size: 12.5))
                            .foregroundStyle(FocusTheme.text)
                        Text("Adds a per-user LaunchAgent (no admin required).")
                            .font(.system(size: 10.5))
                            .foregroundStyle(FocusTheme.textMuted)
                            .fixedSize(horizontal: false, vertical: true)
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

                Rectangle()
                    .fill(FocusTheme.outline)
                    .frame(height: 1)

                VStack(alignment: .leading, spacing: 5) {
                    Text("Server URL")
                        .font(.system(size: 10.5, weight: .semibold))
                        .foregroundStyle(FocusTheme.textMuted)
                    TextField("https://focus.example.com", text: $url)
                        .textFieldStyle(.roundedBorder)
                    if !urlValid {
                        Label("URL must start with http:// or https://", systemImage: "exclamationmark.triangle.fill")
                            .font(.system(size: 10.5))
                            .foregroundStyle(FocusTheme.errorAccent)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                }

                VStack(alignment: .leading, spacing: 5) {
                    Text("Access token")
                        .font(.system(size: 10.5, weight: .semibold))
                        .foregroundStyle(FocusTheme.textMuted)
                    SecureField("Paste your token", text: $token)
                        .textFieldStyle(.roundedBorder)
                }

                HStack(spacing: 6) {
                    Circle()
                        .fill(statusColor)
                        .frame(width: 6, height: 6)
                    Text(statusText)
                        .font(.system(size: 10.5))
                        .foregroundStyle(FocusTheme.textMuted)
                }

                if let message {
                    Label(message, systemImage: messageIsError
                          ? "exclamationmark.triangle.fill"
                          : "checkmark.circle.fill")
                        .font(.system(size: 10.5))
                        .foregroundStyle(messageIsError ? FocusTheme.errorAccent : FocusTheme.successAccent)
                        .fixedSize(horizontal: false, vertical: true)
                }

                Rectangle()
                    .fill(FocusTheme.outline)
                    .frame(height: 1)

                HStack(spacing: 6) {
                    if service.isSyncConfigured || !trimmedURL.isEmpty || !trimmedToken.isEmpty {
                        Button("Disconnect") {
                            service.saveSyncSettings(serverURL: "", token: "")
                            url = ""
                            token = ""
                            message = "Disconnected. Everything stays local."
                            messageIsError = false
                        }
                        .buttonStyle(.bordered)
                    }
                    Spacer(minLength: 4)
                    Button("Sync Now") { runSync() }
                        .buttonStyle(.bordered)
                        .disabled(!canSync)
                    Button("Save") { save(andSync: false) }
                        .buttonStyle(.borderedProminent)
                        .disabled(!urlValid)
                }
            }
            .padding(showsBackButton ? 14 : 0)
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .scrollIndicators(.never)
        .onAppear {
            url = service.serverURL
            token = service.token
            launchAtLogin = LaunchAgent.isEnabled
        }
    }

    private var statusColor: Color {
        switch service.syncStatus {
        case .connected: return FocusTheme.successAccent
        case .syncing: return FocusTheme.pauseAccent
        case .error: return FocusTheme.errorAccent
        case .disconnected, .localOnly: return FocusTheme.textMuted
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
