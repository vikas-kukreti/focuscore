import SwiftUI

private struct CalendarDayKey: Hashable {
    let year: Int
    let month: Int
    let day: Int

    init(_ date: Date, calendar: Calendar) {
        let comps = calendar.dateComponents([.year, .month, .day], from: date)
        self.year = comps.year ?? 0
        self.month = comps.month ?? 0
        self.day = comps.day ?? 0
    }
}

private struct DayTaskCount {
    var open: Int = 0
    var done: Int = 0

    var total: Int { open + done }
}

/// Month calendar view + selected-day task list paired with the shared
/// trailing task detail inspector / narrow-window sheet.
struct CalendarView: View {
    @EnvironmentObject var service: FocusCoreService
    @EnvironmentObject var nav: AppNavigationState
    @Environment(\.colorSchemeContrast) private var contrast

    let onRequestDelete: (TaskModel) -> Void
    let onToast: (String) -> Void

    @State private var displayedMonth: Date = Date()
    @State private var hoveredDay: CalendarDayKey? = nil

    private var calendar: Calendar { Calendar.current }

    private var activeMonthStart: Date {
        Self.startOfMonth(for: displayedMonth, calendar: calendar)
    }

    private var selectedDate: Date {
        calendar.startOfDay(for: nav.selectedCalendarDate)
    }

