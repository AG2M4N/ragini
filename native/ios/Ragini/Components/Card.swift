import SwiftUI

/// Full-width card; children are stacked, left-aligned, with no gap by default.
struct Card<Content: View>: View {
    var spacing: CGFloat = 0
    /// No padding: rows run edge to edge and pad themselves.
    var flush = false
    @ViewBuilder let content: Content

    var body: some View {
        VStack(alignment: .leading, spacing: spacing) { content }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(flush ? 0 : 18)
            .clipShape(RoundedRectangle(cornerRadius: Theme.Radius.lg, style: .continuous))
            .surface(radius: Theme.Radius.lg)
    }
}
