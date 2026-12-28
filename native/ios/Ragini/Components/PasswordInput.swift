import SwiftUI

/// Password field with a show/hide eye, already styled as an input box.
/// `.submitLabel`, `.onSubmit` and `.textContentType` applied to it reach the
/// field inside; for focus pass a `@FocusState` Bool as `focus: $passwordFocused`.
struct PasswordInput: View {
    @Binding var text: String
    var placeholder = ""
    var focus: FocusState<Bool>.Binding?
    @State private var show = false
    @FocusState private var ownFocus: Bool

    var body: some View {
        ZStack {
            if show {
                TextField("", text: $text, prompt: prompt).focused(focused)
            } else {
                SecureField("", text: $text, prompt: prompt).focused(focused)
            }
        }
        .textInputAutocapitalization(.never)
        .autocorrectionDisabled()
        .padding(.trailing, 32)
        .inputBox()
        .overlay(alignment: .trailing) {
            Button(action: toggle) {
                Image(systemName: show ? "eye.slash" : "eye")
                    .font(.system(size: 15))
                    .foregroundStyle(show ? Theme.Colors.accent : Theme.Colors.paperDim)
                    .frame(width: 44, height: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(show ? "Hide password" : "Show password")
        }
    }

    private var focused: FocusState<Bool>.Binding { focus ?? $ownFocus }

    /// Swapping the fields drops the keyboard, so hand the focus over.
    private func toggle() {
        let wasFocused = focused.wrappedValue
        show.toggle()
        if wasFocused { Task { focused.wrappedValue = true } }
    }

    private var prompt: Text { Text(placeholder).foregroundStyle(Theme.Colors.paperMute) }
}
