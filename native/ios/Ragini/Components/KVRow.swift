import SwiftUI

/// Label on the left, value on the right. `total` draws a rule above and sets
/// the value in larger serif.
struct KVRow<Value: View>: View {
    let key: String
    var total = false
    let value: Value

    init(_ key: String, total: Bool = false, @ViewBuilder value: () -> Value) {
        self.key = key
        self.total = total
        self.value = value()
    }

    var body: some View {
        VStack(spacing: 0) {
            if total {
                Hairline().padding(.top, 6).padding(.bottom, 6)
            }
            HStack(alignment: .firstTextBaseline, spacing: Theme.Spacing.md) {
                Text(key)
                    .font(Theme.Fonts.sans(13))
                    .foregroundStyle(Theme.Colors.paperMute)
                Spacer(minLength: 0)
                value
            }
            .padding(.vertical, 6)
        }
        .accessibilityElement(children: .combine)
    }
}

extension KVRow where Value == KVText {
    init(_ key: String, _ value: String, total: Bool = false, tone: Tone = .neutral) {
        self.init(key, total: total) { KVText(value: value, total: total, tone: tone) }
    }
}

struct KVText: View {
    let value: String
    let total: Bool
    let tone: Tone

    var body: some View {
        Text(value)
            .font(total ? Theme.Fonts.figure(17) : Theme.Fonts.sans(13).monospacedDigit())
            .foregroundStyle(tone.value)
            .multilineTextAlignment(.trailing)
    }
}
