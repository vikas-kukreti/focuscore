import SwiftUI

/// Shared formatting and parsing helpers for task start times, durations,
/// reminder offsets, snoozes, and ISO weekdays (1=Mon … 7=Sun).
enum TaskScheduleFormat {
    static let defaultReminderTimeMin = 9 * 60

    static let reminderOffsetOptions: [(minutes: Int, label: String)] = [
        (0, "On the day"),
        (1440, "1 day early"),
        (2880, "2 days early"),
        (4320, "3 days early"),
        (10080, "1 week early")
    ]

    static let durationPresets: [Int] = [15, 25, 45, 60, 90, 120]

    static let isoWeekdays: [(id: Int, short: String)] = [
        (1, "Mon"),
        (2, "Tue"),
        (3, "Wed"),
        (4, "Thu"),
        (5, "Fri"),
        (6, "Sat"),
        (7, "Sun")
    ]

    static func timeString(minutes: Int) -> String {
        let clamped = max(0, min(1439, minutes))
        return String(format: "%02d:%02d", clamped / 60, clamped % 60)
    }

    static func durationString(minutes: Int) -> String {
        "\(max(1, minutes))m"
    }

    static func timeAndDuration(for task: TaskModel) -> String? {
        var parts: [String] = []
        if let timeMin = task.scheduledTimeMin, timeMin >= 0 {
            parts.append(timeString(minutes: timeMin))
        }
        if let durMin = task.durationMin, durMin > 0 {
            parts.append(durationString(minutes: durMin))
        }
        return parts.isEmpty ? nil : parts.joined(separator: " · ")
    }

    static func reminderOffsetLabel(_ offsetMin: Int) -> String {
        switch offsetMin {
        case 0: return "On the day"
        case 1440: return "1 day early"
        case 2880: return "2 days early"
        case 4320: return "3 days early"
        case 10080: return "1 week early"
        default:
            if offsetMin > 0 && offsetMin % 1440 == 0 {
                let days = offsetMin / 1440
                return days == 1 ? "1 day early" : "\(days) days early"
            }
            return "\(max(0, offsetMin))m early"
        }
    }

    static func reminderOffsetShortLabel(_ offsetMin: Int) -> String {
        switch offsetMin {
        case 0: return "On day"
        case 1440: return "1d early"
        case 2880: return "2d early"
        case 4320: return "3d early"
        case 10080: return "1w early"
        default:
            if offsetMin > 0 && offsetMin % 1440 == 0 {
                return "\(offsetMin / 1440)d early"
            }
            return "\(max(0, offsetMin))m early"
        }
    }

    static func dateFromMinutes(_ minutes: Int, on day: Date = Date(), calendar: Calendar = .current) -> Date {
        let clamped = max(0, min(1439, minutes))
        var comps = calendar.dateComponents([.year, .month, .day], from: day)
        comps.hour = clamped / 60
        comps.minute = clamped % 60
        comps.second = 0
        return calendar.date(from: comps) ?? day
    }

    static func minutesFromDate(_ date: Date, calendar: Calendar = .current) -> Int {
        let comps = calendar.dateComponents([.hour, .minute], from: date)
        let hour = comps.hour ?? 0
        let minute = comps.minute ?? 0
        return max(0, min(1439, hour * 60 + minute))
    }

    static func parseWeekdays(_ csv: String) -> Set<Int> {
        let parsed = csv
            .split(separator: ",")
            .compactMap { Int($0.trimmingCharacters(in: .whitespacesAndNewlines)) }
            .filter { (1...7).contains($0) }
        return Set(parsed)
    }

    static func serializeWeekdays(_ weekdays: Set<Int>) -> String {
        weekdays
            .filter { (1...7).contains($0) }
            .sorted()
            .map(String.init)
            .joined(separator: ",")
    }

    static func weekdayShortName(_ isoWeekday: Int) -> String {
        isoWeekdays.first(where: { $0.id == isoWeekday })?.short ?? ""
    }

    static func isReminderActive(for task: TaskModel) -> Bool {
        task.reminderEnabled && task.reminderTimeMin != nil && task.scheduledDate != nil
    }