    private var trimmedSearch: String {
        nav.searchText.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    private var selectedDayTasks: [TaskModel] {
        FocusTaskQueries.tasks(
            for: .calendar,
            searchText: nav.searchText,
            selectedCalendarDate: selectedDate,
            in: service
        )
    }

    private var subtaskCounts: [UUID: (done: Int, total: Int)] {
        FocusTaskQueries.subtaskCounts(from: service)
    }

    private var dayCounts: [CalendarDayKey: DayTaskCount] {
        let topLevel = FocusTaskQueries.filter(
            FocusTaskQueries.topLevelTasks(from: service),
            searchText: nav.searchText
        )
        var counts: [CalendarDayKey: DayTaskCount] = [:]
        for task in topLevel {
            guard let scheduled = task.scheduledDate else { continue }
            let key = CalendarDayKey(scheduled, calendar: calendar)
            var current = counts[key] ?? DayTaskCount()
            if task.status == "done" {
                current.done += 1
            } else {
                current.open += 1
            }
            counts[key] = current
        }
        return counts
    }

    private var startTarget: TaskModel? {
        if let active = FocusTaskQueries.activeTask(in: service), active.status != "done" {
            return active
        }
        if let selectedId = nav.selectedTaskId,
           let selected = selectedDayTasks.first(where: { $0.id == selectedId && $0.status != "done" }) {
            return selected
        }
        if let dayOpen = selectedDayTasks.first(where: { $0.status != "done" }) {
            return dayOpen
        }
        return FocusTaskQueries.todayOpenTasks(from: service).first
            ?? FocusTaskQueries.inboxOpenTasks(from: service).first
    }

    private var selectedDayShortLabel: String {
        selectedDate.formatted(.dateTime.weekday(.abbreviated).month(.abbreviated).day())
    }

    private var selectedDayHeaderLabel: String {
        selectedDate.formatted(.dateTime.weekday(.wide).month(.abbreviated).day().year())
    }

    private var selectedDayCountSummary: String {
        let openCount = selectedDayTasks.filter { $0.status != "done" }.count
        let doneCount = selectedDayTasks.filter { $0.status == "done" }.count
        var parts: [String] = []
        if openCount > 0 { parts.append("\(openCount) open") }
        if doneCount > 0 { parts.append("\(doneCount) completed") }
        let base = parts.isEmpty ? "No tasks" : parts.joined(separator: " · ")
        return trimmedSearch.isEmpty ? base : "\(base) · matching “\(trimmedSearch)”"
    }

    var body: some View {
        TaskInspectorSplitView(onRequestDelete: onRequestDelete, onToast: onToast) { canShowTrailingInspector in
            calendarColumn(canShowTrailingInspector: canShowTrailingInspector)
        }
        .onAppear {
            displayedMonth = Self.startOfMonth(for: nav.selectedCalendarDate, calendar: calendar)
            if nav.pendingQuickAddFocus {
                nav.pendingQuickAddFocus = false
                Swift.Task { @MainActor in
                    nav.focusQuickAddToken &+= 1
                }
            }
        }
        .onChange(of: nav.selectedCalendarDate) { nextDate in
            let nextMonth = Self.startOfMonth(for: nextDate, calendar: calendar)
            if !calendar.isDate(nextMonth, equalTo: activeMonthStart, toGranularity: .month) {
                displayedMonth = nextMonth
            }
        }
    }

    private func calendarColumn(canShowTrailingInspector: Bool) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            topHeader
                .padding(.horizontal, 28)
                .padding(.top, 20)
                .padding(.bottom, 16)

            Rectangle()
                .fill(FocusTheme.outline)
                .frame(height: 1)

            ScrollViewReader { proxy in
                ScrollView {
                    VStack(alignment: .leading, spacing: 16) {
                        monthCard

                        selectedDayHeader

                        QuickAddBar(
                            placeholder: "Add a task for \(selectedDayShortLabel)…",
                            scheduleTarget: .date(selectedDate),
                            showsScheduleChips: true,
                            focusTrigger: nav.focusQuickAddToken,
                            onFocusedChange: { nav.isQuickAddFocused = $0 },
                            onTaskAdded: { createdId in
                                nav.selectedTaskId = createdId
                            }
                        )
                        .id("calendar-quick-add")

                        if selectedDayTasks.isEmpty {
                            emptyDayCard
                        } else {
                            TaskListCard(
                                tasks: selectedDayTasks,
                                subtaskCounts: subtaskCounts,
                                canShowTrailingInspector: canShowTrailingInspector,
                                showOverdueDate: false,
                                onRequestDelete: onRequestDelete,
                                onToast: onToast
                            )
                        }
                    }
                    .frame(maxWidth: 840)
                    .padding(.horizontal, 28)
                    .padding(.vertical, 20)
                    .frame(maxWidth: .infinity)
                }
                .scrollIndicators(.never)
                .onChange(of: nav.focusQuickAddToken) { _ in
                    nav.pendingQuickAddFocus = false
                    proxy.scrollTo("calendar-quick-add", anchor: .center)
                }
            }
        }
    }

    private var topHeader: some View {
        HStack(alignment: .center, spacing: 12) {
            VStack(alignment: .leading, spacing: 2) {
                Text("Calendar")
                    .font(.system(size: 23, weight: .bold))
                    .foregroundStyle(FocusTheme.text)
                Text(activeMonthStart.formatted(.dateTime.year().month(.wide)))
                    .font(.system(size: 11.5))
                    .foregroundStyle(FocusTheme.textMuted)
            }

            Spacer(minLength: 10)

            CompactTimerChip(startTarget: startTarget) {
                nav.selectDestination(.pomodoro)
            }

            Button {
                nav.triggerNewTask()
            } label: {
                Label("New Task", systemImage: "plus")
            }
            .buttonStyle(.borderedProminent)
            .controlSize(.regular)
            .help("Add a task for \(selectedDayShortLabel) (⌘N)")
        }
    }

    private var monthCard: some View {
        let monthStart = activeMonthStart
        let weekdays = orderedWeekdaySymbols(calendar: calendar)
        let gridDates = monthGridDates(for: monthStart, calendar: calendar)
        let columns = Array(repeating: GridItem(.flexible(), spacing: 4), count: 7)

        return VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 8) {
                Text(monthStart.formatted(.dateTime.year().month(.wide)))
                    .font(.system(size: 14.5, weight: .semibold))
                    .foregroundStyle(FocusTheme.text)

                Spacer()

                HStack(spacing: 4) {
                    Button {
                        shiftMonth(by: -1)
                    } label: {
                        Image(systemName: "chevron.left")
                            .font(.system(size: 11, weight: .semibold))
                            .frame(width: 24, height: 22)
                    }
                    .buttonStyle(.bordered)
                    .help("Previous month")
                    .accessibilityLabel("Previous month")

                    Button("Today") {
                        jumpToToday()
                    }
                    .buttonStyle(.bordered)
                    .help("Jump to today")

                    Button {
                        shiftMonth(by: 1)
                    } label: {
                        Image(systemName: "chevron.right")
                            .font(.system(size: 11, weight: .semibold))
                            .frame(width: 24, height: 22)
                    }
                    .buttonStyle(.bordered)
                    .help("Next month")
                    .accessibilityLabel("Next month")
                }
                .controlSize(.small)
            }

            LazyVGrid(columns: columns, spacing: 4) {
                ForEach(Array(weekdays.enumerated()), id: \.offset) { _, symbol in
                    Text(symbol.uppercased())
                        .font(.system(size: 10, weight: .semibold))
                        .tracking(0.5)
                        .foregroundStyle(FocusTheme.textMuted)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 4)
                }

                ForEach(gridDates, id: \.self) { cellDate in
                    dayCell(for: cellDate)
                }
            }
        }
        .padding(14)
        .focusCard()
    }

    private func dayCell(for cellDate: Date) -> some View {
        let key = CalendarDayKey(cellDate, calendar: calendar)
        let isInMonth = calendar.isDate(cellDate, equalTo: activeMonthStart, toGranularity: .month)
        let isToday = calendar.isDateInToday(cellDate)
        let isSelected = calendar.isDate(cellDate, inSameDayAs: selectedDate)
        let isHovered = hoveredDay == key
        let counts = dayCounts[key] ?? DayTaskCount()
        let dayNumber = calendar.component(.day, from: cellDate)
        let shape = RoundedRectangle(cornerRadius: 8, style: .continuous)

        return Button {
            selectDay(cellDate)
        } label: {
            VStack(spacing: 4) {
                Text("\(dayNumber)")
                    .font(.system(size: 12, weight: (isToday || isSelected) ? .semibold : .medium, design: .monospaced))
                    .monospacedDigit()
                    .foregroundStyle(
                        isToday
                            ? FocusTheme.onPrimary
                            : (isInMonth
                               ? (isSelected ? FocusTheme.onPrimaryContainer : FocusTheme.text)
                               : FocusTheme.textMuted.opacity(0.42))
                    )
                    .frame(width: 22, height: 22)
                    .background(
                        Circle()
                            .fill(isToday ? FocusTheme.primary : Color.clear)
                    )

                dayIndicator(counts: counts, isInMonth: isInMonth)
                    .frame(height: 10)
            }
            .padding(.vertical, 5)
            .frame(maxWidth: .infinity)
            .frame(height: 46)
            .background(
                shape.fill(
                    isSelected
                        ? FocusTheme.primaryContainer
                        : (isHovered ? FocusTheme.surfaceSubtle.opacity(0.6) : Color.clear)
                )
            )
            .overlay(
                shape.strokeBorder(
                    isSelected
                        ? FocusTheme.primary
                        : (isToday
                           ? (contrast == .increased ? FocusTheme.outlineStrong : FocusTheme.outline)
                           : Color.clear),
                    lineWidth: isSelected ? 1.2 : 1
                )
            )
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .onHover { hovering in
            hoveredDay = hovering ? key : (hoveredDay == key ? nil : hoveredDay)
        }
        .accessibilityLabel(dayAccessibilityLabel(cellDate, isToday: isToday, counts: counts))
        .accessibilityAddTraits(isSelected ? .isSelected : [])
    }

    @ViewBuilder
    private func dayIndicator(counts: DayTaskCount, isInMonth: Bool) -> some View {
        if counts.total > 0 {
            let openDots = min(counts.open, 3)
            let doneDots = min(counts.done, max(0, 3 - openDots))
            HStack(spacing: 3) {
                ForEach(0..<openDots, id: \.self) { _ in
                    Circle()
                        .fill(FocusTheme.primary.opacity(isInMonth ? 0.95 : 0.45))
                        .frame(width: 4.5, height: 4.5)
                }
                ForEach(0..<doneDots, id: \.self) { _ in
                    Circle()
                        .fill(FocusTheme.textMuted.opacity(isInMonth ? 0.5 : 0.28))
                        .frame(width: 4.5, height: 4.5)
                }
                if counts.total > 3 {
                    Text("\(counts.total)")
                        .font(.system(size: 8.5, weight: .semibold, design: .monospaced))
                        .monospacedDigit()
                        .foregroundStyle(FocusTheme.textMuted.opacity(isInMonth ? 0.9 : 0.45))
                }
            }
        }
    }

    private var selectedDayHeader: some View {
        HStack(alignment: .center, spacing: 8) {
            Text(selectedDayHeaderLabel)
                .font(.system(size: 14, weight: .semibold))
                .foregroundStyle(FocusTheme.text)

            if calendar.isDateInToday(selectedDate) {
                Text("Today")
                    .font(.system(size: 10, weight: .semibold))
                    .foregroundStyle(FocusTheme.primary)
                    .padding(.horizontal, 6)
                    .padding(.vertical, 2)
                    .background(
                        Capsule()
                            .fill(FocusTheme.primaryContainer)
                    )
            }

            Spacer(minLength: 8)

            Text(selectedDayCountSummary)
                .font(.system(size: 11.5))
                .foregroundStyle(FocusTheme.textMuted)
                .monospacedDigit()

            if !trimmedSearch.isEmpty {
                Button("Clear search") {
                    nav.searchText = ""
                }
                .buttonStyle(.plain)
                .font(.system(size: 11, weight: .medium))
                .foregroundStyle(FocusTheme.primary)
            }
        }
    }

    private var emptyDayCard: some View {
        VStack(spacing: 8) {
            Image(systemName: trimmedSearch.isEmpty ? "calendar" : "magnifyingglass")
                .font(.system(size: 20, weight: .regular))
                .foregroundStyle(FocusTheme.textMuted.opacity(0.75))

            if !trimmedSearch.isEmpty {
                let otherScheduledMatch = FocusTaskQueries.filter(
                    FocusTaskQueries.topLevelTasks(from: service),
                    searchText: trimmedSearch
                ).first { task in
                    guard let scheduled = task.scheduledDate else { return false }
                    return !calendar.isDate(scheduled, inSameDayAs: selectedDate)
                }
                let inboxMatches = FocusTaskQueries.tasks(for: .inbox, searchText: trimmedSearch, in: service)

                Text("No matching tasks")
                    .font(.system(size: 13.5, weight: .semibold))
                    .foregroundStyle(FocusTheme.text)
                Text("No tasks on \(selectedDayShortLabel) match “\(trimmedSearch)”.")
                    .font(.system(size: 12))
                    .foregroundStyle(FocusTheme.textMuted)
                HStack(spacing: 8) {
                    Button("Clear search") {
                        nav.searchText = ""
                    }
                    .buttonStyle(.bordered)
                    .controlSize(.small)

                    if let otherDate = otherScheduledMatch?.scheduledDate {
                        Button("Jump to \(otherDate.formatted(.dateTime.month(.abbreviated).day()))") {
                            selectDay(otherDate)
                        }
                        .buttonStyle(.borderedProminent)
                        .controlSize(.small)
                    }

                    if !inboxMatches.isEmpty {
                        Button("Check Inbox (\(inboxMatches.count))") {
                            nav.selectDestination(.inbox)
                        }
                        .buttonStyle(.bordered)
                        .controlSize(.small)
                    }
                }
                .padding(.top, 2)
            } else {
                Text("No tasks for \(selectedDayShortLabel)")
                    .font(.system(size: 13.5, weight: .semibold))
                    .foregroundStyle(FocusTheme.text)
                Text("Type above to schedule a task on this day.")
                    .font(.system(size: 12))
                    .foregroundStyle(FocusTheme.textMuted)
            }
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 28)
        .padding(.horizontal, 20)
        .focusCard()
    }

    // MARK: - Calendar math (macOS 13 compatible)

    nonisolated private static func startOfMonth(for date: Date, calendar: Calendar = .current) -> Date {
        let comps = calendar.dateComponents([.year, .month], from: date)
        return calendar.date(from: comps) ?? calendar.startOfDay(for: date)
    }

    private func orderedWeekdaySymbols(calendar: Calendar) -> [String] {
        let symbols = calendar.shortWeekdaySymbols
        guard symbols.count == 7 else { return symbols }
        let firstIndex = max(0, min(6, calendar.firstWeekday - 1))
        return Array(symbols[firstIndex...] + symbols[..<firstIndex])
    }

    private func monthGridDates(for monthStart: Date, calendar: Calendar) -> [Date] {
        let firstWeekday = calendar.firstWeekday
        let monthStartWeekday = calendar.component(.weekday, from: monthStart)
        let leadingDays = (monthStartWeekday - firstWeekday + 7) % 7
        let daysInMonth = calendar.range(of: .day, in: .month, for: monthStart)?.count ?? 30
        let totalCells = ((leadingDays + daysInMonth + 6) / 7) * 7
        guard let gridStart = calendar.date(byAdding: .day, value: -leadingDays, to: monthStart) else {
            return []
        }
        return (0..<totalCells).compactMap { offset in
            calendar.date(byAdding: .day, value: offset, to: gridStart)
        }
    }

    private func shiftMonth(by delta: Int) {
        guard let next = calendar.date(byAdding: .month, value: delta, to: activeMonthStart) else { return }
        displayedMonth = Self.startOfMonth(for: next, calendar: calendar)
    }

    private func jumpToToday() {
        let today = calendar.startOfDay(for: Date())
        displayedMonth = Self.startOfMonth(for: today, calendar: calendar)
        nav.selectedCalendarDate = today
    }

    private func selectDay(_ day: Date) {
        let normalized = calendar.startOfDay(for: day)
        nav.selectedCalendarDate = normalized
        if !calendar.isDate(normalized, equalTo: activeMonthStart, toGranularity: .month) {
            displayedMonth = Self.startOfMonth(for: normalized, calendar: calendar)
        }
    }

    private func dayAccessibilityLabel(_ date: Date, isToday: Bool, counts: DayTaskCount) -> String {
        let formatted = date.formatted(date: .complete, time: .omitted)
        let todayPrefix = isToday ? "Today, " : ""
        if counts.total == 0 {
            return "\(todayPrefix)\(formatted), no tasks"
        }
        var parts: [String] = []
        if counts.open > 0 { parts.append("\(counts.open) open") }
        if counts.done > 0 { parts.append("\(counts.done) completed") }
        return "\(todayPrefix)\(formatted), \(parts.joined(separator: ", "))"
    }
}
