import SwiftUI

/// Settings view hosted inside the main window's rounded content canvas,
/// reusing SyncSettingsView without the old popover Back button.
struct SettingsView: View {
    @EnvironmentObject var service: FocusCoreService

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            VStack(alignment: .leading, spacing: 2) {
                Text("Settings")
                    .font(.system(size: 23, weight: .bold))
                    .foregroundStyle(FocusTheme.text)
                Text("FocusCore is local-first. Sync is optional.")
                    .font(.system(size: 11.5))
                    .foregroundStyle(FocusTheme.textMuted)
            }
            .padding(.horizontal, 28)
            .padding(.top, 20)
            .padding(.bottom, 16)

            Rectangle()
                .fill(FocusTheme.outline)
                .frame(height: 1)

            ScrollView {
                SyncSettingsView(showsBackButton: false, onBack: nil)
                    .environmentObject(service)
                    .frame(maxWidth: 560, alignment: .leading)
                    .padding(24)
                    .frame(maxWidth: .infinity, alignment: .center)
            }
            .scrollIndicators(.never)
        }
    }
}
