import SwiftUI

/// The app's movements, in one place so that everything moves alike. With
/// "Reduce Motion" on, things fade instead of moving.
enum Motion {
    /// Going down under the finger; coming back up is `standard`.
    static let press = Animation.easeOut(duration: 0.12)
    static let standard = Animation.spring(response: 0.35, dampingFraction: 0.88)
    static let gentle = Animation.spring(response: 0.55, dampingFraction: 1)
    static let number = Animation.spring(response: 0.6, dampingFraction: 1)
    static let chart = Animation.timingCurve(0.22, 0.9, 0.3, 1, duration: 0.7)

    /// Delay of the nth section of a screen.
    static func stagger(_ step: Int) -> Double { Double(min(max(step, 0), 8)) * 0.045 }
}

extension AnyTransition {
    /// For boxes that open and close between others: errors, forms, details.
    static var expand: AnyTransition { .opacity.combined(with: .scale(scale: 0.97, anchor: .top)) }
}

// MARK: - Press

/// What every tappable thing does under the finger.
struct PressEffect: ViewModifier {
    let pressed: Bool
    var scale: CGFloat = 0.97
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    func body(content: Content) -> some View {
        content
            .scaleEffect(pressed && !reduceMotion ? scale : 1)
            .opacity(pressed ? 0.85 : 1)
            .animation(pressed ? Motion.press : Motion.standard, value: pressed)
    }
}

/// Instead of `.plain`, for buttons that draw themselves.
struct PressStyle: ButtonStyle {
    var scale: CGFloat = 0.97
    func makeBody(configuration: Configuration) -> some View {
        configuration.label.modifier(PressEffect(pressed: configuration.isPressed, scale: scale))
    }
}

extension ButtonStyle where Self == PressStyle {
    static var press: PressStyle { PressStyle() }
    /// For things as wide as the screen, which a small change moves a lot.
    static var pressRow: PressStyle { PressStyle(scale: 0.985) }
}

// MARK: - Entrance

private struct Entrance: ViewModifier {
    let step: Int
    @State private var shown = false
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    func body(content: Content) -> some View {
        content
            .opacity(shown ? 1 : 0)
            .offset(y: shown || reduceMotion ? 0 : 14)
            .onAppear {
                guard !shown else { return }
                withAnimation(Motion.gentle.delay(Motion.stagger(step))) { shown = true }
            }
    }
}

extension View {
    /// Fades in and rises, once, as the nth section of its screen.
    func entrance(_ step: Int) -> some View { modifier(Entrance(step: step)) }

    /// A text whose figure changes: the digits roll to the new value.
    func rolls<V: Equatable>(_ value: V) -> some View {
        contentTransition(.numericText()).animation(Motion.number, value: value)
    }
}

// MARK: - Growing

/// Gives its content 0, and 1 once it can be seen, animated: for charts that
/// draw themselves. Lower on the page that is when they are scrolled to.
struct Grow<Content: View>: View {
    var delay = 0.0
    @ViewBuilder let content: (Double) -> Content
    @State private var amount = 0.0
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        content(amount).background {
            GeometryReader { g in
                let visible = g.frame(in: .global).minY < UIScreen.main.bounds.height - 70
                Color.clear
                    .onAppear { if visible { grow() } }
                    .onChange(of: visible) { _, now in if now { grow() } }
            }
        }
    }

    private func grow() {
        guard amount == 0 else { return }
        if reduceMotion { amount = 1 } else { withAnimation(Motion.chart.delay(delay)) { amount = 1 } }
    }
}

/// Any number of values that animate together, for charts drawn in a Canvas.
struct ChartValues: VectorArithmetic {
    var v: [Double]
    init(_ v: [Double]) { self.v = v }

    static let zero = ChartValues([])

    private static func zip(_ a: ChartValues, _ b: ChartValues, _ op: (Double, Double) -> Double) -> ChartValues {
        ChartValues((0..<max(a.v.count, b.v.count)).map { i in
            op(i < a.v.count ? a.v[i] : 0, i < b.v.count ? b.v[i] : 0)
        })
    }

    static func + (a: ChartValues, b: ChartValues) -> ChartValues { zip(a, b, +) }
    static func - (a: ChartValues, b: ChartValues) -> ChartValues { zip(a, b, -) }
    mutating func scale(by rhs: Double) { v = v.map { $0 * rhs } }
    var magnitudeSquared: Double { v.reduce(0) { $0 + $1 * $1 } }
}

/// An amount that counts up to its value, for the one big figure of a screen.
struct CountingText: View {
    let value: Double
    /// Starts at zero instead of at the value itself.
    var fromZero = false
    let text: (Double) -> Text
    @State private var shown: Double?

    var body: some View {
        Counting(value: shown ?? (fromZero ? 0 : value), text: text)
            .onAppear {
                guard shown == nil else { return }
                shown = fromZero ? 0 : value
                withAnimation(Motion.chart) { shown = value }
            }
            .onChange(of: value) { _, new in withAnimation(Motion.chart) { shown = new } }
            .accessibilityRepresentation { text(value) }
    }

    private struct Counting: View, Animatable {
        var value: Double
        let text: (Double) -> Text
        var animatableData: Double {
            get { value }
            set { value = newValue }
        }
        var body: some View { text(value.rounded()) }
    }
}

// MARK: - Shake

/// Shakes sideways once each time `count` goes up: a refused sign-in.
struct Shake: GeometryEffect {
    var count: Double
    var animatableData: Double {
        get { count }
        set { count = newValue }
    }

    func effectValue(size: CGSize) -> ProjectionTransform {
        ProjectionTransform(CGAffineTransform(translationX: 8 * sin(count * .pi * 6), y: 0))
    }
}
