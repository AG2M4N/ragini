import SwiftUI

/// Texts and dates the dashboard's charts share.
enum DashboardFormat {
    /// "₹1,23,456", in whole rupees.
    static func amount(_ value: Double) -> String { "₹" + indianNumber(value.rounded()) }

    /// The one short form, only used inside charts, where there is no room for
    /// the full amount: "0", "950", "2.6k", "15k", "1.2L".
    static func short(_ value: Double) -> String {
        func oneDecimal(_ n: Double) -> String {
            let s = String(format: "%.1f", n)
            return s.hasSuffix(".0") ? String(s.dropLast(2)) : s
        }
        if value < 999.5 { return indianNumber(value.rounded()) }
        // 99,960 would round to "100k".
        if value < 99_950 { return oneDecimal(value / 1000) + "k" }
        return oneDecimal(value / 100_000) + "L"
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

    /// "2026-12-12" → "Sat"
    static func weekday(_ iso: String) -> String {
        guard let date = parseServerDate(iso) else { return "" }
        let weekday = Calendar(identifier: .gregorian).component(.weekday, from: date)
        return ["Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"][weekday - 1]
    }

    /// "23 – 29 Dec", or "28 Nov – 4 Dec" across months.
    static func range(from first: String?, to last: String?) -> String {
        guard let first, let last, first != last else { return first.map(dayMonth) ?? "" }
        let sameMonth = first.prefix(7) == last.prefix(7)
        return "\(sameMonth ? dayNumber(first) : dayMonth(first)) – \(dayMonth(last))"
    }

    /// "2026-12-12" → "12"
    static func dayNumber(_ iso: String) -> String { String(Int(iso.suffix(2)) ?? 0) }

    /// Revenue of the day before; nil when the series does not go back that far.
    static func previousRevenue(in series: [RevenuePoint], at index: Int) -> Double? {
        index > 0 && index < series.count ? series[index - 1].revenue : nil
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
