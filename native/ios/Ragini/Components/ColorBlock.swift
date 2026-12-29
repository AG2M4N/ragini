import SwiftUI

// Pieces the redesigned screens share: solid colour blocks and what sits on them.

/// Solid colour block with the faint white grid of the dashboard's revenue card.
struct ColorBlock<Content: View>: View {
    let color: Color
    var spacing: CGFloat = 0
    @ViewBuilder let content: Content

    var body: some View {
        VStack(alignment: .leading, spacing: spacing) { content }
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
                .background(color)
                .accessibilityHidden(true)
            }
            .clipShape(RoundedRectangle(cornerRadius: Theme.Radius.lg, style: .continuous))
    }
}

/// Solid pill, black text on a bright fill unless told otherwise.
struct BlockPill: View {
    let text: String
    let fill: Color
    var color = Theme.Colors.onAccent

    init(_ text: String, fill: Color, color: Color = Theme.Colors.onAccent) {
        self.text = text
        self.fill = fill
        self.color = color
    }

    var body: some View {
        Text(text)
            .font(Theme.Fonts.sans(12, .bold).monospacedDigit())
            .foregroundStyle(color)
            .lineLimit(1)
            .padding(.horizontal, 11)
            .padding(.vertical, 5)
            .background(fill, in: Capsule())
            .fixedSize()
            .contentTransition(.opacity)
            .animation(Motion.standard, value: text)
    }
}

/// Tiny uppercase caption on a block or tile.
struct BlockCaption: View {
    let text: String
    let size: CGFloat
    let color: Color

    init(_ text: String, size: CGFloat = 10, color: Color) {
        self.text = text
        self.size = size
        self.color = color
    }

    var body: some View {
        Text(text)
            .font(Theme.Fonts.sans(size, .semibold)).tracking(0.8).textCase(.uppercase)
            .foregroundStyle(color)
            .lineLimit(1)
            .minimumScaleFactor(0.8)
    }
}

/// Two buttons side by side, equally wide and equally tall. Give them
/// `PairedLabel`s, so that a long title wraps and the other button grows along.
struct ButtonPair<Content: View>: View {
    @ViewBuilder let content: Content

    var body: some View {
        HStack(spacing: Theme.Spacing.sm) { content }
            .fixedSize(horizontal: false, vertical: true)
    }
}

struct PairedLabel: View {
    let title: String
    init(_ title: String) { self.title = title }

    var body: some View {
        Text(title)
            .multilineTextAlignment(.center)
            .frame(maxHeight: .infinity)
    }
}
