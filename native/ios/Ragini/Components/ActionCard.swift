import SwiftUI

/// Tappable row with a big count: "3 — Reports needing review →".
struct ActionCard: View {
    let count: Int
    let title: String
    var sub: String?
    /// Shows the count in the accent colour.
    var alert = false
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 14) {
                Text(indianNumber(count))
                    .font(Theme.Fonts.serif(30).monospacedDigit())
                    .tracking(-0.6)
                    .foregroundStyle(alert ? Theme.Colors.accent : Theme.Colors.paper)
                    .rolls(count)
                    .frame(minWidth: 48, alignment: .leading)
                VStack(alignment: .leading, spacing: 2) {
                    Text(title)
                        .font(Theme.Fonts.sans(13.5))
                        .foregroundStyle(Theme.Colors.paper)
                    if let sub, !sub.isEmpty {
                        Text(sub)
                            .font(Theme.Fonts.sans(11.5))
                            .foregroundStyle(Theme.Colors.paperMute)
                    }
                }
                .multilineTextAlignment(.leading)
                .frame(maxWidth: .infinity, alignment: .leading)
                Text("→")
                    .font(Theme.Fonts.sans(16))
                    .foregroundStyle(Theme.Colors.paperMute)
                    .accessibilityHidden(true)
            }
            .padding(14)
        }
        .buttonStyle(SurfaceButtonStyle())
    }

    private struct SurfaceButtonStyle: ButtonStyle {
        func makeBody(configuration: Configuration) -> some View {
            configuration.label
                .surface(configuration.isPressed ? Theme.Colors.cardAlt : Theme.Colors.card,
                         border: configuration.isPressed ? Theme.Colors.border2 : Theme.Colors.border)
                .contentShape(Rectangle())
                .modifier(PressEffect(pressed: configuration.isPressed, scale: 0.985))
        }
    }
}
