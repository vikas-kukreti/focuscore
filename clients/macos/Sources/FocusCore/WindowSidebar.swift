import SwiftUI

/// Zen-inspired collapsible vertical left sidebar for the main FocusCore window.
struct WindowSidebar: View {
    @EnvironmentObject var service: FocusCoreService
    @EnvironmentObject var nav: AppNavigationState
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.colorSchemeContrast) private var contrast

    @AppStorage("sidebar_collapsed") private var isCollapsed: Bool = false
    @FocusState private var searchFocused: Bool
    @State private var hoveredDestination: SidebarDestination? = nil

    private var sidebarWidth: CGFloat { isCollapsed ? 68 : 244 }

    private var todayCount: Int {
        FocusTaskQueries.todayOpenTasks(from: service).count
    }

    private var inboxCount: Int {
        FocusTaskQueries.inboxOpenTasks(from: service).count
    }

    private var completedCount: Int {
        FocusTaskQueries.completedTasks(from: service).count
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            topTrafficLightHeader

            if isCollapsed {
                collapsedContent
            } else {
                expandedContent
            }
        }
        .frame(width: sidebarWidth)
        .frame(maxHeight: .infinity, alignment: .top)
        .background {
            if contrast == .increased {
                FocusTheme.windowBackdrop
            } else {
                ZStack {
                    Rectangle().fill(.ultraThinMaterial)
                    FocusTheme.sidebarTint
                }
            }
        }
        .overlay(alignment: .trailing) {
            if contrast == .increased {
                Rectangle()
                    .fill(FocusTheme.outlineStrong)
                    .frame(width: 1)
            }
        }
        .ignoresSafeArea(.container, edges: .top)
        .onChange(of: nav.expandSidebarToken) { _ in
            setCollapsed(false)
        }
        .onChange(of: nav.focusSearchToken) { _ in
            setCollapsed(false)
            Swift.Task { @MainActor in
                searchFocused = true
            }
        }
        .onChange(of: searchFocused) { focused in
            nav.isSearchFocused = focused
        }
        .onChange(of: nav.searchText) { query in
            let trimmed = query.trimmingCharacters(in: .whitespacesAndNewlines)
            if !trimmed.isEmpty && !nav.destination.isTaskList {
                nav.selectDestination(.today)
            }
        }
        .onReceive(NotificationCenter.default.publisher(for: .focusCoreToggleSidebar)) { _ in
            setCollapsed(!isCollapsed)
        }
    }

    // MARK: - Top bar (clears macOS traffic lights)

    private var topTrafficLightHeader: some View {
        HStack {
            Spacer()
            if !isCollapsed {
                collapseButton
            }
        }
        .padding(.horizontal, 12)
        .frame(height: 38)
    }

    private var collapseButton: some View {
        Button {
            setCollapsed(!isCollapsed)
        } label: {
            Image(systemName: "sidebar.left")
                .font(.system(size: 12.5, weight: .medium))
                .foregroundStyle(FocusTheme.textMuted)
                .frame(width: 26, height: 26)
                .background(
                    RoundedRectangle(cornerRadius: 6, style: .continuous)
                        .fill(Color.clear)
                )
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .help(isCollapsed ? "Expand sidebar (⌃⌘S)" : "Collapse sidebar (⌃⌘S)")
        .accessibilityLabel(isCollapsed ? "Expand sidebar" : "Collapse sidebar")
    }

    // MARK: - Expanded sidebar

    private var expandedContent: some View {
        VStack(alignment: .leading, spacing: 14) {
            // Brand header
            HStack(spacing: 9) {
                FocusMark(size: 24)
                Text("FocusCore")
                    .font(.system(size: 14.5, weight: .semibold))
                    .foregroundStyle(FocusTheme.text)
                Text("Personal")
                    .font(.system(size: 10, weight: .medium))
                    .foregroundStyle(FocusTheme.textMuted)
                    .padding(.horizontal, 6)
                    .padding(.vertical, 2)
                    .background(
                        Capsule()
                            .fill(FocusTheme.surfaceSubtle.opacity(0.8))
                    )
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 14)
            .padding(.top, 2)

            // Search field
            HStack(spacing: 6) {
                Image(systemName: "magnifyingglass")
                    .font(.system(size: 11, weight: .medium))
                    .foregroundStyle(FocusTheme.textMuted)

                TextField("Search tasks…", text: $nav.searchText)
                    .textFieldStyle(.plain)
                    .font(.system(size: 12))
                    .foregroundStyle(FocusTheme.text)
                    .focused($searchFocused)
                    .onExitCommand {
                        if !nav.searchText.isEmpty {
                            nav.searchText = ""
                        } else {
                            searchFocused = false
                        }
                    }

                if !nav.searchText.isEmpty {
                    Button {
                        nav.searchText = ""
                    } label: {
                        Image(systemName: "xmark.circle.fill")
                            .font(.system(size: 11))
                            .foregroundStyle(FocusTheme.textMuted)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("Clear search")
                }
            }
            .padding(.horizontal, 9)
            .padding(.vertical, 6)
            .background(
                RoundedRectangle(cornerRadius: 8, style: .continuous)
                    .fill(FocusTheme.contentCanvas.opacity(0.82))
            )
            .overlay(
                RoundedRectangle(cornerRadius: 8, style: .continuous)
                    .strokeBorder(contrast == .increased ? FocusTheme.outlineStrong : FocusTheme.outline, lineWidth: 1)
            )
            .padding(.horizontal, 12)

            // Primary navigation + low-emphasis Completed secondary row
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    VStack(alignment: .leading, spacing: 3) {
                        Text("TASKS")
                            .font(.system(size: 10, weight: .semibold))
                            .tracking(0.7)
                            .foregroundStyle(FocusTheme.textMuted.opacity(0.85))
                            .padding(.horizontal, 10)
                            .padding(.bottom, 2)

                        sidebarRow(.today, count: todayCount)
                        sidebarRow(.inbox, count: inboxCount)
                        sidebarRow(.calendar, count: nil)
                    }

                    VStack(alignment: .leading, spacing: 3) {
                        Text("WORKSPACE")
                            .font(.system(size: 10, weight: .semibold))
                            .tracking(0.7)
                            .foregroundStyle(FocusTheme.textMuted.opacity(0.85))
                            .padding(.horizontal, 10)
                            .padding(.bottom, 2)

                        sidebarRow(.pomodoro, count: nil)
                        sidebarRow(.settings, count: nil)
                    }

                    Rectangle()
                        .fill(FocusTheme.outline)
                        .frame(height: 1)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 2)

                    sidebarRow(.completed, count: completedCount, lowEmphasis: true)
                }
                .padding(.horizontal, 10)
            }
            .scrollIndicators(.never)

            Spacer(minLength: 0)

            // Bottom live status card + sync status
            VStack(alignment: .leading, spacing: 8) {
                bottomTimerCard
                bottomSyncRow
            }
            .padding(.horizontal, 12)
            .padding(.bottom, 12)
        }
    }

    private func sidebarRow(_ item: SidebarDestination, count: Int?, lowEmphasis: Bool = false) -> some View {
        let isSelected = nav.destination == item
        let isHovered = hoveredDestination == item

        return Button {
            nav.selectDestination(item)
        } label: {
            HStack(spacing: 9) {
                Image(systemName: isSelected ? item.activeSymbol : item.symbol)
                    .font(.system(size: lowEmphasis ? 12 : 13, weight: isSelected ? .semibold : .medium))
                    .foregroundStyle(isSelected ? FocusTheme.primary : FocusTheme.textMuted.opacity(lowEmphasis ? 0.8 : 1))
                    .frame(width: 18)

                Text(item.title)
                    .font(.system(size: lowEmphasis ? 11.5 : 12.5, weight: isSelected ? .semibold : (lowEmphasis ? .regular : .medium)))
                    .foregroundStyle(isSelected
                                     ? FocusTheme.onPrimaryContainer
                                     : (lowEmphasis ? FocusTheme.textMuted : FocusTheme.text))
                    .lineLimit(1)

                Spacer(minLength: 4)

                if item == .pomodoro && service.timerState.kind != .idle {
                    BreathingDot(
                        color: service.timerState.phase == "break" ? FocusTheme.breakAccent : FocusTheme.primary,
                        breathing: service.timerState.kind == .running
                    )
                } else if let count, count > 0 {
                    Text("\(count)")
                        .font(.system(size: lowEmphasis ? 10.5 : 11, weight: .medium, design: .monospaced))
                        .monospacedDigit()
                        .foregroundStyle(isSelected
                                         ? FocusTheme.primary
                                         : FocusTheme.textMuted.opacity(lowEmphasis ? 0.8 : 1))
                }
            }
            .padding(.horizontal, 10)
            .padding(.vertical, lowEmphasis ? 5.5 : 7)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(
                RoundedRectangle(cornerRadius: 8, style: .continuous)
                    .fill(isSelected
                          ? FocusTheme.primaryContainer
                          : (isHovered ? FocusTheme.surfaceSubtle.opacity(0.6) : Color.clear))
            )
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .onHover { hovering in
            hoveredDestination = hovering ? item : (hoveredDestination == item ? nil : hoveredDestination)
        }
        .help(item.shortcutHint.map { "\(item.title) (\($0))" } ?? item.title)
        .accessibilityLabel(rowAccessibilityLabel(item, count: count))
        .accessibilityAddTraits(isSelected ? .isSelected : [])
    }

    private var bottomTimerCard: some View {
        let kind = service.timerState.kind
        let isRunning = kind == .running
        let isPaused = kind == .paused
        let isStarting = kind == .starting
        let isBreak = service.timerState.phase == "break" && kind != .idle
        let activeTask = FocusTaskQueries.activeTask(in: service)

        let dotColor: Color = {
            if isStarting || isPaused { return FocusTheme.pauseAccent }
            if isRunning && isBreak { return FocusTheme.breakAccent }
            if isRunning { return FocusTheme.primary }
            return FocusTheme.textMuted
        }()

        let statusText: String = {
            if isStarting { return "GET READY" }
            if isRunning && isBreak { return "BREAK" }
            if isRunning { return "FOCUSING" }
            if isPaused { return isBreak ? "BREAK PAUSED" : "PAUSED" }
            return "READY"
        }()

        let clockSec: Int = {
            if isStarting { return service.timerState.startingSec }
            if kind == .idle { return service.preferredDurationSec }
            if service.timerState.mode == .stopwatch { return service.timerState.elapsedSec }
            return service.timerState.remainingSec
        }()

        let subtitle: String = {
            if isBreak { return "Take a break" }
            if let activeTask { return activeTask.title }
            return kind == .idle ? "No active task" : "Pomodoro session"
        }()

        return Button {
            nav.selectDestination(.pomodoro)
        } label: {
            VStack(alignment: .leading, spacing: 5) {
                HStack(spacing: 6) {
                    BreathingDot(color: dotColor, breathing: isRunning)
                    Text(statusText)
                        .font(.system(size: 9.5, weight: .semibold))
                        .tracking(0.6)
                        .foregroundStyle(dotColor)
                    Spacer()
                    Text(isStarting ? "\(clockSec)s" : FocusTaskQueries.formattedClock(seconds: clockSec))
                        .font(.system(size: 12.5, weight: .bold, design: .monospaced))
                        .monospacedDigit()
                        .foregroundStyle(kind == .idle ? FocusTheme.textMuted : FocusTheme.text)
                }

                Text(subtitle)
                    .font(.system(size: 11.5, weight: .medium))
                    .foregroundStyle(kind == .idle ? FocusTheme.textMuted : FocusTheme.text)
                    .lineLimit(1)
                    .truncationMode(.middle)
            }
            .padding(10)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(
                RoundedRectangle(cornerRadius: 10, style: .continuous)
                    .fill(FocusTheme.contentCanvas.opacity(0.85))
            )
            .overlay(
                RoundedRectangle(cornerRadius: 10, style: .continuous)
                    .strokeBorder(contrast == .increased ? FocusTheme.outlineStrong : FocusTheme.outline, lineWidth: 1)
            )
        }
        .buttonStyle(.plain)
        .help("Open Pomodoro timer (⌘4)")
        .accessibilityLabel("Pomodoro timer: \(statusText), \(FocusTaskQueries.formattedClock(seconds: clockSec)), \(subtitle)")
    }

    private var bottomSyncRow: some View {
        let label = FocusSyncPresentation.detailedLabel(for: service)
        return Button {
            nav.selectDestination(.settings)
        } label: {
            HStack(spacing: 6) {
                Circle()
                    .fill(FocusSyncPresentation.color(for: service))
                    .frame(width: 6, height: 6)
                Text(label)
                    .font(.system(size: 10.5))
                    .foregroundStyle(FocusTheme.textMuted)
                    .lineLimit(1)
                    .truncationMode(.tail)
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 4)
            .padding(.vertical, 2)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .help(FocusSyncPresentation.helpText(for: service))
        .accessibilityLabel("Sync status: \(label). Open Settings.")
    }

    // MARK: - Collapsed icon rail (68 pt)

    private var collapsedContent: some View {
        VStack(spacing: 10) {
            collapseButton
                .padding(.top, 2)

            FocusMark(size: 24)
                .padding(.bottom, 2)

            Button {
                nav.triggerSearch()
            } label: {
                Image(systemName: "magnifyingglass")
                    .font(.system(size: 13, weight: .medium))
                    .foregroundStyle(FocusTheme.textMuted)
                    .frame(width: 40, height: 34)
                    .background(
                        RoundedRectangle(cornerRadius: 8, style: .continuous)
                            .fill(FocusTheme.contentCanvas.opacity(0.65))
                    )
                    .overlay(
                        RoundedRectangle(cornerRadius: 8, style: .continuous)
                            .strokeBorder(FocusTheme.outline, lineWidth: 1)
                    )
            }
            .buttonStyle(.plain)
            .help("Search tasks (⌘F)")
            .accessibilityLabel("Search tasks")

            VStack(spacing: 6) {
                ForEach(SidebarDestination.primaryCases) { item in
                    collapsedIconButton(item)
                }

                Rectangle()
                    .fill(FocusTheme.outline)
                    .frame(width: 24, height: 1)
                    .padding(.vertical, 2)

                collapsedIconButton(.completed, lowEmphasis: true)
            }
            .padding(.top, 4)

            Spacer(minLength: 0)

            collapsedBottomStatus
                .padding(.bottom, 12)
        }
        .frame(maxWidth: .infinity)
    }

    private func collapsedIconButton(_ item: SidebarDestination, lowEmphasis: Bool = false) -> some View {
        let isSelected = nav.destination == item
        let isHovered = hoveredDestination == item
        let count: Int? = {
            switch item {
            case .today: return todayCount
            case .inbox: return inboxCount
            case .completed: return completedCount
            case .calendar, .pomodoro, .settings: return nil
            }
        }()

        return Button {
            nav.selectDestination(item)
        } label: {
            ZStack(alignment: .topTrailing) {
                Image(systemName: isSelected ? item.activeSymbol : item.symbol)
                    .font(.system(size: lowEmphasis ? 13 : 14.5, weight: isSelected ? .semibold : .medium))
                    .foregroundStyle(isSelected ? FocusTheme.primary : FocusTheme.textMuted.opacity(lowEmphasis ? 0.8 : 1))
                    .frame(width: 40, height: lowEmphasis ? 32 : 36)
                    .background(
                        RoundedRectangle(cornerRadius: 8, style: .continuous)
                            .fill(isSelected
                                  ? FocusTheme.primaryContainer
                                  : (isHovered ? FocusTheme.surfaceSubtle.opacity(0.6) : Color.clear))
                    )

                if item == .pomodoro && service.timerState.kind != .idle {
                    BreathingDot(
                        color: service.timerState.phase == "break" ? FocusTheme.breakAccent : FocusTheme.primary,
                        breathing: service.timerState.kind == .running
                    )
                    .padding(5)
                }
            }
        }
        .buttonStyle(.plain)
        .onHover { hovering in
            hoveredDestination = hovering ? item : (hoveredDestination == item ? nil : hoveredDestination)
        }
        .help(item.shortcutHint.map { "\(item.title) (\($0))" } ?? item.title)
        .accessibilityLabel(rowAccessibilityLabel(item, count: count))
        .accessibilityAddTraits(isSelected ? .isSelected : [])
    }

    private var collapsedBottomStatus: some View {
        let kind = service.timerState.kind
        let clockSec = kind == .idle
            ? service.preferredDurationSec
            : (service.timerState.mode == .stopwatch ? service.timerState.elapsedSec : service.timerState.remainingSec)

        return VStack(spacing: 8) {
            Button {
                nav.selectDestination(.pomodoro)
            } label: {
                VStack(spacing: 3) {
                    BreathingDot(
                        color: kind == .running
                            ? (service.timerState.phase == "break" ? FocusTheme.breakAccent : FocusTheme.primary)
                            : (kind == .paused ? FocusTheme.pauseAccent : FocusTheme.textMuted),
                        breathing: kind == .running
                    )
                    Text(FocusTaskQueries.formattedClock(seconds: clockSec))
                        .font(.system(size: 9.5, weight: .semibold, design: .monospaced))
                        .monospacedDigit()
                        .foregroundStyle(kind == .idle ? FocusTheme.textMuted : FocusTheme.text)
                }
                .frame(width: 44, height: 36)
                .background(
                    RoundedRectangle(cornerRadius: 8, style: .continuous)
                        .fill(FocusTheme.contentCanvas.opacity(0.85))
                )
                .overlay(
                    RoundedRectangle(cornerRadius: 8, style: .continuous)
                        .strokeBorder(FocusTheme.outline, lineWidth: 1)
                )
            }
            .buttonStyle(.plain)
            .help("Pomodoro timer: \(FocusTaskQueries.formattedClock(seconds: clockSec)) (⌘4)")
            .accessibilityLabel("Pomodoro timer \(FocusTaskQueries.formattedClock(seconds: clockSec))")

            Button {
                nav.selectDestination(.settings)
            } label: {
                Circle()
                    .fill(FocusSyncPresentation.color(for: service))
                    .frame(width: 8, height: 8)
                    .frame(width: 28, height: 24)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .help(FocusSyncPresentation.helpText(for: service))
            .accessibilityLabel("Sync status: \(FocusSyncPresentation.shortLabel(for: service)). Open Settings.")
        }
    }

    // MARK: - Helpers

    private func setCollapsed(_ collapsed: Bool) {
        if reduceMotion {
            isCollapsed = collapsed
        } else {
            withAnimation(.easeInOut(duration: 0.16)) {
                isCollapsed = collapsed
            }
        }
    }

    private func rowAccessibilityLabel(_ item: SidebarDestination, count: Int?) -> String {
        if item == .pomodoro && service.timerState.kind != .idle {
            return "\(item.title), timer active"
        }
        if let count {
            return "\(item.title), \(count)"
        }
        return item.title
    }
}

extension Notification.Name {
    static let focusCoreToggleSidebar = Notification.Name("FocusCoreToggleSidebar")
}
