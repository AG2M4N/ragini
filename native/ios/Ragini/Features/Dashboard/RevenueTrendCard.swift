import SwiftUI

/// "Last 30 days": the total of the series and a smooth area chart of it.
struct RevenueTrendCard: View {
    let series: [RevenuePoint]
    /// The day picked in the hero chart; ringed on the line.
    let selected: Int

    var body: some View {
        let bookings = series.reduce(0) { $0 + $1.bookings }
        Card {
            DashboardCaption("Last 30 days")
            HStack(alignment: .firstTextBaseline, spacing: Theme.Spacing.sm) {
                Text(DashboardFormat.amount(total))
                    .font(Theme.Fonts.figure(24))
                    .foregroundStyle(Theme.Colors.paper)
                    .rolls(total)
                Text("\(indianNumber(bookings)) booking\(bookings == 1 ? "" : "s")")
                    .font(Theme.Fonts.sans(12)).foregroundStyle(Theme.Colors.paperDim)
                    .rolls(bookings)
            }
            .lineLimit(1)
            .minimumScaleFactor(0.6)
            .padding(.top, 6)
            if series.count < 2 {
                Text("Not enough data yet")
                    .font(Theme.Fonts.sans(13)).foregroundStyle(Theme.Colors.paperDim)
                    .padding(.top, Theme.Spacing.md)
            } else {
                Grow(delay: 0.15) { TrendDrawing(series: series, selected: selected, peak: peak, grow: $0) }
                    .animation(Motion.chart, value: series)
                    .frame(height: 150)
                    .padding(.top, Theme.Spacing.md)
                    .accessibilityElement()
                    .accessibilityLabel("Daily revenue, last 30 days")
                    .accessibilityValue(summary)
                // Said under the chart, not in it, where it would lie over the line.
                if let peak {
                    HStack(spacing: Theme.Spacing.sm) {
                        Circle().fill(Theme.Colors.mint).frame(width: 8, height: 8)
                        Text("Best day: \(DashboardFormat.amount(series[peak].revenue)) on \(DashboardFormat.dayMonth(series[peak].date))")
                            .font(Theme.Fonts.sans(12.5).monospacedDigit()).foregroundStyle(Theme.Colors.paper2)
                    }
                    .padding(.top, Theme.Spacing.md)
                    .accessibilityHidden(true) // part of the chart's value
                }
            }
        }
    }

    private var total: Double { series.reduce(0) { $0 + $1.revenue } }

    /// The highest day, the earliest when several are equal; nil without revenue.
    private var peak: Int? {
        let highest = series.map(\.revenue).max() ?? 0
        return highest > 0 ? series.firstIndex { $0.revenue == highest } : nil
    }

    private var summary: String {
        var parts = ["Total \(DashboardFormat.amount(total))"]
        if let peak {
            parts.append("best day \(DashboardFormat.amount(series[peak].revenue)) on "
                + DashboardFormat.dayMonth(series[peak].date))
        }
        if series.indices.contains(selected) {
            parts.append("Selected \(DashboardFormat.dayMonth(series[selected].date)): "
                + DashboardFormat.amount(series[selected].revenue))
        }
        return parts.joined(separator: ", ")
    }
}

/// The curve. The heights, the ring's place and how much of the line has been
/// drawn are numbers that SwiftUI animates; the texts are always the final ones.
private struct TrendDrawing: View, Animatable {
    let series: [RevenuePoint]
    let peak: Int?
    /// Highest value of the scale.
    private let top: Double
    private var values: ChartValues

    init(series: [RevenuePoint], selected: Int, peak: Int?, grow: Double) {
        self.series = series
        self.peak = peak
        let top = DashboardFormat.axisTop(series.map(\.revenue).max() ?? 0)
        self.top = top
        values = ChartValues([grow, Double(selected)] + series.map { max(0, $0.revenue) / top })
    }

    var animatableData: ChartValues {
        get { values }
        set { values = newValue }
    }

    var body: some View {
        Canvas { context, size in draw(in: &context, size: size) }
    }

