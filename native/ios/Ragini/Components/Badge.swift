import SwiftUI

struct Badge: View {
    let text: String
    var tone: Tone = .neutral
    var dot = false

    init(_ text: String, tone: Tone = .neutral, dot: Bool = false) {
        self.text = text
        self.tone = tone
        self.dot = dot
    }

    var body: some View {
        HStack(spacing: 6) {
            if dot {
                Circle().fill(tone.foreground).opacity(0.9).frame(width: 6, height: 6)
            }
            Text(text)
                .font(Theme.Fonts.sans(11.5, .medium))
                .tracking(0.2)
                .foregroundStyle(tone.foreground)
                .lineLimit(1)
        }
        .padding(.horizontal, 8)
        .padding(.vertical, 3)
        .background(tone.background, in: Capsule())
        .fixedSize()
        .contentTransition(.opacity)
        .animation(Motion.standard, value: text)
    }
}
