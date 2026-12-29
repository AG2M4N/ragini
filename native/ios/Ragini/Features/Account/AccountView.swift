import SwiftUI

struct AccountView: View {
    @Environment(AppModel.self) private var model
    @Environment(Router.self) private var router
    /// The sign-in reply has no last-login time, so the user is read again.
    @State private var me = Loader<User>("me")
    @State private var backup = ServerAction()
    @State private var notice: OwnerNotice?
    @State private var showPassword = false
    @State private var passwordChanged = false
    @State private var confirmSignOut = false

    var body: some View {
        Screen(title: "Account") {
            profile.entrance(0)
            ConnectionCard().entrance(1)
            if model.isOwner { ownerTools.entrance(2) }
            securityCard.entrance(3)
            Text("Ragini Diagnostic · v\(Self.version)")
                .textStyle(.mute)
                .frame(maxWidth: .infinity)
        }
        .loads { await me.load { try await model.api.auth.me() } }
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

    private var profile: some View {
        let white = Theme.Colors.paper
        let isOwner = model.user?.role == .owner
        return ColorBlock(color: Theme.Colors.violet) {
            HStack(alignment: .top, spacing: 14) {
                Text(Avatar.initials(model.user?.displayName))
                    .font(Theme.Fonts.serif(22))
                    .foregroundStyle(white)
                    .lineLimit(1)
                    .minimumScaleFactor(0.6)
                    .frame(width: 56, height: 56)
                    .background(Theme.Colors.bg.opacity(0.25), in: Circle())
                    .accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 0) {
                    Text(model.user?.displayName ?? "")
                        .font(Theme.Fonts.serif(24)).tracking(-0.3)
                        .foregroundStyle(white)
                        .fixedSize(horizontal: false, vertical: true)
                    Text("@\(model.user?.username ?? "")")
                        .font(Theme.Fonts.mono(12))
                        .foregroundStyle(white.opacity(0.9))
                        .padding(.top, 3)
                    BlockPill(isOwner ? "OWNER" : "STAFF", fill: isOwner ? Theme.Colors.accent : white.opacity(0.2),
                              color: isOwner ? Theme.Colors.onAccent : white)
                        .padding(.top, Theme.Spacing.md)
                    if let last = me.value?.lastLoginAt ?? model.user?.lastLoginAt, !last.isEmpty {
                        Text("Last login: \(last)")
                            .font(Theme.Fonts.sans(12)).foregroundStyle(white.opacity(0.9))
                            .padding(.top, Theme.Spacing.md)
                            .transition(.opacity)
                    }
                }
                .animation(Motion.standard, value: me.value?.lastLoginAt)
            }
        }
    }

    // MARK: Owner tools

    private struct Tool {
        let title: String
        let caption: String
        let symbol: String
        let color: Color
        var iconColor = Theme.Colors.onAccent
        /// nil: the tile makes a backup.
        var route: Route?
    }

    private static let tools = [
        Tool(title: "Backup now", caption: "Save a snapshot", symbol: "arrow.down.circle", color: Theme.Colors.mint),
        Tool(title: "Agents", caption: "Sync and failures", symbol: "arrow.triangle.2.circlepath",
             color: Theme.Colors.violet, route: .ownerAgents),
        Tool(title: "Users", caption: "Staff and owners", symbol: "person.2", color: Theme.Colors.indigo,
             iconColor: Theme.Colors.paper, route: .ownerUsers),
        Tool(title: "Agent keys", caption: "Reception PC keys", symbol: "key", color: Theme.Colors.accent,
             route: .ownerAgentKeys),
        Tool(title: "Audit log", caption: "Who did what", symbol: "list.bullet.rectangle", color: Theme.Colors.rose,
             route: .ownerAudit),
        Tool(title: "Backups", caption: "View and restore", symbol: "externaldrive", color: Theme.Colors.mint,
             route: .ownerBackups),
        Tool(title: "Config", caption: "Server settings", symbol: "gearshape", color: Theme.Colors.violet,
             route: .ownerConfig),
    ]

    private var ownerTools: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("Owner tools").textStyle(.label).padding(.top, Theme.Spacing.sm)
            ForEach(Array(stride(from: 0, to: Self.tools.count, by: 2)), id: \.self) { i in
                HStack(spacing: 10) {
                    tile(Self.tools[i])
                    if i + 1 < Self.tools.count {
                        tile(Self.tools[i + 1])
                    } else {
                        Color.clear.frame(maxWidth: .infinity, maxHeight: 0)
                    }
                }
                .fixedSize(horizontal: false, vertical: true)
            }
        }
    }

    private func tile(_ tool: Tool) -> some View {
        let busy = tool.route == nil && backup.isRunning
        return Button {
            if let route = tool.route { router.open(route) } else { Task { await runBackup() } }
        } label: {
            HStack(spacing: 10) {
                Image(systemName: tool.symbol)
                    .font(.system(size: 17, weight: .semibold))
                    .foregroundStyle(tool.iconColor)
                    .opacity(busy ? 0 : 1)
                    .overlay { if busy { ProgressView().tint(tool.iconColor).transition(.opacity) } }
                    .animation(Motion.standard, value: busy)
                    .frame(width: 36, height: 36)
                    .background(tool.color, in: RoundedRectangle(cornerRadius: Theme.Radius.sm, style: .continuous))
                    .accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 2) {
                    Text(tool.title).font(Theme.Fonts.sans(15, .semibold)).foregroundStyle(Theme.Colors.paper)
                    Text(tool.caption).font(Theme.Fonts.sans(11)).foregroundStyle(Theme.Colors.paperDim)
                }
                .multilineTextAlignment(.leading)
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .padding(Theme.Spacing.md)
            .frame(maxWidth: .infinity, minHeight: 88, maxHeight: .infinity)
        }
        .buttonStyle(TileStyle())
        .disabled(busy)
    }

    private struct TileStyle: ButtonStyle {
        func makeBody(configuration: Configuration) -> some View {
            configuration.label
                .surface(configuration.isPressed ? Theme.Colors.cardAlt : Theme.Colors.card, radius: Theme.Radius.lg,
                         border: configuration.isPressed ? Theme.Colors.border2 : Theme.Colors.border)
                .contentShape(Rectangle())
                .modifier(PressEffect(pressed: configuration.isPressed))
        }
    }

    // MARK: Security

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
