import SwiftUI

/// Texts and dates the dashboard's charts share.
enum DashboardFormat {
    /// "₹1,23,456"
    static func amount(_ value: Double) -> String { "₹" + indianNumber(value) }

    /// Short amounts for chart axes: "₹950", "₹1.2k", "₹15k", "₹1.2L", "₹3L".
    static func compactRupees(_ value: Double) -> String {
        func oneDecimal(_ n: Double) -> String {
            let s = String(format: "%.1f", n)
            return s.hasSuffix(".0") ? String(s.dropLast(2)) : s
        }
        if value < 1000 { return amount(value.rounded()) }
        if value < 100_000 { return "₹\(oneDecimal(value / 1000))k" }
        return "₹\(oneDecimal(value / 100_000))L"
    }

    /// Top of a chart axis: the smallest 1, 2, 3, 4, 5, 6, 8 or 10 × 10ⁿ that is
    /// not below `highest`, so that half of it is a round figure too; at least 100.
    static func axisTop(_ highest: Double) -> Double {
        guard highest > 100 else { return 100 }
        let power = pow(10, floor(log10(highest)))
        return [1.0, 2, 3, 4, 5, 6, 8, 10].map { $0 * power }.first { $0 >= highest } ?? highest
    }

    /// "2026-12-12" → "12 Dec"
    static func dayMonth(_ iso: String) -> String {
        parseServerDate(iso).map { DashboardView.format($0, "d MMM", locale: "en_IN") } ?? iso
    }

    /// "2026-12-12" → "S"
    static func weekdayLetter(_ iso: String) -> String {
        guard let date = parseServerDate(iso) else { return "" }
        let weekday = Calendar(identifier: .gregorian).component(.weekday, from: date)
        return ["S", "M", "T", "W", "T", "F", "S"][weekday - 1]
    }

    /// "2026-12-12" → "12"
    static func dayNumber(_ iso: String) -> String { String(Int(iso.suffix(2)) ?? 0) }

    /// Revenue of the day before; nil when there is nothing to compare with.
    static func previousRevenue(in series: [RevenuePoint], at index: Int) -> Double? {
        guard index > 0, index < series.count, series[index - 1].revenue > 0 else { return nil }
        return series[index - 1].revenue
    }
}

/// Small uppercase caption at the top of a dashboard card.
struct DashboardCaption: View {
    let text: String
    var color = Theme.Colors.paperMute

    init(_ text: String, color: Color = Theme.Colors.paperMute) {
        self.text = text
        self.color = color
    }

    var body: some View {
        Text(text)
            .font(Theme.Fonts.sans(11)).tracking(1.2).textCase(.uppercase)
            .foregroundStyle(color)
    }
}

/// Coloured dot, label, amount.
struct LegendRow: View {
    let color: Color
    let label: String
    /// Quiet second line under the label.
    var note: String?
    let value: String

    var body: some View {
        HStack(spacing: Theme.Spacing.sm) {
            Circle().fill(color).frame(width: 8, height: 8).accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 0) {
                Text(label).font(Theme.Fonts.sans(12.5)).foregroundStyle(Theme.Colors.paperDim)
                if let note {
                    Text(note).font(Theme.Fonts.sans(11)).foregroundStyle(Theme.Colors.paperMute)
                }
            }
            Spacer(minLength: Theme.Spacing.xs)
            Text(value)
                .font(Theme.Fonts.sans(13).monospacedDigit())
                .foregroundStyle(Theme.Colors.paper)
                .rolls(value)
        }
        .lineLimit(1)
        .minimumScaleFactor(0.7)
        .accessibilityElement(children: .combine)
    }
}
