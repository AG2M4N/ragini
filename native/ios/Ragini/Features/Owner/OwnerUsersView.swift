import SwiftUI

struct OwnerUsersView: View {
    @Environment(AppModel.self) private var model
    @State private var users = Loader<[User]>("users")
    @State private var showNew = false
    @State private var editing: User?

    var body: some View {
        Screen(title: "Users",
               crumb: users.value.map { "\($0.count) accounts" } ?? "Loading",
               onRefresh: load) {
            Button("+ New") { showNew = true }.buttonStyle(.ownerCompact(.primary))
        } content: {
            LoadStateView(users) { await load() }
            ForEach(Array((users.value ?? []).enumerated()), id: \.element.id) { i, user in
                card(user).entrance(i).transition(.opacity)
            }
        }
        .animation(Motion.standard, value: users.value)
        .loads { await load() }
        .modalSheet(isPresented: $showNew, title: "New user") {
            NewUserForm { created in
                showNew = false
                if created { Task { await load() } }
            }
        }
        .modalSheet(item: $editing, title: "Edit user") { user in
            EditUserForm(user: user) { saved in
                editing = nil
                if saved { Task { await load() } }
            }
        }
    }

    private func card(_ user: User) -> some View {
        Card {
            HStack(spacing: Theme.Spacing.sm) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(user.displayName)
                        .font(Theme.Fonts.serif(17)).foregroundStyle(Theme.Colors.paper)
                    meta("@\(user.username)")
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                VStack(alignment: .trailing, spacing: 4) {
                    Badge(user.role.rawValue, tone: user.role == .owner ? .accent : .neutral)
                    if user.active == false { Badge("inactive", tone: .bad) }
                }
            }
            HStack(spacing: Theme.Spacing.sm) {
                if let last = user.lastLoginAt, !last.isEmpty { meta("Last login: \(last)") }
                Spacer(minLength: 0)
                Button("Edit") { editing = user }
                    .buttonStyle(.ownerCompact(.ghost))
                    .accessibilityLabel("Edit \(user.username)")
            }
            .padding(.top, Theme.Spacing.sm)
        }
    }

    private func meta(_ text: String) -> some View {
        Text(text).font(Theme.Fonts.sans(12)).foregroundStyle(Theme.Colors.paperMute)
    }

    private func load() async {
        await users.load { try await model.api.users.list() }
    }
}

private struct NewUserForm: View {
    @Environment(AppModel.self) private var model
    /// Called with true when the user was created.
    let close: (Bool) -> Void
    @State private var username = ""
    @State private var fullName = ""
    @State private var password = ""
    @State private var role = UserRole.staff
    @State private var create = ServerAction()

    var body: some View {
        Field("Username") {
            TextInput(text: $username)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
        }
        Field("Full name") {
            TextInput(text: $fullName).textInputAutocapitalization(.words)
        }
        Field("Password (min 8 chars)") {
            PasswordInput(text: $password).textContentType(.newPassword)
        }
        Field("Role") { RolePicker(role: $role) }
        if let error = create.error { Callout(error) }
        HStack(spacing: Theme.Spacing.sm) {
            Button("Cancel") { close(false) }
                .buttonStyle(.ragini(.ghost))
                .disabled(create.isRunning)
            Button("Create") { Task { await submit() } }
                .buttonStyle(.ragini(.primary, busy: create.isRunning))
                .disabled(username.isEmpty || password.count < 8 || create.isRunning)
        }
        .interactiveDismissDisabled(create.isRunning)
    }

    private func submit() async {
        let body = NewUser(username: username, password: password, role: role,
                           fullName: fullName.isEmpty ? nil : fullName)
        if await create.run({ try await model.api.users.create(body) }) { close(true) }
    }
}

/// Role, name, active and password reset. The old phone app had no such form;
/// wording and rules are those of the web app's Users page.
private struct EditUserForm: View {
    @Environment(AppModel.self) private var model
    let user: User
    /// Called with true when changes were saved.
    let close: (Bool) -> Void
    @State private var fullName: String
    @State private var role: UserRole
    @State private var active: Bool
    @State private var newPassword = ""
    @State private var save = ServerAction()

    init(user: User, close: @escaping (Bool) -> Void) {
        self.user = user
        self.close = close
        _fullName = State(initialValue: user.fullName ?? "")
        _role = State(initialValue: user.role)
        _active = State(initialValue: user.active != false)
    }

    var body: some View {
        Text("@\(user.username)").textStyle(.dim)
        Field("Full name") {
            TextInput(text: $fullName).textInputAutocapitalization(.words)
        }
        Field("Role") { RolePicker(role: $role) }
        Toggle("Active", isOn: $active)
            .font(Theme.Fonts.sans(14))
            .foregroundStyle(Theme.Colors.paper)
            .tint(Theme.Colors.accent)
        Field("Reset password (leave blank to keep)") {
            PasswordInput(text: $newPassword, placeholder: "New password (min 8 chars)")
                .textContentType(.newPassword)
        }
        if let error = save.error { Callout(error) }
        HStack(spacing: Theme.Spacing.sm) {
            Button("Cancel") { close(false) }
                .buttonStyle(.ragini(.ghost))
                .disabled(save.isRunning)
            Button("Save") { Task { await submit() } }
                .buttonStyle(.ragini(.primary, busy: save.isRunning))
                .disabled((!newPassword.isEmpty && newPassword.count < 8) || save.isRunning)
        }
        .interactiveDismissDisabled(save.isRunning)
    }

    private func submit() async {
        let body = UserUpdate(role: role, fullName: fullName, active: active,
                              password: newPassword.isEmpty ? nil : newPassword)
        guard await save.run({ try await model.api.users.update(user.id, body) }) else { return }
        // Keep this phone's stored copy of the signed-in user current.
        if user.id == model.user?.id { await model.reloadUser() }
        close(true)
    }
}

private struct RolePicker: View {
    @Binding var role: UserRole

    var body: some View {
        HStack(spacing: Theme.Spacing.sm) {
            pill("Staff", .staff)
            pill("Owner", .owner)
        }
    }

    private func pill(_ title: String, _ value: UserRole) -> some View {
        let on = role == value
        return Button { role = value } label: {
            Text(title)
                .font(Theme.Fonts.sans(13, on ? .semibold : .regular))
                .foregroundStyle(on ? Theme.Colors.accent2 : Theme.Colors.paper2)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 12)
                .surface(on ? Theme.Colors.accentSoft : Theme.Colors.cardAlt, radius: Theme.Radius.sm,
                         border: on ? .clear : Theme.Colors.border2, lineWidth: 1)
                .contentShape(Rectangle())
        }
        .buttonStyle(.press)
        .accessibilityAddTraits(on ? .isSelected : [])
    }
}