    private func draw(in context: inout GraphicsContext, size: CGSize) {
        guard values.v.count >= series.count + 2 else { return }
        let grow = values.v[0], position = values.v[1]
        /// Things that appear once the line has been drawn.
        let after = min(1, max(0, (grow - 0.7) / 0.3))
        func label(_ text: String, _ color: Color = Theme.Colors.paperDim) -> GraphicsContext.ResolvedText {
            context.resolve(Text(text).font(Theme.Fonts.sans(10).monospacedDigit()).foregroundStyle(color))
        }

        let levels = [0, top / 2, top].map { (value: $0, text: label(DashboardFormat.short($0))) }
        let axisWidth = levels.map { $0.text.measure(in: size).width }.max() ?? 0
        let textHeight = levels[0].text.measure(in: size).height
        // 7 points at the right keep the ring around the last day whole.
        let plot = CGRect(x: axisWidth + 8, y: textHeight / 2 + 2,
                          width: size.width - axisWidth - 8 - 7,
                          height: size.height - 1.5 * textHeight - 12)
        func y(share: Double) -> CGFloat { plot.maxY - CGFloat(share) * plot.height }
        let points = series.indices.map { i in
            CGPoint(x: plot.minX + plot.width * CGFloat(i) / CGFloat(series.count - 1), y: y(share: values.v[i + 2]))
        }

        for level in levels {
            var line = Path()
            line.move(to: CGPoint(x: plot.minX, y: y(share: level.value / top)))
            line.addLine(to: CGPoint(x: size.width, y: y(share: level.value / top)))
            context.stroke(line, with: .color(Theme.Colors.paper.opacity(0.08)), lineWidth: 1)
            context.draw(level.text, at: CGPoint(x: 0, y: y(share: level.value / top)), anchor: .leading)
        }

        let line = Self.smoothLine(through: points)
        var area = line
        area.addLine(to: CGPoint(x: plot.maxX, y: plot.maxY))
        area.addLine(to: CGPoint(x: plot.minX, y: plot.maxY))
        area.closeSubpath()
        var shade = context
        shade.opacity = after
        shade.fill(area, with: .linearGradient(
            Gradient(colors: [Theme.Colors.accent.opacity(0.35), Theme.Colors.accent.opacity(0)]),
            startPoint: CGPoint(x: 0, y: points.map(\.y).min() ?? plot.minY),
            endPoint: CGPoint(x: 0, y: plot.maxY)))
        context.stroke(line.trimmedPath(from: 0, to: grow), with: .color(Theme.Colors.accent),
                       style: StrokeStyle(lineWidth: 2, lineCap: .round, lineJoin: .round))

        func circle(_ center: CGPoint, _ radius: CGFloat) -> Path {
            Path(ellipseIn: CGRect(x: center.x - radius, y: center.y - radius, width: 2 * radius, height: 2 * radius))
        }
        if position >= 0, position <= Double(points.count - 1) {
            // On its way from one day to another the ring follows the curve's points.
            let left = Int(position), right = min(left + 1, points.count - 1)
            let part = CGFloat(position - Double(left))
            let ring = CGPoint(x: points[left].x + (points[right].x - points[left].x) * part,
                               y: points[left].y + (points[right].y - points[left].y) * part)
            shade.stroke(circle(ring, 6), with: .color(Theme.Colors.paper), lineWidth: 2)
        }
        if let peak {
            shade.fill(circle(points[peak], 4), with: .color(Theme.Colors.mint))
        }

        let last = series.count - 1
        func date(_ i: Int) -> GraphicsContext.ResolvedText { label(DashboardFormat.dayMonth(series[i].date)) }
        context.draw(date(0), at: CGPoint(x: plot.minX, y: size.height), anchor: .bottomLeading)
        context.draw(date(last), at: CGPoint(x: size.width, y: size.height), anchor: .bottomTrailing)
        if series.count >= 3 {
            let middle = (series.count - 1) / 2
            context.draw(date(middle), at: CGPoint(x: points[middle].x, y: size.height), anchor: .bottom)
        }
    }

    /// Level at every day, so the curve never dips below zero or tops the peak.
    private static func smoothLine(through points: [CGPoint]) -> Path {
        var path = Path()
        guard let first = points.first else { return path }
        path.move(to: first)
        for (from, to) in zip(points, points.dropFirst()) {
            let middle = (from.x + to.x) / 2
            path.addCurve(to: to, control1: CGPoint(x: middle, y: from.y), control2: CGPoint(x: middle, y: to.y))
        }
        return path
    }
}
