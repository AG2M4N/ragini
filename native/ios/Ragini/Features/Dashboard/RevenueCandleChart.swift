import SwiftUI

/// Seven daily revenue bars on the hero card; tap a bar, or step one day at a
/// time with ‹ ›. The drawing is one Canvas; transparent buttons lie over it.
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

        HStack(spacing: 0) {
            arrow("‹", label: "Previous day", edge: .leading, step: -1, enabled: selected > 0)
            Canvas { context, size in
                draw(shown.map { (index: $0.offset, point: $0.element) }, in: &context, size: size)
            }
            .accessibilityHidden(true)
            .overlay {
                HStack(spacing: 0) {
                    ForEach(shown, id: \.element.id) { index, point in
                        dayButton(point, on: index == selected) { onSelect(index) }
                    }
                }
            }
            .frame(height: 170)
            arrow("›", label: "Next day", edge: .trailing, step: 1, enabled: selected < series.count - 1)
        }
    }

    // MARK: Drawing

    private func draw(_ days: [(index: Int, point: RevenuePoint)], in context: inout GraphicsContext, size: CGSize) {
        guard !days.isEmpty else { return }
        let white = Theme.Colors.paper
        let column = size.width / CGFloat(days.count)
        func center(_ i: Int) -> CGFloat { (CGFloat(i) + 0.5) * column }

        // Weekday letter and day number, from the bottom up.
        var labelHeight: CGFloat = 0
        for (i, day) in days.enumerated() {
            let on = day.index == selected
            func label(_ text: String) -> GraphicsContext.ResolvedText {
                context.resolve(Text(text)
                    .font(Theme.Fonts.sans(11, on ? .bold : .regular).monospacedDigit())
                    .foregroundStyle(on ? Theme.Colors.accent : white.opacity(0.55)))
            }
            let number = label(DashboardFormat.dayNumber(day.point.date))
            let letter = label(DashboardFormat.weekdayLetter(day.point.date))
            let row = number.measure(in: size).height
            context.draw(number, at: CGPoint(x: center(i), y: size.height), anchor: .bottom)
            context.draw(letter, at: CGPoint(x: center(i), y: size.height - row - 1), anchor: .bottom)
            labelHeight = max(labelHeight, 2 * row + 1)
        }

        // Bars. The bubble needs its own height above the tallest one.
        let value = days.first { $0.index == selected }.map { day in
            context.resolve(Text(DashboardFormat.amount(day.point.revenue))
                .font(Theme.Fonts.sans(12, .bold).monospacedDigit())
                .foregroundStyle(Theme.Colors.onAccent))
        }
        let valueSize = value?.measure(in: size) ?? .zero
        let bubbleSize = CGSize(width: valueSize.width + 16, height: valueSize.height + 6)
        let bubbleGap: CGFloat = 6
        let bottom = size.height - labelHeight - 6
        let plot = bottom - bubbleSize.height - bubbleGap
        let highest = max(1, days.map(\.point.revenue).max() ?? 1)
        func barHeight(_ revenue: Double) -> CGFloat { max(4, CGFloat(revenue / highest) * plot) }

        for (i, day) in days.enumerated() {
            let h = barHeight(day.point.revenue)
            let r = min(6, h)
            let bar = Path(roundedRect: CGRect(x: center(i) - 11, y: bottom - h, width: 22, height: h),
                           cornerRadii: RectangleCornerRadii(topLeading: r, topTrailing: r))
            context.fill(bar, with: .color(day.index == selected ? Theme.Colors.accent : white.opacity(0.3)))
        }

        // The bubble with the selected day's value, kept inside the chart's width.
        let bubble = value.flatMap { _ in days.firstIndex { $0.index == selected } }.map { i in
            CGRect(x: min(max(center(i) - bubbleSize.width / 2, 0), size.width - bubbleSize.width),
                   y: bottom - barHeight(days[i].point.revenue) - bubbleGap - bubbleSize.height,
                   width: bubbleSize.width, height: bubbleSize.height)
        }

        // Average of the visible days. Its label sits above the line at the
        // right; with the bubble there, below the line, or else at the left.
        let average = (days.reduce(0) { $0 + $1.point.revenue } / Double(days.count)).rounded()
        if average > 0 {
            let y = bottom - CGFloat(average / highest) * plot
            var line = Path()
            line.move(to: CGPoint(x: 0, y: y))
            line.addLine(to: CGPoint(x: size.width, y: y))
            context.stroke(line, with: .color(white.opacity(0.35)), style: StrokeStyle(lineWidth: 1, dash: [4, 4]))

            let label = context.resolve(Text("avg " + DashboardFormat.amount(average))
                .font(Theme.Fonts.sans(9.5).monospacedDigit())
                .foregroundStyle(white.opacity(0.6)))
            let text = label.measure(in: size)
            let box = CGSize(width: text.width + 8, height: text.height + 2)
            let right = size.width - box.width
            let above = y - 2 - box.height
            let places = [CGPoint(x: right, y: above), CGPoint(x: right, y: y + 2), CGPoint(x: 0, y: above)]
                .map { CGRect(origin: $0, size: box) }
            let place = places.first { rect in bubble.map { !rect.intersects($0) } ?? true } ?? places[2]
            // The backing keeps the label readable where it crosses a bar.
            context.fill(Path(roundedRect: place, cornerRadius: 4), with: .color(Theme.Colors.indigoDeep))
            context.draw(label, at: CGPoint(x: place.midX, y: place.midY))
        }

        if let value, let bubble {
            context.fill(Path(roundedRect: bubble, cornerRadius: bubble.height / 2), with: .color(Theme.Colors.accent))
            context.draw(value, at: CGPoint(x: bubble.midX, y: bubble.midY))
        }
    }

    // MARK: Touch

    private func dayButton(_ point: RevenuePoint, on: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Color.clear.contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(DashboardView.dayLabel(point.date))
        .accessibilityValue(DashboardFormat.amount(point.revenue))
        .accessibilityAddTraits(on ? .isSelected : [])
    }

    /// 28 points wide in the layout; the touch area reaches 10 further outwards.
    private func arrow(_ glyph: String, label: String, edge: Edge.Set, step: Int, enabled: Bool) -> some View {
        Button { onSelect(selected + step) } label: {
            Text(glyph)
                .font(Theme.Fonts.sans(24, .semibold))
                .foregroundStyle(enabled ? Theme.Colors.accent : Theme.Colors.paper.opacity(0.25))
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

/// The hero card's surface: solid indigo with a faint square grid.
struct HeroBlock: ViewModifier {
    func body(content: Content) -> some View {
        content
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(18)
            .background {
                Canvas { context, size in
                    var grid = Path()
                    for x in stride(from: 24, to: size.width, by: 24) {
                        grid.move(to: CGPoint(x: x, y: 0))
                        grid.addLine(to: CGPoint(x: x, y: size.height))
                    }
                    for y in stride(from: 24, to: size.height, by: 24) {
                        grid.move(to: CGPoint(x: 0, y: y))
                        grid.addLine(to: CGPoint(x: size.width, y: y))
                    }
                    context.stroke(grid, with: .color(Theme.Colors.paper.opacity(0.06)), lineWidth: 1)
                }
                .background(Theme.Colors.indigo)
                .accessibilityHidden(true)
            }
            .clipShape(RoundedRectangle(cornerRadius: Theme.Radius.lg, style: .continuous))
    }
}

/// "▲ 12% vs previous day"
struct ChangePill: View {
    let now: Double
    /// Must not be zero.
    let before: Double

    private var isUp: Bool { now >= before }
    private var percent: String { indianNumber((abs(now - before) / before * 100).rounded()) }

    var body: some View {
        Text("\(isUp ? "▲" : "▼") \(percent)% vs previous day")
            .font(Theme.Fonts.sans(11.5, .semibold).monospacedDigit())
            .foregroundStyle(isUp ? Theme.Colors.mint : Theme.Colors.rose)
            .padding(.horizontal, 10)
            .padding(.vertical, 4)
            .background(Theme.Colors.bg.opacity(0.3), in: Capsule())
            .accessibilityLabel("\(isUp ? "Up" : "Down") \(percent) percent compared with the previous day")
    }
}
