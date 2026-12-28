import SwiftUI

/// Filter pill.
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
                .font(Theme.Fonts.sans(12, on ? .semibold : .regular))
                .foregroundStyle(on ? Theme.Colors.accent2 : Theme.Colors.paper2)
                .lineLimit(1)
                .padding(.horizontal, 12)
                .frame(minHeight: 30)
                .background(on ? Theme.Colors.accentSoft : Theme.Colors.cardAlt, in: Capsule())
                .overlay(Capsule().strokeBorder(on ? .clear : Theme.Colors.border2, lineWidth: 1))
                .contentShape(Capsule())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(on ? .isSelected : [])
    }
}
