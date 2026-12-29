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
                    .font(Theme.Fonts.serif(26).monospacedDigit()).tracking(-0.4)
                    .foregroundStyle(Theme.Colors.paper)
                Text("\(indianNumber(bookings)) booking\(bookings == 1 ? "" : "s")")
                    .font(Theme.Fonts.sans(12)).foregroundStyle(Theme.Colors.paperDim)
            }
            .lineLimit(1)
            .minimumScaleFactor(0.6)
            .padding(.top, 6)
            if series.count < 2 {
                Text("Not enough data yet")
                    .font(Theme.Fonts.sans(13)).foregroundStyle(Theme.Colors.paperDim)
                    .padding(.top, Theme.Spacing.md)
            } else {
                Canvas { context, size in draw(in: &context, size: size) }
                    .frame(height: 150)
                    .padding(.top, Theme.Spacing.md)
                    .accessibilityElement()
                    .accessibilityLabel("Daily revenue, last 30 days")
                    .accessibilityValue(summary)
            }
        }
    }

    private var total: Double { series.reduce(0) { $0 + $1.revenue } }

    /// The highest day, the earliest when several are equal; nil without revenue.
    private var peak: Int? {
        let highest = series.map(\.revenue).max() ?? 0
        return highest > 0 ? series.firstIndex { $0.revenue == highest } : nil
    }

    private var peakText: String? {
        peak.map { "peak \(DashboardFormat.amount(series[$0].revenue)) · \(DashboardFormat.dayMonth(series[$0].date))" }
    }

    private var summary: String {
        var parts = ["Total \(DashboardFormat.amount(total))"]
        if let peakText { parts.append(peakText) }
        if series.indices.contains(selected) {
            parts.append("Selected \(DashboardFormat.dayMonth(series[selected].date)): "
                + DashboardFormat.amount(series[selected].revenue))
        }
        return parts.joined(separator: ", ")
    }

    // MARK: Drawing

    private func draw(in context: inout GraphicsContext, size: CGSize) {
        func label(_ text: String, _ color: Color = Theme.Colors.paperDim) -> GraphicsContext.ResolvedText {
            context.resolve(Text(text).font(Theme.Fonts.sans(10).monospacedDigit()).foregroundStyle(color))
        }

        let top = DashboardFormat.axisTop(series.map(\.revenue).max() ?? 0)
        let levels = [0, top / 2, top].map { (value: $0, text: label(DashboardFormat.compactRupees($0))) }
        let axisWidth = levels.map { $0.text.measure(in: size).width }.max() ?? 0
        let textHeight = levels[0].text.measure(in: size).height
        // 7 points at the right keep the ring around the last day whole.
        let plot = CGRect(x: axisWidth + 8, y: textHeight + 10,
                          width: size.width - axisWidth - 8 - 7,
                          height: size.height - 2 * textHeight - 18)
        func y(_ revenue: Double) -> CGFloat { plot.maxY - CGFloat(max(0, revenue) / top) * plot.height }
        let points = series.enumerated().map { i, p in
            CGPoint(x: plot.minX + plot.width * CGFloat(i) / CGFloat(series.count - 1), y: y(p.revenue))
        }

        for level in levels {
            var line = Path()
            line.move(to: CGPoint(x: plot.minX, y: y(level.value)))
            line.addLine(to: CGPoint(x: size.width, y: y(level.value)))
            context.stroke(line, with: .color(Theme.Colors.paper.opacity(0.08)), lineWidth: 1)
            context.draw(level.text, at: CGPoint(x: 0, y: y(level.value)), anchor: .leading)
        }

        let line = Self.smoothLine(through: points)
        var area = line
        area.addLine(to: CGPoint(x: plot.maxX, y: plot.maxY))
        area.addLine(to: CGPoint(x: plot.minX, y: plot.maxY))
        area.closeSubpath()
        context.fill(area, with: .linearGradient(
            Gradient(colors: [Theme.Colors.accent.opacity(0.35), Theme.Colors.accent.opacity(0)]),
            startPoint: CGPoint(x: 0, y: points.map(\.y).min() ?? plot.minY),
            endPoint: CGPoint(x: 0, y: plot.maxY)))
        context.stroke(line, with: .color(Theme.Colors.accent),
                       style: StrokeStyle(lineWidth: 2, lineCap: .round, lineJoin: .round))

        func circle(_ center: CGPoint, _ radius: CGFloat) -> Path {
            Path(ellipseIn: CGRect(x: center.x - radius, y: center.y - radius, width: 2 * radius, height: 2 * radius))
        }
        if points.indices.contains(selected) {
            context.stroke(circle(points[selected], 6), with: .color(Theme.Colors.paper), lineWidth: 2)
        }
        if let peak, let peakText {
            context.fill(circle(points[peak], 4), with: .color(Theme.Colors.mint))
            let text = label(peakText, Theme.Colors.paper2)
            let half = text.measure(in: size).width / 2
            // Kept clear of the scale's labels in the left margin.
            let x = min(max(points[peak].x, plot.minX + half), size.width - half)
            context.draw(text, at: CGPoint(x: x, y: points[peak].y - 8), anchor: .bottom)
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
