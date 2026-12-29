import SwiftUI

/// Seven days of revenue on the hero card. Every bar carries its own value, so
/// nothing floats over the bars; tap a day to select it, swipe or use the
/// buttons for another week.
struct RevenueWeekChart: View {
    /// Days shown at once.
    static let window = 7

    let series: [RevenuePoint]
    /// Index of the first day shown.
    let start: Int
    let selected: Int
    /// The last point of the series is today.
    let endsToday: Bool
    let onSelect: (Int) -> Void
    /// -1: the week before, 1: the week after.
    let onPage: (Int) -> Void

    var body: some View {
        let shown = Array(series.enumerated().dropFirst(start).prefix(Self.window))
        let days = shown.map(\.element)
        let total = days.reduce(0) { $0 + $1.revenue }

        VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: Theme.Spacing.sm) {
                Text(DashboardFormat.range(from: days.first?.date, to: days.last?.date))
                    .font(Theme.Fonts.sans(14, .semibold))
                    .foregroundStyle(Theme.Colors.paper)
                    .rolls(start)
                Spacer(minLength: 0)
                pageButton("chevron.left", "Previous week", -1, enabled: start > 0)
                pageButton("chevron.right", "Next week", 1, enabled: start + Self.window < series.count)
            }

            Grow { grow in
                WeekBars(days: days, selected: selected - start, today: endsToday ? series.count - 1 - start : nil,
                         grow: grow)
            }
            .animation(Motion.chart, value: series)
            .accessibilityHidden(true)
            .overlay {
                HStack(spacing: 0) {
                    ForEach(shown, id: \.element.id) { index, point in
                        dayButton(point, on: index == selected) { onSelect(index) }
                    }
                }
            }
            .frame(height: 176)
            .padding(.top, Theme.Spacing.md)
            .simultaneousGesture(DragGesture(minimumDistance: 24).onEnded { drag in
                let across = drag.translation.width
                guard abs(across) > 50, abs(across) > 1.5 * abs(drag.translation.height) else { return }
                onPage(across > 0 ? -1 : 1)
            })

            Theme.Colors.paper.opacity(0.18).frame(height: 1).padding(.vertical, 14)
            HStack(alignment: .top, spacing: Theme.Spacing.md) {
                figure("\(days.count)-day total", total)
                figure("Average per day", days.isEmpty ? 0 : (total / Double(days.count)).rounded())
            }
        }
        .sensoryFeedback(.selection, trigger: selected)
    }

    private func figure(_ label: String, _ amount: Double) -> some View {
        VStack(alignment: .leading, spacing: 3) {
            Text(label).font(Theme.Fonts.sans(12)).foregroundStyle(Theme.Colors.paper.opacity(0.7))
            Text(DashboardFormat.amount(amount))
                .font(Theme.Fonts.figure(17)).foregroundStyle(Theme.Colors.paper)
                .rolls(amount)
        }
        .lineLimit(1)
        .minimumScaleFactor(0.7)
        .frame(maxWidth: .infinity, alignment: .leading)
        .accessibilityElement(children: .combine)
    }

    private func dayButton(_ point: RevenuePoint, on: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Color.clear.contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(DashboardView.dayLabel(point.date))
        .accessibilityValue(DashboardFormat.amount(point.revenue))
        .accessibilityAddTraits(on ? .isSelected : [])
    }

    private func pageButton(_ symbol: String, _ label: String, _ step: Int, enabled: Bool) -> some View {
        Button { onPage(step) } label: {
            Image(systemName: symbol)
                .font(.system(size: 13, weight: .bold))
                .foregroundStyle(Theme.Colors.paper)
                .frame(width: 34, height: 34)
                .background(Theme.Colors.paper.opacity(0.14), in: Circle())
                .contentShape(Circle().inset(by: -5))
        }
        .buttonStyle(PressStyle(scale: 0.88))
        .disabled(!enabled)
        .opacity(enabled ? 1 : 0.35)
        .accessibilityLabel(label)
    }
}

/// The bars. Each day has a column of its own, and everything that belongs to
/// the day — value, bar, name, date — stays inside it. What moves (heights, the
/// selection, how far the bars have grown) is one set of numbers that SwiftUI
/// animates.
struct WeekBars: View, Animatable {
    private let days: [RevenuePoint]
    /// Index of today, if it is among or after the days shown.
    private let today: Int?
    private var values: ChartValues

    init(days: [RevenuePoint], selected: Int, today: Int?, grow: Double) {
        self.days = days
        self.today = today
        let highest = max(1, days.map(\.revenue).max() ?? 1)
        values = ChartValues([grow, Double(selected)] + days.map { max(0, $0.revenue) / highest })
    }

    var animatableData: ChartValues {
        get { values }
        set { values = newValue }
    }

    var body: some View {
        Canvas { context, size in draw(in: &context, size: size) }
    }