    static func activeSnoozeDate(for task: TaskModel, now: Date = Date()) -> Date? {
        guard let ms = task.snoozedUntilMs,
              Double(ms) / 1000.0 > now.timeIntervalSince1970 else {
            return nil
        }
        return Date(timeIntervalSince1970: Double(ms) / 1000.0)
    }

    static func snoozeDisplayLabel(_ date: Date, now: Date = Date(), calendar: Calendar = .current) -> String {
        if calendar.isDate(date, inSameDayAs: now) {
            return date.formatted(date: .omitted, time: .shortened)
        }
        return date.formatted(.dateTime.month(.abbreviated).day().hour().minute())
    }
}

/// Compact repeat chip used by inline quick add. Tapping cycles through rules
/// one-handedly; right-click opens the full menu.
struct RepeatChip: View {
    @Binding var selected: String

    static let options = ["none", "daily", "weekdays", "weekly", "monthly", "yearly"]

    static func label(for rule: String) -> String {
        switch rule {
        case "daily": return "\u{21BB} Daily"
        case "weekdays": return "\u{21BB} Weekdays"
        case "weekly": return "\u{21BB} Weekly"
        case "monthly": return "\u{21BB} Monthly"
        case "yearly": return "\u{21BB} Yearly"
        case "custom": return "\u{21BB} Custom"
        default: return ""
        }
    }

    static func label(for task: TaskModel) -> String {
        if task.repeatRule == "custom" {
            return "\u{21BB} \(customSummary(interval: task.repeatInterval, unit: task.repeatUnit, weekdays: task.repeatWeekdays))"
        }
        return label(for: task.repeatRule)
    }

    static func compactLabel(for rule: String) -> String {
        rule == "none" ? "Once" : String(label(for: rule).dropFirst(2))
    }

    static func inspectorLabel(for task: TaskModel) -> String {
        switch task.repeatRule {
        case "daily": return "Daily"
        case "weekly": return "Weekly"
        case "monthly": return "Monthly"
        case "yearly": return "Yearly"
        case "weekdays": return "Every Weekday"
        case "custom":
            return customSummary(
                interval: task.repeatInterval,
                unit: task.repeatUnit,
                weekdays: task.repeatWeekdays
            )
        default: return "None"
        }
    }

    static func customSummary(interval: Int, unit: String, weekdays: String) -> String {
        let clamped = max(1, min(99, interval))
        let normalizedUnit: String
        switch unit {
        case "day", "week", "month", "year": normalizedUnit = unit
        default: normalizedUnit = "day"
        }

        if normalizedUnit == "week" {
            let parsed = TaskScheduleFormat.parseWeekdays(weekdays)
            if !parsed.isEmpty {
                let dayNames = parsed.sorted().map(TaskScheduleFormat.weekdayShortName).joined(separator: ", ")
                return clamped == 1 ? "Weekly (\(dayNames))" : "Every \(clamped)w (\(dayNames))"
            }
        }

        if clamped == 1 {
            return "Every \(normalizedUnit)"
        }
        return "Every \(clamped) \(normalizedUnit)s"
    }

    static func advanceLabel(_ nextDate: Date?) -> String {
        guard let nextDate else { return "Advanced to Tomorrow" }
        if Calendar.current.isDateInTomorrow(nextDate) {
            return "Advanced to Tomorrow"
        }
        if !Calendar.current.isDate(nextDate, equalTo: Date(), toGranularity: .year) {
            let formatted = nextDate.formatted(.dateTime.month(.abbreviated).day().year())
            return "Advanced to \(formatted)"
        }
        let formatted = nextDate.formatted(.dateTime.weekday(.abbreviated).month(.abbreviated).day())
        return "Advanced to \(formatted)"
    }

    var body: some View {
        Button {
            let idx = Self.options.firstIndex(of: selected) ?? 0
            selected = Self.options[(idx + 1) % Self.options.count]
        } label: {
            HStack(spacing: 3) {
                Image(systemName: "repeat")
                    .font(.system(size: 9, weight: .medium))
                Text(Self.compactLabel(for: selected))
                    .font(.system(size: 10, weight: .medium))
            }
            .foregroundStyle(selected == "none" ? FocusTheme.textMuted : FocusTheme.onPrimaryContainer)
            .padding(.horizontal, 7)
            .padding(.vertical, 3.5)
            .background(
                RoundedRectangle(cornerRadius: 5, style: .continuous)
                    .fill(selected == "none" ? FocusTheme.surfaceSubtle : FocusTheme.primaryContainer)
            )
        }
        .buttonStyle(.plain)
        .contextMenu {
            ForEach(Self.options, id: \.self) { rule in
                Button {
                    selected = rule
                } label: {
                    Text(rule == "none" ? "No repeat" : Self.compactLabel(for: rule))
                }
            }
        }
        .accessibilityLabel("Repeat rule: \(Self.compactLabel(for: selected)). Click to cycle.")
        .help("Repeat: \(Self.compactLabel(for: selected)). Click to cycle.")
    }
}

