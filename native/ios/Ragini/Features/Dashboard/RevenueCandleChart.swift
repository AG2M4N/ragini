import SwiftUI

/// Seven daily revenue bars; tap a bar, or step one day at a time with ‹ ›.
struct RevenueCandleChart: View {
    /// Days shown at once.
    static let window = 7

    let series: [RevenuePoint]
    /// Index of the first day shown.
    let start: Int
    let selected: Int
    let onSelect: (Int) -> Void

    var body: some View {
        let shown = Array(series.enumerated().dropFirst(start).prefix(Self.window))
        let highest = max(1, shown.map(\.element.revenue).max() ?? 1)

        HStack(spacing: 0) {
            arrow("‹", label: "Previous day", edge: .leading, step: -1, enabled: selected > 0)
            HStack(alignment: .bottom, spacing: 0) {
                ForEach(shown, id: \.element.id) { index, point in
                    candle(point, height: max(3, point.revenue / highest * 62), on: index == selected) {
                        onSelect(index)
                    }
                }
            }
            arrow("›", label: "Next day", edge: .trailing, step: 1, enabled: selected < series.count - 1)
        }
    }

    private func candle(_ point: RevenuePoint, height: CGFloat, on: Bool,
                        action: @escaping () -> Void) -> some View {
        Button(action: action) {
            VStack(spacing: 5) {
                RoundedRectangle(cornerRadius: 2)
                    .fill(Theme.Colors.accent)
                    .opacity(on ? 1 : 0.35)
                    .frame(width: 9, height: height)
                    .frame(height: 64, alignment: .bottom)
                Text(String(Int(point.date.suffix(2)) ?? 0))
                    .font(Theme.Fonts.sans(11, on ? .bold : .regular).monospacedDigit())
                    .foregroundStyle(on ? Theme.Colors.accent : Theme.Colors.paperMute)
            }
            .frame(maxWidth: .infinity)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(DashboardView.dayLabel(point.date))
        .accessibilityValue("₹" + indianNumber(point.revenue))
        .accessibilityAddTraits(on ? .isSelected : [])
    }

    /// 28 points wide in the layout; the touch area reaches 10 further outwards.
    private func arrow(_ glyph: String, label: String, edge: Edge.Set, step: Int, enabled: Bool) -> some View {
        Button { onSelect(selected + step) } label: {
            Text(glyph)
                .font(Theme.Fonts.sans(24, .semibold))
                .foregroundStyle(enabled ? Theme.Colors.accent : Theme.Colors.border2)
                .frame(width: 28, height: 64)
                .padding(edge, 10)
                .contentShape(Rectangle())
        }
        .buttonStyle(ArrowStyle())
        .disabled(!enabled)
        .padding(edge, -10)
        .accessibilityLabel(label)
    }

    /// Plain, without the system's extra dimming when disabled.
    private struct ArrowStyle: ButtonStyle {
        func makeBody(configuration: Configuration) -> some View {
            configuration.label.opacity(configuration.isPressed ? 0.6 : 1)
        }
    }
}
