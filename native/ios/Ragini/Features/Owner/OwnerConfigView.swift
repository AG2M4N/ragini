import SwiftUI

struct OwnerConfigView: View {
    @Environment(AppModel.self) private var model
    @State private var recovery = Loader<RecoveryStatus>("recovery")
    @State private var config = Loader<[String: JSONValue]>("config")
    @State private var editingRecovery = false
    @State private var notice: OwnerNotice?

    var body: some View {
        Screen(title: "Config", crumb: "Server settings + rescue password", onRefresh: load) {
            recoveryCard.entrance(0)
            LoadStateView(config, retry: loadConfig) { SkeletonCard(lines: 8).loadingShimmer() }
            if let values = config.value { configCard(values).entrance(1).transition(.opacity) }
        }
        .animation(Motion.standard, value: editingRecovery)
        .animation(Motion.standard, value: recovery.value?.configured)
        .loads { await load() }
        .ownerNoticeAlert($notice)
    }

    // MARK: Recovery password

    private var recoveryCard: some View {
        Card {
            HStack(alignment: .top, spacing: Theme.Spacing.sm) {
                VStack(alignment: .leading, spacing: 4) {
                    cardTitle("Recovery password")
                    cardText("A second \"rescue\" password. Any user who forgets their login can "
                        + "reset their own password using this from the Login screen. Store "
                        + "it somewhere safe — sealed envelope, password manager, etc.")
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                if let status = recovery.value {
                    Badge(status.configured ? "✓ Set" : "Not set", tone: status.configured ? .good : .warn)
                }
            }
            if let error = recovery.error { Callout(error).padding(.top, Theme.Spacing.md) }

            if editingRecovery {
                Hairline().padding(.vertical, Theme.Spacing.md)
                RecoveryForm { saved in
                    editingRecovery = false
                    guard saved else { return }
                    notice = OwnerNotice(title: "Saved", message: "Recovery password saved. Keep it somewhere safe.")
                    Task { await loadRecovery() }
                }
            } else {
                Button(recovery.value?.configured == true ? "Change recovery password" : "Set recovery password") {
                    editingRecovery = true
                }
                .buttonStyle(.ragini(.ghost))
                .padding(.top, Theme.Spacing.md)
            }
        }
    }

    // MARK: Read-only config

    private func configCard(_ values: [String: JSONValue]) -> some View {
        Card {
            cardTitle("Server config")
            cardText("Read-only here. Edit on the desktop web app for full controls.")
                .padding(.top, 4)
                .padding(.bottom, Theme.Spacing.md)
            ForEach(values.sorted { $0.key < $1.key }, id: \.key) { key, value in
                Hairline()
                VStack(alignment: .leading, spacing: 2) {
                    Text(key).font(Theme.Fonts.mono(11)).foregroundStyle(Theme.Colors.paperMute)
                    Text(value.displayString)
                        .font(Theme.Fonts.sans(13)).foregroundStyle(Theme.Colors.paper2)
                        .lineLimit(2)
                }
                .padding(.vertical, Theme.Spacing.sm)
                .accessibilityElement(children: .combine)
            }
        }
    }

    private func cardTitle(_ text: String) -> some View {
        Text(text).font(Theme.Fonts.serif(17)).foregroundStyle(Theme.Colors.paper)
            .accessibilityAddTraits(.isHeader)
    }

    private func cardText(_ text: String) -> some View {
        Text(text).font(Theme.Fonts.sans(12.5)).lineSpacing(3).foregroundStyle(Theme.Colors.paperDim)
    }

    // MARK: Server

    private func load() async {
        async let status: Void = loadRecovery()
        async let values: Void = loadConfig()
        _ = await (status, values)
    }

    private func loadRecovery() async {
        await recovery.load { try await model.api.auth.recoveryStatus() }
    }

    private func loadConfig() async {
        await config.load { try await model.api.config.get() }
    }
}

private struct RecoveryForm: View {
    @Environment(AppModel.self) private var model
    /// Called with true when the password was saved.
    let close: (Bool) -> Void
    @State private var current = ""
    @State private var recovery = ""
    @State private var confirm = ""
    @State private var save = ServerAction()

    private var canSubmit: Bool {
        !current.isEmpty && recovery.count >= 12 && recovery == confirm && !save.isRunning
    }

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Spacing.md) {
            Field("Your current login password") {
                PasswordInput(text: $current).textContentType(.password)
            }
            Field("New recovery password (min 12 chars)") {
                PasswordInput(text: $recovery).textContentType(.newPassword)
            }
            Field("Confirm") {
                PasswordInput(text: $confirm).textContentType(.newPassword)
            }
            if !recovery.isEmpty, recovery != confirm { Callout("Recovery passwords don't match.") }
            HStack(spacing: Theme.Spacing.sm) {
                Button("Cancel") { close(false) }
                    .buttonStyle(.ragini(.ghost))
                    .disabled(save.isRunning)
                Button("Save") { Task { await submit() } }
                    .buttonStyle(.ragini(.primary, busy: save.isRunning))
                    .disabled(!canSubmit)
            }
        }
        .errorAlert("Failed", save)
    }

    private func submit() async {
        let saved = await save.run {
            try await model.api.auth.setRecovery(currentPassword: current, newRecoveryPassword: recovery)
        }
        if saved { close(true) }
    }
}