/// Scheduling destination for `QuickAddBar`.
enum QuickAddTarget: Equatable, Sendable {
    case today
    case inbox
    case date(Date)

    var scheduledDate: Date? {
        switch self {
        case .today: return Date()
        case .inbox: return nil
        case .date(let date): return date
        }
    }
}

/// Shared one-line quick-add field with repeat cycling chip and Enter submission.
struct QuickAddBar: View {
    @EnvironmentObject var service: FocusCoreService

    var placeholder: String = "What do you want to focus on?"
    var scheduleTarget: QuickAddTarget = .today
    var showsScheduleChips: Bool = false
    var focusTrigger: Int = 0
    var focusOnAppear: Bool = false
    var clearOnEscape: Bool = false
    var onFocusedChange: ((Bool) -> Void)? = nil
    var onTaskAdded: ((UUID) -> Void)? = nil

    @State private var title: String = ""
    @State private var repeatRule: String = "none"
    @State private var selectedTimeMin: Int? = nil
    @State private var selectedDurationMin: Int? = nil
    @State private var selectedReminderOffsetMin: Int? = nil
    @FocusState private var fieldFocused: Bool

    private var trimmedTitle: String {
        title.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    var body: some View {
        HStack(spacing: 6) {
            Image(systemName: "plus")
                .font(.system(size: 10.5, weight: .semibold))
                .foregroundStyle(FocusTheme.primary)

            TextField(placeholder, text: $title)
                .textFieldStyle(.plain)
                .font(.system(size: 12.5))
                .foregroundStyle(FocusTheme.text)
                .focused($fieldFocused)
                .onSubmit { addTask() }
                .onExitCommand {
                    if clearOnEscape && !title.isEmpty {
                        title = ""
                    } else {
                        fieldFocused = false
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)

            if showsScheduleChips {
                timeChip
                durationChip
                if scheduleTarget.scheduledDate != nil {
                    reminderChip
                }
            }

            RepeatChip(selected: $repeatRule)

            if !trimmedTitle.isEmpty {
                Button("Add") { addTask() }
                    .buttonStyle(.borderedProminent)
                    .controlSize(.small)
            }
        }
        .padding(.leading, 10)
        .padding(.trailing, 6)
        .padding(.vertical, 6)
        .focusCard(cornerRadius: 8)
        .onAppear {
            if focusOnAppear {
                Swift.Task { @MainActor in
                    fieldFocused = true
                }
            }
        }
        .onChange(of: focusTrigger) { _ in
            Swift.Task { @MainActor in
                fieldFocused = true
            }
        }
        .onChange(of: fieldFocused) { focused in
            onFocusedChange?(focused)
        }
    }

    private var timeChip: some View {
        Menu {
            Button("No time") { selectedTimeMin = nil }
            Divider()
            ForEach([8, 9, 10, 12, 14, 16, 18, 20], id: \.self) { hour in
                let mins = hour * 60
                Button(TaskScheduleFormat.timeString(minutes: mins)) {
                    selectedTimeMin = mins
                }
            }
        } label: {
            HStack(spacing: 3) {
                Image(systemName: "clock")
                    .font(.system(size: 9, weight: .medium))
                if let timeMin = selectedTimeMin {
                    Text(TaskScheduleFormat.timeString(minutes: timeMin))
                        .font(.system(size: 10, weight: .medium))
                        .monospacedDigit()
                }
            }
            .foregroundStyle(selectedTimeMin == nil ? FocusTheme.textMuted : FocusTheme.onPrimaryContainer)
            .padding(.horizontal, 6)
            .padding(.vertical, 3.5)
            .background(
                RoundedRectangle(cornerRadius: 5, style: .continuous)
                    .fill(selectedTimeMin == nil ? FocusTheme.surfaceSubtle : FocusTheme.primaryContainer)
            )
        }
        .menuStyle(.borderlessButton)
        .menuIndicator(.hidden)
        .fixedSize()
        .help("Start time")
        .accessibilityLabel("Start time")
    }

    private var durationChip: some View {
        Menu {
            Button("No duration") { selectedDurationMin = nil }
            Divider()
            ForEach(TaskScheduleFormat.durationPresets, id: \.self) { mins in
                Button("\(mins)m") {
                    selectedDurationMin = mins
                }
            }
        } label: {
            HStack(spacing: 3) {
                Image(systemName: "hourglass")
                    .font(.system(size: 9, weight: .medium))
                if let durMin = selectedDurationMin {
                    Text("\(durMin)m")
                        .font(.system(size: 10, weight: .medium))
                        .monospacedDigit()
                }
            }
            .foregroundStyle(selectedDurationMin == nil ? FocusTheme.textMuted : FocusTheme.onPrimaryContainer)
            .padding(.horizontal, 6)
            .padding(.vertical, 3.5)
            .background(
                RoundedRectangle(cornerRadius: 5, style: .continuous)
                    .fill(selectedDurationMin == nil ? FocusTheme.surfaceSubtle : FocusTheme.primaryContainer)
            )
        }
        .menuStyle(.borderlessButton)
        .menuIndicator(.hidden)
        .fixedSize()
        .help("Planned duration")
        .accessibilityLabel("Planned duration")
    }

    private var reminderChip: some View {
        Menu {
            Button("No reminder") { selectedReminderOffsetMin = nil }
            Divider()
            ForEach(TaskScheduleFormat.reminderOffsetOptions, id: \.minutes) { option in
                Button("\(option.label) (09:00)") {
                    selectedReminderOffsetMin = option.minutes
                }
            }
        } label: {
            HStack(spacing: 3) {
                Image(systemName: selectedReminderOffsetMin == nil ? "bell" : "bell.fill")
                    .font(.system(size: 9, weight: .medium))
                if let offset = selectedReminderOffsetMin {
                    Text(TaskScheduleFormat.reminderOffsetShortLabel(offset))
                        .font(.system(size: 10, weight: .medium))
                }
            }
            .foregroundStyle(selectedReminderOffsetMin == nil ? FocusTheme.textMuted : FocusTheme.onPrimaryContainer)
            .padding(.horizontal, 6)
            .padding(.vertical, 3.5)
            .background(
                RoundedRectangle(cornerRadius: 5, style: .continuous)
                    .fill(selectedReminderOffsetMin == nil ? FocusTheme.surfaceSubtle : FocusTheme.primaryContainer)
            )
        }
        .menuStyle(.borderlessButton)
        .menuIndicator(.hidden)
        .fixedSize()
        .help("Reminder")
        .accessibilityLabel("Reminder")
    }

    private func addTask() {
        let cleaned = trimmedTitle
        guard !cleaned.isEmpty else { return }
        let targetDate = scheduleTarget.scheduledDate
        let timeMin = selectedTimeMin
        let durationMin = selectedDurationMin
        let reminderOffset = selectedReminderOffsetMin
        guard let createdId = service.quickAdd(
            title: cleaned,
            repeatRule: repeatRule,
            scheduledDate: targetDate
        ) else {
            return
        }
        if timeMin != nil || durationMin != nil || (reminderOffset != nil && targetDate != nil) {
            Swift.Task {
                if timeMin != nil || durationMin != nil {
                    await service.setTaskSchedule(
                        taskId: createdId,
                        scheduledDate: targetDate,
                        scheduledTimeMin: timeMin,
                        durationMin: durationMin
                    )
                }
                if let reminderOffset, targetDate != nil {
                    await service.setTaskReminder(
                        taskId: createdId,
                        enabled: true,
                        reminderTimeMin: TaskScheduleFormat.defaultReminderTimeMin,
                        reminderOffsetMin: reminderOffset
                    )
                }
            }
        }
        title = ""
        repeatRule = "none"
        selectedTimeMin = nil
        selectedDurationMin = nil
        selectedReminderOffsetMin = nil
        onTaskAdded?(createdId)
    }
}
