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
            if share > 0 {
                Circle().trim(from: 0, to: share)
                    .stroke(color, style: StrokeStyle(lineWidth: 14, lineCap: .round))
                    .rotationEffect(.degrees(-90))
            }
            Text(percent)
                .font(Theme.Fonts.serif(20).monospacedDigit())
                .foregroundStyle(Theme.Colors.paper)
                .lineLimit(1)
                .minimumScaleFactor(0.6)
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
                Canvas { context, size in draw(in: &context, size: size) }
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

    private func draw(in context: inout GraphicsContext, size: CGSize) {
        let parts = buckets.filter { $0.amount > 0 }
        let total = parts.reduce(0) { $0 + $1.amount }
        let room = size.width - 2 * CGFloat(parts.count - 1)
        var x: CGFloat = 0
        for part in parts {
            let width = room * CGFloat(part.amount / total)
            context.fill(Path(CGRect(x: x, y: 0, width: width, height: size.height)), with: .color(part.color))
            x += width + 2
        }
    }
}
