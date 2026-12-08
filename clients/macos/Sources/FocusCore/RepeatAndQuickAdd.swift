import SwiftUI

/// Compact repeat chip used by inline quick add. Tapping cycles through rules
/// one-handedly; right-click opens the full menu.
struct RepeatChip: View {
    @Binding var selected: String

    static let options = ["none", "daily", "weekdays", "weekly", "monthly"]

    static func label(for rule: String) -> String {
        switch rule {
        case "daily": return "\u{21BB} Daily"
        case "weekdays": return "\u{21BB} Weekdays"
        case "weekly": return "\u{21BB} Weekly"
        case "monthly": return "\u{21BB} Monthly"
        default: return ""
        }
    }

    static func compactLabel(for rule: String) -> String {
        rule == "none" ? "Once" : String(label(for: rule).dropFirst(2))
    }

    static func advanceLabel(_ nextDate: Date?) -> String {
        guard let nextDate else { return "Advanced to Tomorrow" }
        if Calendar.current.isDateInTomorrow(nextDate) {
            return "Advanced to Tomorrow"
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
    var focusTrigger: Int = 0
    var focusOnAppear: Bool = false
    var clearOnEscape: Bool = false
    var onFocusedChange: ((Bool) -> Void)? = nil
    var onTaskAdded: ((UUID) -> Void)? = nil

    @State private var title: String = ""
    @State private var repeatRule: String = "none"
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

    private func addTask() {
        let cleaned = trimmedTitle
        guard !cleaned.isEmpty else { return }
        guard let createdId = service.quickAdd(
            title: cleaned,
            repeatRule: repeatRule,
            scheduledDate: scheduleTarget.scheduledDate
        ) else {
            return
        }
        title = ""
        repeatRule = "none"
        onTaskAdded?(createdId)
    }
}
