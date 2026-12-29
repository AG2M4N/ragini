import SwiftUI

/// Selectable pill: filters, connection mode.
struct Chip: View {
    let title: String
    let on: Bool
    let action: () -> Void

    init(_ title: String, on: Bool, action: @escaping () -> Void) {
        self.title = title
        self.on = on
        self.action = action
    }

    var body: some View {
        Button(action: action) {
            Text(title)
                .font(Theme.Fonts.sans(12, on ? .bold : .regular))
                .foregroundStyle(on ? Theme.Colors.onAccent : Theme.Colors.paper2)
                .lineLimit(1)
                .padding(.horizontal, 12)
                .frame(minHeight: 30)
                .background(on ? Theme.Colors.accent : Theme.Colors.cardAlt, in: Capsule())
                .overlay(Capsule().strokeBorder(on ? .clear : Theme.Colors.border2, lineWidth: 1))
                .contentShape(Capsule())
                .scaleEffect(on ? 1 : 0.97)
                .animation(Motion.standard, value: on)
        }
        .buttonStyle(.press)
        .sensoryFeedback(.selection, trigger: on) { _, now in now }
        .accessibilityAddTraits(on ? .isSelected : [])
    }
}
