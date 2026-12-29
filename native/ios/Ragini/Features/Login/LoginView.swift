import SwiftUI

struct LoginView: View {
    @Environment(AppModel.self) private var model
    @State private var username = ""
    @State private var password = ""
    @State private var error: String?
    /// How often the server refused the sign-in: each time the form shakes.
    @State private var refusals = 0.0
    @State private var busy = false
    @State private var showConflict = false
    @State private var showForgot = false
    @State private var canRecover = false
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @FocusState private var usernameFocused: Bool
    @FocusState private var passwordFocused: Bool

    var body: some View {
        GeometryReader { g in
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    brand.padding(.bottom, Theme.Spacing.xl).entrance(0)
                    if !model.connection.isReady {
                        ConnectionStatus()
                            .padding(Theme.Spacing.xl)
                            .surface(radius: Theme.Radius.lg)
                            .padding(.bottom, Theme.Spacing.lg)
                            .entrance(1)
                            .transition(.expand)
                    }
                    form.modifier(Shake(count: refusals)).entrance(2)
                    footer.padding(.top, Theme.Spacing.xxl).entrance(3)
                }
                .padding(Theme.Spacing.lg)
                .frame(maxWidth: 480)
                .frame(maxWidth: .infinity, minHeight: g.size.height)
                .animation(Motion.standard, value: model.connection.phase)
                .animation(Motion.standard, value: error)
                .animation(Motion.standard, value: canRecover)
            }
            .scrollBounceBehavior(.basedOnSize)
            .scrollDismissesKeyboard(.interactively)
        }
        .background(Theme.Colors.bg.ignoresSafeArea())
        .task(id: model.connection.isReady) {
            guard model.connection.isReady else { return }
            canRecover = (try? await model.api.auth.recoveryStatus().configured) ?? canRecover
        }
        .modalSheet(isPresented: $showConflict, title: "Already signed in elsewhere") { conflict }
        .modalSheet(isPresented: $showForgot, title: "Reset your password",
                    subtitle: "Enter your username, the recovery password from your safe, and a new password.") {
            ForgotPasswordForm(username: username) { showForgot = false }
        }
    }

    // MARK: Pieces

    private var brand: some View {
        HStack(spacing: 12) {
            Text("रा")
                .font(Theme.Fonts.serif(20)).italic()
                .foregroundStyle(Theme.Colors.accent)
                .frame(width: 40, height: 40)
                .surface(Theme.Colors.cardAlt, radius: 10, border: Theme.Colors.border2)
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 2) {
                Text("Ragini Diagnostic")
                    .font(Theme.Fonts.serif(17)).tracking(-0.2)
                    .foregroundStyle(Theme.Colors.paper)
                Text("Established 2007 · Sigra, Varanasi")
                    .font(Theme.Fonts.sans(10.5, .medium)).tracking(1.1).textCase(.uppercase)
                    .foregroundStyle(Theme.Colors.paperMute)
            }
        }
    }

    private var form: some View {
        VStack(alignment: .leading, spacing: 0) {
            Text("Sign in").textStyle(.label).padding(.bottom, Theme.Spacing.xs)
            Text("Welcome back.")
                .font(Theme.Fonts.serif(26)).tracking(-0.6)
                .foregroundStyle(Theme.Colors.paper)
            Text("Use your clinic account to continue.")
                .font(Theme.Fonts.sans(13)).foregroundStyle(Theme.Colors.paperDim)
                .padding(.top, 4)

            if let notice = model.loginNotice, error == nil {
                Callout(notice, tone: .warn).padding(.top, Theme.Spacing.md)
            }

            Field("Username") {
                TextInput(text: $username, placeholder: "admin")
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .textContentType(.username)
                    .focused($usernameFocused)
                    .submitLabel(.next)
                    .onSubmit { passwordFocused = true }
            }
            .padding(.top, Theme.Spacing.md)

            Field("Password") {
                PasswordInput(text: $password, placeholder: "••••••••", focus: $passwordFocused)
                    .textContentType(.password)
                    .submitLabel(.go)
                    .onSubmit { submit() }
            }
            .padding(.top, Theme.Spacing.md)

            if let error { Callout(error).padding(.top, Theme.Spacing.md) }

            Button("Sign in") { submit() }
                .buttonStyle(.ragini(.primary, busy: busy))
                .disabled(!canSubmit)
                .padding(.top, Theme.Spacing.lg)

            if canRecover {
                Button("Forgot password?") { showForgot = true }
                    .font(Theme.Fonts.sans(13))
                    .foregroundStyle(Theme.Colors.accent)
                    .buttonStyle(.press)
                    .frame(maxWidth: .infinity)
                    .padding(.top, Theme.Spacing.lg)
            }
        }
        .padding(Theme.Spacing.xl)
        .surface(radius: Theme.Radius.lg)
    }

    private var footer: some View {
        VStack(spacing: 4) {
            Text("Internal system · Clinic network only").textStyle(.mute)
            Text(model.connection.serverAddress.replacing(#/^https?:\/\//#, with: ""))
                .font(Theme.Fonts.mono(11)).foregroundStyle(Theme.Colors.paperMute)
                .multilineTextAlignment(.center)
            // While not connected, ConnectionStatus above shows all this.
            if let route = model.connection.route {
                Badge("Connected · \(route.label)", tone: .good, dot: true).padding(.top, 6)
                // Which Tailscale network this phone joined: signing in to
                // another one would leave the clinic server unreachable.
                if route == .tailscale, let identity = model.connection.tailscaleIdentity {
                    Text("Tailscale: \(identity)").textStyle(.mute).multilineTextAlignment(.center)
                }
                ConnectionModeMenu().padding(.top, 6)
            }
        }
        .frame(maxWidth: .infinity)
    }

    private var conflict: some View {
        Group {
            Text("This account is currently signed in on another device. Continue here "
                + "and that device will be signed out immediately.")
                .font(Theme.Fonts.sans(13)).foregroundStyle(Theme.Colors.paperDim)
            HStack(spacing: Theme.Spacing.sm) {
                Button("Cancel") { showConflict = false }
                    .buttonStyle(.ragini(.plain))
                Button("Continue here") {
                    showConflict = false
                    Task { await login(force: true) }
                }
                .buttonStyle(.ragini(.primary))
                .disabled(busy)
            }
        }
    }

    // MARK: Signing in

    private var canSubmit: Bool {
        !busy && !username.isEmpty && !password.isEmpty && model.connection.isReady
    }

    private func submit() {
        guard canSubmit else { return }
        usernameFocused = false
        passwordFocused = false
        Task { await login(force: false) }
    }

    private func login(force: Bool) async {
        busy = true
        error = nil
        defer { busy = false }
        do {
            try await model.login(username: username, password: password, force: force)
        } catch let e as APIError where e.status == 409 {
            showConflict = true // in use on another device: ask before kicking it
        } catch let e as APIError where e.status == 401 {
            error = "Incorrect username or password"
            refused()
        } catch {
            self.error = "Sign in failed: \(error.localizedDescription)"
            refused()
        }
    }

    private func refused() {
        UINotificationFeedbackGenerator().notificationOccurred(.error)
        guard !reduceMotion else { return }
        withAnimation(.linear(duration: 0.4)) { refusals += 1 }
    }
}

/// Resets a password with the clinic's recovery password.
private struct ForgotPasswordForm: View {
    @Environment(AppModel.self) private var model
    @State var username: String
    let close: () -> Void
    @State private var recovery = ""
    @State private var new = ""
    @State private var confirm = ""
    @State private var done = false
    @State private var reset = ServerAction()

    private var canSubmit: Bool {
        !username.isEmpty && !recovery.isEmpty && new.count >= 8 && new == confirm && !reset.isRunning
    }

    var body: some View {
        if done {
            Callout("✓ Your password has been reset. Please sign in with your new password.", tone: .good)
            Button("OK", action: close).buttonStyle(.ragini(.primary))
        } else {
            Field("Your username") {
                TextInput(text: $username)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .textContentType(.username)
            }
            Field("Recovery password") { PasswordInput(text: $recovery) }
            Field("New password (min 8 chars)") {
                PasswordInput(text: $new).textContentType(.newPassword)
            }
            Field("Confirm new password") {
                PasswordInput(text: $confirm).textContentType(.newPassword)
            }
            if !new.isEmpty, new != confirm { Callout("Passwords don't match.") }
            if let error = reset.error { Callout(error) }
            HStack(spacing: Theme.Spacing.sm) {
                Button("Cancel", action: close).buttonStyle(.ragini(.plain))
                Button("Reset password") {
                    Task {
                        done = await reset.run {
                            try await model.api.auth.recover(username: username, recoveryPassword: recovery,
                                                             newPassword: new)
                        }
                    }
                }
                .buttonStyle(.ragini(.primary, busy: reset.isRunning))
                .disabled(!canSubmit)
            }
        }
    }
}
