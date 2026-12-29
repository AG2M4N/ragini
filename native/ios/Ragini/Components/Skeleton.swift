import SwiftUI

/// Grey stand-ins with the size of what is coming, so that nothing jumps when
/// it arrives. They never contain made-up figures.
struct SkeletonBar: View {
    var width: CGFloat?
    var height: CGFloat = 12
    var radius: CGFloat = 5
    var color = Theme.Colors.ink3

    var body: some View {
        RoundedRectangle(cornerRadius: radius, style: .continuous)
            .fill(color)
            .frame(maxWidth: width ?? .infinity)
            .frame(height: height)
    }
}

/// A card with a caption and a few lines.
struct SkeletonCard: View {
    var lines = 2
    var body: some View {
        Card(spacing: 12) {
            SkeletonBar(width: 90, height: 9)
            ForEach(0..<lines, id: \.self) { i in SkeletonBar(width: i % 2 == 0 ? 220 : 150) }
        }
    }
}

/// Rows of a list that has not arrived yet.
struct SkeletonRows: View {
    var count = 4

    var body: some View {
        VStack(spacing: Theme.Spacing.sm) {
            ForEach(0..<count, id: \.self) { _ in
                HStack(alignment: .top, spacing: Theme.Spacing.md) {
                    SkeletonBar(width: 46, height: 46, radius: Theme.Radius.md)
                    VStack(alignment: .leading, spacing: 9) {
                        SkeletonBar(width: 170, height: 14)
                        SkeletonBar(width: 110, height: 9)
                        SkeletonBar(width: 90, height: 16, radius: 8)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    SkeletonBar(width: 54, height: 14)
                }
                .padding(14)
                .surface(radius: Theme.Radius.lg)
            }
        }
        .loadingShimmer()
    }
}

extension View {
    /// A soft light passing over skeletons; for VoiceOver they are "Loading".
    func loadingShimmer() -> some View { modifier(Shimmer()) }
}

private struct Shimmer: ViewModifier {
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    func body(content: Content) -> some View {
        content
            .overlay {
                if !reduceMotion {
                    TimelineView(.animation(minimumInterval: 1 / 40)) { timeline in
                        let t = timeline.date.timeIntervalSinceReferenceDate
                            .truncatingRemainder(dividingBy: 1.2) / 1.2
                        let x = -0.6 + 2.2 * t
                        LinearGradient(colors: [.clear, .white.opacity(0.09), .clear],
                                       startPoint: UnitPoint(x: x - 0.3, y: 0.4), endPoint: UnitPoint(x: x + 0.3, y: 0.6))
                    }
                    .mask { content }
                    .allowsHitTesting(false)
                }
            }
            .accessibilityElement(children: .ignore)
            .accessibilityLabel("Loading")
    }
}