    private func draw(in context: inout GraphicsContext, size: CGSize) {
        guard !days.isEmpty, values.v.count >= days.count + 2 else { return }
        let grow = values.v[0], position = values.v[1]
        let white = Theme.Colors.paper
        let column = size.width / CGFloat(days.count)
        let barWidth = min(30, column * 0.66)

        /// Never wider than the day's column, whatever the phone's text size.
        func draw(_ text: Text, at point: CGPoint, anchor: UnitPoint, opacity: Double = 1) -> CGFloat {
            let resolved = context.resolve(text)
            let full = resolved.measure(in: CGSize(width: 400, height: 100))
            let fit = min(1, (column - 4) / max(1, full.width))
            var layer = context
            layer.opacity = opacity
            layer.translateBy(x: point.x, y: point.y)
            layer.scaleBy(x: fit, y: fit)
            layer.draw(resolved, at: .zero, anchor: anchor)
            return full.height * fit
        }

        for (i, day) in days.enumerated() {
            let x = (CGFloat(i) + 0.5) * column
            // 1 for the selected day; two days share it while it moves.
            let on = max(0, 1 - abs(Double(i) - position))
            let strong = on > 0.5

            let dateHeight = draw(Text(DashboardFormat.dayNumber(day.date))
                .font(Theme.Fonts.sans(12, strong ? .bold : .regular).monospacedDigit())
                .foregroundStyle(strong ? Theme.Colors.accent : white.opacity(0.6)),
                at: CGPoint(x: x, y: size.height), anchor: .bottom)
            let nameHeight = draw(Text(i == today ? "Today" : DashboardFormat.weekday(day.date))
                .font(Theme.Fonts.sans(12, strong ? .bold : .medium))
                .foregroundStyle(strong ? Theme.Colors.accent : white.opacity(0.85)),
                at: CGPoint(x: x, y: size.height - dateHeight - 1), anchor: .bottom)

            // Each bar starts a little after the one to its left.
            let lag = 0.45 * Double(i) / Double(max(1, days.count - 1))
            let own = min(1, max(0, (grow - lag) / 0.55))
            let bottom = size.height - dateHeight - nameHeight - 9
            let room = bottom - 22 // for the value above the tallest bar
            let height = max(4, CGFloat(values.v[i + 2]) * room) * CGFloat(own)
            if height > 0 {
                let bar = Path(roundedRect: CGRect(x: x - barWidth / 2, y: bottom - height, width: barWidth, height: height),
                               cornerRadius: min(7, height / 2), style: .continuous)
                context.fill(bar, with: .color(white.opacity(0.32)))
                if on > 0 { context.fill(bar, with: .color(Theme.Colors.accent.opacity(on))) }
            }
            _ = draw(Text(DashboardFormat.short(day.revenue))
                .font(Theme.Fonts.sans(12, strong ? .bold : .medium).monospacedDigit())
                .foregroundStyle(strong ? white : white.opacity(0.75)),
                at: CGPoint(x: x, y: bottom - height - 5), anchor: .bottom, opacity: own)
        }
    }
}

/// The hero card's surface: solid indigo. Plain, because lines behind a chart
/// look like part of it.
struct HeroBlock: ViewModifier {
    func body(content: Content) -> some View {
        content
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(18)
            .background(Theme.Colors.indigo)
            .clipShape(RoundedRectangle(cornerRadius: Theme.Radius.lg, style: .continuous))
    }
}

/// "▲ 12% more than yesterday". Always there and always as tall, or the chart
/// under it would jump while days are being tapped.
struct ChangePill: View {
    let now: Double
    /// nil: not known.
    let before: Double?
    /// "yesterday" or "the day before"
    let than: String

    private var text: (shown: String, spoken: String, color: Color) {
        let quiet = Theme.Colors.paper.opacity(0.8)
        guard let before else { return ("No earlier day to compare", "No earlier day to compare", quiet) }
        if before == now { return ("Same as \(than)", "Same as \(than)", quiet) }
        guard before > 0 else { return ("No revenue \(than)", "No revenue \(than)", quiet) }
        let isUp = now > before
        let change = indianNumber((abs(now - before) / before * 100).rounded())
        let words = "\(isUp ? "more" : "less") than \(than)"
        return ("\(isUp ? "▲" : "▼") \(change)% \(words)", "\(change) percent \(words)",
                isUp ? Theme.Colors.good : Color(hex: 0xFFB3C1))
    }

    var body: some View {
        let text = text
        Text(text.shown)
            .font(Theme.Fonts.sans(12, .semibold).monospacedDigit())
            .foregroundStyle(text.color)
            .lineLimit(1)
            .padding(.horizontal, 10)
            .padding(.vertical, 5)
            .background(Theme.Colors.bg.opacity(0.3), in: Capsule())
            .rolls(now)
            .accessibilityLabel(text.spoken)
    }
}
