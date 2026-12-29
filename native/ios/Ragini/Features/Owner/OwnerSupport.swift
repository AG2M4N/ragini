import SwiftUI

// Small pieces shared by the owner screens (and the Account tab).

/// The small buttons beside a title or inside a row: "+ New", "Revoke", "Restore".
struct OwnerCompactButtonStyle: ButtonStyle {
    enum Kind { case primary, danger, ghost }

    let kind: Kind
    var busy = false
    @Environment(\.isEnabled) private var isEnabled

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(Theme.Fonts.sans(12, kind == .ghost ? .regular : .semibold))
            .foregroundStyle(foreground)
            .lineLimit(1)
            .opacity(busy ? 0 : 1)
            .overlay { if busy { ProgressView().controlSize(.small).tint(foreground) } }
            .padding(.horizontal, 12)
            .padding(.vertical, 7)
            .surface(background, radius: Theme.Radius.sm, border: kind == .ghost ? Theme.Colors.border2 : .clear)
            .contentShape(Rectangle().inset(by: -6))
            .opacity(isEnabled || busy ? 1 : 0.4)
            .animation(Motion.standard, value: busy)
            .modifier(PressEffect(pressed: configuration.isPressed))
            .fixedSize()
    }

    private var foreground: Color {
        switch kind {
        case .primary: return Theme.Colors.onAccent
        case .danger: return Theme.Colors.bad
        case .ghost: return Theme.Colors.paper
        }
    }

    private var background: Color {
        switch kind {
        case .primary: return Theme.Colors.accent
        case .danger: return Theme.Colors.badSoft
        case .ghost: return Theme.Colors.cardAlt
        }
    }
}

extension ButtonStyle where Self == OwnerCompactButtonStyle {
    static func ownerCompact(_ kind: OwnerCompactButtonStyle.Kind, busy: Bool = false) -> OwnerCompactButtonStyle {
        OwnerCompactButtonStyle(kind: kind, busy: busy)
    }
}

/// Good news shown as an alert, such as "Backup completed."
struct OwnerNotice {
    let title: String
    let message: String
}

extension View {
    func ownerNoticeAlert(_ notice: Binding<OwnerNotice?>) -> some View {
        alert(notice.wrappedValue?.title ?? "", isPresented: notice.ownerIsPresent(),
              presenting: notice.wrappedValue) { _ in
            Button("OK", role: .cancel) {}
        } message: {
            Text($0.message)
        }
    }
}

extension Binding {
    /// True while there is a value; setting false clears it. For alerts about an item.
    func ownerIsPresent<Wrapped>() -> Binding<Bool> where Value == Wrapped? {
        Binding<Bool>(get: { wrappedValue != nil }, set: { if !$0 { wrappedValue = nil } })
    }
}

/// An agent PC counts as online for five minutes after it was last seen.
func ownerAgentIsOnline(_ lastSeen: String?) -> Bool {
    guard let lastSeen, let date = parseServerDate(lastSeen) else { return false }
    return Date().timeIntervalSince(date) < 5 * 60
}

/// "Online" / "Offline" badge.
struct OwnerOnlineBadge: View {
    let online: Bool

    var body: some View {
        if online { Badge("Online", tone: .good, dot: true) } else { Badge("Offline") }
    }
}
