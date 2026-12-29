import SwiftUI

/// KPI tile — small label, serif figure, optional hint. Put two in an HStack.
struct StatTile: View {
    let label: String
    let value: String
    var hint: String?
    var tone: Tone = .neutral

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Text(label)
                .font(Theme.Fonts.sans(10.5))
                .tracking(1.1)
                .textCase(.uppercase)
                .foregroundStyle(Theme.Colors.paperMute)
            Text(value)
                .font(Theme.Fonts.serif(26))
                .tracking(-0.5)
                .foregroundStyle(tone.value)
                .lineLimit(1)
                .minimumScaleFactor(0.6)
                .rolls(value)
                .padding(.top, 6)
            if let hint {
                Text(hint)
                    .font(Theme.Fonts.sans(11))
                    .foregroundStyle(Theme.Colors.paperMute)
                    .padding(.top, 2)
                    .rolls(hint)
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .padding(Theme.Spacing.md)
        .surface()
        .accessibilityElement(children: .combine)
    }
}
