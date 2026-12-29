import SwiftUI
import UIKit

struct OwnerAgentKeysView: View {
    @Environment(AppModel.self) private var model
    @State private var keys = Loader<[AgentKey]>("agent-keys")
    @State private var showNew = false
    /// The key just generated. One sheet shows the form and then this, so the
    /// only sight of the key cannot be lost between two sheets.
    @State private var created: NewAgentKey?
    @State private var revoking: AgentKey?
    @State private var revoke = ServerAction()

    var body: some View {
        Screen(title: "Agent Keys",
               crumb: keys.value.map { "\($0.count) agents" } ?? "Loading",
               onRefresh: load) {
            Button("+ New") { showNew = true }.buttonStyle(.ownerCompact(.primary))
        } content: {
            Text("Plaintext keys are shown only at creation time. Copy into each agent's \(configFile) immediately.")
                .textStyle(.dim)
            LoadStateView(keys) { await load() }
            ForEach(Array((keys.value ?? []).enumerated()), id: \.element.id) { i, key in
                card(key).entrance(i).transition(.opacity)
            }
        }
        .animation(Motion.standard, value: keys.value?.map(\.id))
        .polling(every: 30) { await load() }
        .modalSheet(isPresented: $showNew,
                    title: created == nil ? "New agent key" : "Key generated — save it now") {
            if let created {
                CreatedKeyView(key: created) { showNew = false }
                    .onDisappear { self.created = nil }
            } else {
                NewKeyForm(cancel: { showNew = false }, onCreated: {
                    created = $0
                    Task { await load() }
                })
            }
        }
        .alert("Revoke this agent key?", isPresented: $revoking.ownerIsPresent(), presenting: revoking) { key in
            Button("Cancel", role: .cancel) {}
            Button("Revoke", role: .destructive) {
                Task {
                    if await revoke.run({ try await model.api.agentKeys.revoke(agentId: key.agentId) }) {
                        await load()
                    }
                }
            }
        } message: { key in
            Text("\(key.agentId) will no longer be able to POST records or reports.")
        }
        .errorAlert("Failed", revoke)
    }

    private var configFile: Text {
        Text(verbatim: "config.json").font(Theme.Fonts.mono(12)).foregroundStyle(Theme.Colors.paper2)
    }

    private func card(_ key: AgentKey) -> some View {
        Card {
            HStack(alignment: .top, spacing: Theme.Spacing.sm) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(key.agentId)
                        .font(Theme.Fonts.serif(16)).foregroundStyle(Theme.Colors.paper)
                    if let description = key.description, !description.isEmpty { meta(description) }
                    HStack(spacing: Theme.Spacing.md) {
                        if key.active {
                            OwnerOnlineBadge(online: ownerAgentIsOnline(key.lastSeenAt))
                        } else {
                            Badge("Revoked", tone: .bad)
                        }
                        if let seen = key.lastSeenAt, !seen.isEmpty { meta("seen \(relativeTime(seen))") }
                    }
                    .padding(.top, Theme.Spacing.sm)
                    if let ip = key.lastSeenIp, !ip.isEmpty {
                        Text(ip).font(Theme.Fonts.mono(12)).foregroundStyle(Theme.Colors.paperMute)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                if key.active {
                    Button("Revoke") { revoking = key }
                        .buttonStyle(.ownerCompact(.danger))
                        .disabled(revoke.isRunning)
                        .accessibilityLabel("Revoke \(key.agentId)")
                }
            }
        }
    }

    private func meta(_ text: String) -> some View {
        Text(text).font(Theme.Fonts.sans(12)).foregroundStyle(Theme.Colors.paperMute)
    }

    private func load() async {
        await keys.load { try await model.api.agentKeys.list() }
    }
}

private struct NewKeyForm: View {
    @Environment(AppModel.self) private var model
    let cancel: () -> Void
    let onCreated: (NewAgentKey) -> Void
    @State private var agentId = ""
    @State private var description = ""
    @State private var create = ServerAction()

    var body: some View {
        Field("Agent ID") {
            TextInput(text: $agentId, placeholder: "agent-pc-1")
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
        }
        Field("Description (optional)") {
            TextInput(text: $description, placeholder: "Reception desk 1")
        }
        if let error = create.error { Callout(error) }
        HStack(spacing: Theme.Spacing.sm) {
            Button("Cancel", action: cancel)
                .buttonStyle(.ragini(.ghost))
                .disabled(create.isRunning)
            Button("Generate") { Task { await submit() } }
                .buttonStyle(.ragini(.primary, busy: create.isRunning))
                .disabled(agentId.count < 2 || create.isRunning)
        }
        // Closing now would lose the key that is on its way.
        .interactiveDismissDisabled(create.isRunning)
    }

    private func submit() async {
        await create.run {
            onCreated(try await model.api.agentKeys.create(
                agentId: agentId, description: description.isEmpty ? nil : description))
        }
    }
}

private struct CreatedKeyView: View {
    let key: NewAgentKey
    let close: () -> Void
    @State private var copied = false

    var body: some View {
        Callout("⚠ This is the only time the plaintext key will be shown. Copy it now.", tone: .warn)
        Field("Agent ID") { code(key.agentId) }
        Field("API Key") {
            code(key.apiKey)
            Button(copied ? "✓ Copied" : "Copy API key") {
                UIPasteboard.general.string = key.apiKey
                copied = true
            }
            .buttonStyle(.ragini(.primary))
            .padding(.top, 2)
            .task(id: copied) {
                guard copied, (try? await Task.sleep(for: .seconds(2))) != nil else { return }
                copied = false
            }
        }
        Button("I've saved it", action: close)
            .buttonStyle(.ragini(.ghost))
            // Only the button closes this: a stray swipe would lose the key.
            .interactiveDismissDisabled()
    }

    private func code(_ text: String) -> some View {
        Text(text)
            .font(Theme.Fonts.mono(12))
            .foregroundStyle(Theme.Colors.accent2)
            .textSelection(.enabled)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(Theme.Spacing.md)
            .surface(Color(hex: 0x07060A), radius: Theme.Radius.sm, border: Theme.Colors.border2, lineWidth: 1)
    }
}
