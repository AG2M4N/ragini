import SwiftUI

/// Collection rate as a ring, with the amounts behind it. nil = not loaded yet.
struct CollectionCard: View {
    /// Below this share the rate counts as low.
    static let lowRate = 0.75

    /// Collected ÷ payable this month, 0…1.
    let rate: Double?
    let collected: Double?
    let outstanding: Double?
    /// The server only has the all-time figure.
    let discounts: Double

    var body: some View {
        Card {
            DashboardCaption("Collection rate")
            HStack(spacing: 18) {
                ring
                VStack(spacing: 10) {
                    LegendRow(color: Theme.Colors.mint, label: "Collected", value: Self.text(collected))
                    LegendRow(color: Theme.Colors.rose, label: "Outstanding", value: Self.text(outstanding))
                    LegendRow(color: Theme.Colors.violet, label: "Discounts", note: "all time",
                              value: Self.text(discounts))
                }
            }
            .padding(.top, Theme.Spacing.md)
        }
    }

    private var ring: some View {
        let share = min(max(rate ?? 0, 0), 1)
        let color = share < Self.lowRate ? Theme.Colors.warn : Theme.Colors.mint
        let percent = rate.map { "\(Int(($0 * 100).rounded()))%" } ?? "—"
        return ZStack {
            Circle().stroke(Theme.Colors.ink3, lineWidth: 14)
            Grow { grow in
                if share > 0 {
                    Circle().trim(from: 0, to: share * grow)
                        .stroke(color, style: StrokeStyle(lineWidth: 14, lineCap: .round))
                        .rotationEffect(.degrees(-90))
                        .opacity(grow > 0 ? 1 : 0) // or its round cap would show as a dot
                        .animation(Motion.chart, value: share)
                } else {
                    Color.clear
                }
            }
            Text(percent)
                .font(Theme.Fonts.serif(20).monospacedDigit())
                .foregroundStyle(Theme.Colors.paper)
                .lineLimit(1)
                .minimumScaleFactor(0.6)
                .rolls(percent)
                .frame(width: 58)
        }
        .padding(7) // the stroke is centred on the circle's edge
        .frame(width: 96, height: 96)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Collection rate")
        .accessibilityValue(rate == nil ? "Not available" : percent)
    }

    private static func text(_ amount: Double?) -> String { amount.map(DashboardFormat.amount) ?? "—" }
}

/// "Dues by age": one stacked bar and its legend.
struct DuesByAgeCard: View {
    private let buckets: [(label: String, amount: Double, color: Color)]

    init(upTo7 a: Double, upTo30 b: Double, older c: Double) {
        buckets = [("0–7 days", a, Theme.Colors.accent),
                   ("8–30 days", b, Theme.Colors.warn),
                   ("30+ days", c, Theme.Colors.rose)]
    }

    var body: some View {
        Card {
            DashboardCaption("Dues by age")
            if buckets.allSatisfy({ $0.amount <= 0 }) {
                Text("No dues outstanding")
                    .font(Theme.Fonts.sans(14, .medium)).foregroundStyle(Theme.Colors.mint)
                    .padding(.top, Theme.Spacing.md)
            } else {
                Grow { StackedBar(amounts: buckets.map(\.amount), colors: buckets.map(\.color), grow: $0) }
                    .animation(Motion.chart, value: buckets.map(\.amount))
                    .frame(height: 14)
                    .clipShape(Capsule())
                    .padding(.top, Theme.Spacing.md)
                    .accessibilityHidden(true) // the legend says it all
                VStack(spacing: Theme.Spacing.sm) {
                    ForEach(buckets, id: \.label) {
                        LegendRow(color: $0.color, label: $0.label, value: DashboardFormat.amount($0.amount))
                    }
                }
                .padding(.top, Theme.Spacing.md)
            }
        }
    }
}

/// Coloured parts of one bar, which grow from the left.
private struct StackedBar: View, Animatable {
    let colors: [Color]
    private var values: ChartValues

    init(amounts: [Double], colors: [Color], grow: Double) {
        self.colors = colors
        let total = max(1, amounts.reduce(0) { $0 + max(0, $1) })
        values = ChartValues([grow] + amounts.map { max(0, $0) / total })
    }

    var animatableData: ChartValues {
        get { values }
        set { values = newValue }
    }

    var body: some View {
        Canvas { context, size in
            let shares = Array(values.v.dropFirst())
            let room = size.width - 2 * CGFloat(max(0, shares.filter { $0 > 0 }.count - 1))
            var x: CGFloat = 0
            context.clip(to: Path(CGRect(x: 0, y: 0, width: size.width * CGFloat(values.v.first ?? 1), height: size.height)))
            for (share, color) in zip(shares, colors) where share > 0 {
                let width = room * CGFloat(share)
                context.fill(Path(CGRect(x: x, y: 0, width: width, height: size.height)), with: .color(color))
                x += width + 2
            }
        }
    }
}
