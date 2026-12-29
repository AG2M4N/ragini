import SwiftUI

/// `ActionCard` with a solid colour block that holds a glyph:
/// "▮ 3 Reports needing review →".
struct AttentionCard: View {
    let glyph: String
    let color: Color
    let count: Int
    let title: String
    let sub: String
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: Theme.Spacing.md) {
                Text(glyph)
                    .font(.system(size: 22, weight: .bold))
                    .foregroundStyle(Theme.Colors.onAccent)
                    .frame(width: 48, height: 48)
                    .background(color, in: RoundedRectangle(cornerRadius: Theme.Radius.md, style: .continuous))
                    .accessibilityHidden(true)
                Text(indianNumber(count))
                    .font(Theme.Fonts.serif(30).monospacedDigit())
                    .tracking(-0.6)
                    .foregroundStyle(count > 0 ? Theme.Colors.accent : Theme.Colors.paper)
                    .rolls(count)
                    .lineLimit(1)
                    .fixedSize()
                    .frame(minWidth: 28, alignment: .leading)
                VStack(alignment: .leading, spacing: 2) {
                    Text(title)
                        .font(Theme.Fonts.sans(13.5)).foregroundStyle(Theme.Colors.paper)
                    Text(sub)
                        .font(Theme.Fonts.sans(11.5)).foregroundStyle(Theme.Colors.paperMute)
                        .rolls(sub)
                }
                .multilineTextAlignment(.leading)
                .fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: .infinity, alignment: .leading)
                Text("→")
                    .font(Theme.Fonts.sans(16)).foregroundStyle(Theme.Colors.accent)
                    .accessibilityHidden(true)
            }
            .padding(14)
        }
        .buttonStyle(PressedSurface())
    }

    /// Same feedback as `ActionCard`.
    private struct PressedSurface: ButtonStyle {
        func makeBody(configuration: Configuration) -> some View {
            configuration.label
                .surface(configuration.isPressed ? Theme.Colors.cardAlt : Theme.Colors.card,
                         border: configuration.isPressed ? Theme.Colors.border2 : Theme.Colors.border)
                .contentShape(Rectangle())
                .modifier(PressEffect(pressed: configuration.isPressed, scale: 0.985))
        }
    }
}
