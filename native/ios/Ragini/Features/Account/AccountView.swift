import SwiftUI

struct AccountView: View {
    @Environment(AppModel.self) private var model
    @Environment(Router.self) private var router
    /// The sign-in reply has no last-login time, so the user is read again.
    @State private var me = Loader<User>()
    @State private var backup = ServerAction()
    @State private var notice: OwnerNotice?
    @State private var showPassword = false
    @State private var passwordChanged = false
    @State private var confirmSignOut = false

    var body: some View {
        Screen(title: "Account") {
            userCard
            ConnectionCard()
            if model.isOwner { ownerCard }
            securityCard
            Text("Ragini Diagnostic · v\(Self.version)")
                .textStyle(.mute)
                .frame(maxWidth: .infinity)
        }
        .task { await me.load { try await model.api.auth.me() } }
        .modalSheet(isPresented: $showPassword, title: passwordChanged ? "Password changed" : "Change password") {
            ChangePasswordForm(changed: $passwordChanged) { showPassword = false }
        }
        .onChange(of: showPassword) { _, shown in
            // The server has ended this user's sessions: sign out here too.
            if !shown, passwordChanged { model.logout() }
        }
        .alert("Sign out?", isPresented: $confirmSignOut) {
            Button("Cancel", role: .cancel) {}
            Button("Sign out", role: .destructive) { model.logout() }
        } message: {
            Text("You'll need to sign back in to use the app.")
        }
        .errorAlert("Backup failed", backup)
        .ownerNoticeAlert($notice)
    }

    private var userCard: some View {
        Card {
            Text("Signed in as").textStyle(.label)
            Text(model.user?.displayName ?? "").textStyle(.h2).padding(.top, Theme.Spacing.sm)
            Text("@\(model.user?.username ?? "")  ·  \(model.user?.role.rawValue ?? "")")
                .textStyle(.dim).padding(.top, 2)
            if let last = me.value?.lastLoginAt ?? model.user?.lastLoginAt, !last.isEmpty {
                Text("Last login: \(last)")
                    .font(Theme.Fonts.sans(11)).foregroundStyle(Theme.Colors.paperDim)
                    .padding(.top, 6)
            }
        }
    }

    private var ownerCard: some View {
        Card {
            Text("Owner actions").textStyle(.label)
            VStack(alignment: .leading, spacing: Theme.Spacing.sm) {
                Button("↓ Backup database now") { Task { await runBackup() } }
                    .buttonStyle(.ragini(.ghost, busy: backup.isRunning))
                    .disabled(backup.isRunning)
                Button("⚠ Agent sync & failures") { router.open(.ownerAgents) }
                    .buttonStyle(.ragini(.ghost))
                Text("Restore, user management and the audit log are in the owner tools menu on Home.")
                    .font(Theme.Fonts.sans(11)).foregroundStyle(Theme.Colors.paperDim)
            }
            .padding(.top, Theme.Spacing.md)
        }
    }

    private var securityCard: some View {
        Card {
            Text("Security").textStyle(.label)
            VStack(spacing: Theme.Spacing.sm) {
                Button("Change password") { showPassword = true }.buttonStyle(.ragini(.ghost))
                Button("Sign out") { confirmSignOut = true }.buttonStyle(.ragini(.danger))
            }
            .padding(.top, Theme.Spacing.md)
        }
    }

    private func runBackup() async {
        if await backup.run({ try await model.api.backups.run() }) {
            notice = OwnerNotice(title: "Backup", message: "Backup completed.")
        }
    }

    private static let version =
        Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "?"
}

private struct ChangePasswordForm: View {
    @Environment(AppModel.self) private var model
    @Binding var changed: Bool
    let close: () -> Void
    @State private var current = ""
    @State private var new = ""
    @State private var confirm = ""
    @State private var change = ServerAction()

    private var canSubmit: Bool {
        !current.isEmpty && new.count >= 8 && new == confirm && !change.isRunning
    }

    var body: some View {
        if changed {
            Text("Sign back in with your new password.").textStyle(.body)
            Button("OK", action: close).buttonStyle(.ragini(.primary))
        } else {
            Field("Current password") {
                PasswordInput(text: $current, placeholder: "••••••••").textContentType(.password)
            }
            Field("New password (min 8 chars)") {
                PasswordInput(text: $new).textContentType(.newPassword)
            }
            Field("Confirm new password") {
                PasswordInput(text: $confirm).textContentType(.newPassword)
            }
            if let error = change.error { Callout(error) }
            if !new.isEmpty, new != confirm { Callout("Passwords don't match.") }
            HStack(spacing: Theme.Spacing.sm) {
                Button("Cancel", action: close)
                    .buttonStyle(.ragini(.ghost))
                    .disabled(change.isRunning)
                Button("Change password") { Task { await submit() } }
                    .buttonStyle(.ragini(.primary, busy: change.isRunning))
                    .disabled(!canSubmit)
            }
            .interactiveDismissDisabled(change.isRunning)
        }
    }

    private func submit() async {
        let done = await change.run {
            try await model.api.auth.changePassword(current: current, new: new)
        }
        if done { changed = true }
    }
}
