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
            Grow { grow in
                CandleDrawing(days: shown.map(\.element), selected: selected - start, grow: grow)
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
            .frame(height: 170)
            arrow("›", label: "Next day", edge: .trailing, step: 1, enabled: selected < series.count - 1)
        }
        .sensoryFeedback(.selection, trigger: selected)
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
            configuration.label.modifier(PressEffect(pressed: configuration.isPressed, scale: 0.85))
        }
    }
}

/// The bars themselves. What moves — heights, the selection, the average, and
/// how far the bars have grown — is one set of numbers that SwiftUI animates.
private struct CandleDrawing: View, Animatable {
    let days: [RevenuePoint]
    /// Text of the bubble and of the average, which do not animate.
    private let value: Double?
    private let average: Double
    private var values: ChartValues

    /// - Parameter selected: index into `days`; outside of it when not shown.
    init(days: [RevenuePoint], selected: Int, grow: Double) {
        self.days = days
        value = days.indices.contains(selected) ? days[selected].revenue : nil
        let highest = max(1, days.map(\.revenue).max() ?? 1)
        average = days.isEmpty ? 0 : (days.reduce(0) { $0 + $1.revenue } / Double(days.count)).rounded()
        values = ChartValues([grow, Double(selected), average / highest] + days.map { $0.revenue / highest })
    }

    var animatableData: ChartValues {
        get { values }
        set { values = newValue }
    }

    var body: some View {
        Canvas { context, size in draw(in: &context, size: size) }
    }

    private func draw(in context: inout GraphicsContext, size: CGSize) {
        guard !days.isEmpty, values.v.count >= days.count + 3 else { return }
        let grow = values.v[0], position = values.v[1], averageShare = values.v[2]
        let white = Theme.Colors.paper
        let column = size.width / CGFloat(days.count)
        func center(_ i: Double) -> CGFloat { (CGFloat(i) + 0.5) * column }
        /// 1 for the selected bar; both have a part of it while the selection moves.
        func chosen(_ i: Int) -> Double { max(0, 1 - abs(Double(i) - position)) }

        // Weekday letter and day number, from the bottom up.
        var labelHeight: CGFloat = 0
        for (i, day) in days.enumerated() {
            let on = chosen(i) > 0.5
            func label(_ text: String) -> GraphicsContext.ResolvedText {
                context.resolve(Text(text)
                    .font(Theme.Fonts.sans(11, on ? .bold : .regular).monospacedDigit())
                    .foregroundStyle(on ? Theme.Colors.accent : white.opacity(0.55)))
            }
            let number = label(DashboardFormat.dayNumber(day.date))
            let letter = label(DashboardFormat.weekdayLetter(day.date))
            let row = number.measure(in: size).height
            context.draw(number, at: CGPoint(x: center(Double(i)), y: size.height), anchor: .bottom)
            context.draw(letter, at: CGPoint(x: center(Double(i)), y: size.height - row - 1), anchor: .bottom)
            labelHeight = max(labelHeight, 2 * row + 1)
        }

        // Bars. The bubble needs its own height above the tallest one.
        let text = value.map {
            context.resolve(Text(DashboardFormat.amount($0))
                .font(Theme.Fonts.sans(12, .bold).monospacedDigit())
                .foregroundStyle(Theme.Colors.onAccent))
        }
        let textSize = text?.measure(in: size) ?? .zero
        let bubbleSize = CGSize(width: textSize.width + 16, height: textSize.height + 6)
        let bubbleGap: CGFloat = 6
        let bottom = size.height - labelHeight - 6
        // A strip along the top is kept for the average's caption, so that it
        // never sits on a bar or on the value bubble.
        let captionHeight: CGFloat = 16
        let plot = bottom - bubbleSize.height - bubbleGap - captionHeight
        /// Each bar starts a little after the one to its left.
        func barHeight(_ i: Int) -> CGFloat {
            let lag = 0.45 * Double(i) / Double(max(1, days.count - 1))
            let own = min(1, max(0, (grow - lag) / 0.55))
            return max(4, CGFloat(values.v[i + 3]) * plot) * CGFloat(own)
        }

        // The average of the visible days: a dashed line drawn first, so the
        // bars cover it, and a caption in the top strip.
        if average > 0 {
            var behind = context
            behind.opacity = min(1, max(0, (grow - 0.7) / 0.3))
            let y = bottom - CGFloat(averageShare) * plot
            var line = Path()
            line.move(to: CGPoint(x: 0, y: y))
            line.addLine(to: CGPoint(x: size.width, y: y))
            behind.stroke(line, with: .color(white.opacity(0.3)), style: StrokeStyle(lineWidth: 1, dash: [4, 4]))

            let caption = behind.resolve(Text("avg " + DashboardFormat.amount(average))
                .font(Theme.Fonts.sans(10).monospacedDigit())
                .foregroundStyle(white.opacity(0.7)))
            let width = caption.measure(in: size).width
            behind.draw(caption, at: CGPoint(x: size.width, y: captionHeight / 2), anchor: .trailing)
            var sample = Path()
            sample.move(to: CGPoint(x: size.width - width - 22, y: captionHeight / 2))
            sample.addLine(to: CGPoint(x: size.width - width - 6, y: captionHeight / 2))
            behind.stroke(sample, with: .color(white.opacity(0.5)), style: StrokeStyle(lineWidth: 1, dash: [4, 4]))
        }

        for i in days.indices {
            let h = barHeight(i)
            guard h > 0 else { continue }
            let r = min(6, h)
            let bar = Path(roundedRect: CGRect(x: center(Double(i)) - 11, y: bottom - h, width: 22, height: h),
                           cornerRadii: RectangleCornerRadii(topLeading: r, topTrailing: r))
            context.fill(bar, with: .color(white.opacity(0.3)))
            let on = chosen(i)
            if on > 0 { context.fill(bar, with: .color(Theme.Colors.accent.opacity(on))) }
        }

        // The bubble with the selected day's value slides from bar to bar, and
        // stays inside the chart's width.
        if let text, position > -0.5, position < Double(days.count) - 0.5 {
            let x = min(max(center(position) - bubbleSize.width / 2, 0), size.width - bubbleSize.width)
            // Above every bar it reaches over, not only its own: a taller
            // neighbour would lose its top. A bar counts gradually as the
            // bubble slides over it, so the bubble does not jump.
            let top = days.indices.map { i -> CGFloat in
                let gap = abs(center(Double(i)) - (x + bubbleSize.width / 2)) - bubbleSize.width / 2 - 11
                return barHeight(i) * min(1, max(0, 1 - (gap + 2) / 10))
            }.max() ?? 0
            let bubble = CGRect(x: x,
                                y: bottom - top - bubbleGap - bubbleSize.height,
                                width: bubbleSize.width, height: bubbleSize.height)
            context.opacity = min(1, grow * 2)
            context.fill(Path(roundedRect: bubble, cornerRadius: bubble.height / 2), with: .color(Theme.Colors.accent))
            context.draw(text, at: CGPoint(x: bubble.midX, y: bubble.midY))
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
            .rolls(now)
            .accessibilityLabel("\(isUp ? "Up" : "Down") \(percent) percent compared with the previous day")
    }
}
