import SwiftUI

// Form pieces the old screens each defined for themselves.

extension View {
    /// The look of a text field.
    func inputBox() -> some View {
        font(Theme.Fonts.sans(14))
            .foregroundStyle(Theme.Colors.paper)
            .tint(Theme.Colors.accent)
            .padding(.horizontal, Theme.Spacing.md)
            .padding(.vertical, 12)
            .surface(Theme.Colors.cardAlt, radius: Theme.Radius.sm,
                     border: Theme.Colors.border2, lineWidth: 1)
    }
}

/// Plain text field in the app's style.
struct TextInput: View {
    @Binding var text: String
    var placeholder = ""

    var body: some View {
        TextField("", text: $text, prompt: Text(placeholder).foregroundStyle(Theme.Colors.paperMute))
            .inputBox()
    }
}

/// Small uppercase caption above a field.
struct Field<Content: View>: View {
    let label: String
    @ViewBuilder let content: Content

    init(_ label: String, @ViewBuilder content: () -> Content) {
        self.label = label
        self.content = content()
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(label).textStyle(.label)
            content
        }
        .accessibilityElement(children: .contain)
        .accessibilityLabel(label)
    }
}

/// `Button("Save") { … }.buttonStyle(.ragini(.primary))`
struct RaginiButtonStyle: ButtonStyle {
    enum Kind { case primary, ghost, danger, plain }

    let kind: Kind
    /// Shows a spinner instead of the label (also disable the button).
    var busy = false
    /// Fills the available width.
    var wide = true
    @Environment(\.isEnabled) private var isEnabled

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(Theme.Fonts.sans(kind == .primary ? 15 : 14, kind == .primary || kind == .danger ? .semibold : .regular))
            .foregroundStyle(foreground)
            .opacity(busy ? 0 : 1)
            .overlay { if busy { ProgressView().tint(foreground).transition(.opacity) } }
            .animation(Motion.standard, value: busy)
            .padding(.vertical, 12)
            .padding(.horizontal, Theme.Spacing.lg)
            .frame(maxWidth: wide ? .infinity : nil)
            .surface(background, radius: Theme.Radius.sm,
                     border: kind == .ghost ? Theme.Colors.border2 : .clear)
            .contentShape(Rectangle())
            .opacity(isEnabled || busy ? 1 : 0.4)
            .animation(Motion.standard, value: isEnabled)
            .modifier(PressEffect(pressed: configuration.isPressed))
    }

    private var foreground: Color {
        switch kind {
        case .primary: return Theme.Colors.onAccent
        case .ghost: return Theme.Colors.paper
        case .danger: return Theme.Colors.bad
        case .plain: return Theme.Colors.paperDim
        }
    }

    private var background: Color {
        switch kind {
        case .primary: return Theme.Colors.accent
        case .ghost: return Theme.Colors.cardAlt
        case .danger: return Theme.Colors.badSoft
        case .plain: return .clear
        }
    }
}

extension ButtonStyle where Self == RaginiButtonStyle {
    static func ragini(_ kind: RaginiButtonStyle.Kind, busy: Bool = false, wide: Bool = true) -> RaginiButtonStyle {
        RaginiButtonStyle(kind: kind, busy: busy, wide: wide)
    }
}

/// Inline message box. Tones: `.bad` for errors, `.warn` for notices.
struct Callout: View {
    let text: String
    var tone: Tone = .bad

    init(_ text: String, tone: Tone = .bad) {
        self.text = text
        self.tone = tone
    }

    var body: some View {
        Text(text)
            .font(Theme.Fonts.sans(13))
            .foregroundStyle(tone == .bad ? Color(hex: 0xFF96A1) : tone.foreground)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(Theme.Spacing.md)
            .surface(tone.background, radius: Theme.Radius.sm,
                     border: tone.foreground.opacity(0.25), lineWidth: 1)
            .transition(.expand)
    }
}
