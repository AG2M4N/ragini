import SwiftUI

struct OwnerAgentsView: View {
    @Environment(AppModel.self) private var model
    @State private var agents = Loader<[AgentHealth]>("agents")
    /// Items asked to be deleted. They stay listed as "Deleting…" until the
    /// agent PC has picked the request up and stops reporting them.
    @State private var deleting: Set<StuckItem.ID> = []
    @State private var confirming: StuckItem?
    @State private var error: OwnerNotice?

    var body: some View {
        Screen(title: "Agents",
               crumb: agents.value.map { "\($0.count) agents" } ?? "Loading",
               onRefresh: load) {
            Text("Items stuck on each reception PC — uploads still retrying to the server, "
                + "or files the agent couldn't read. Delete one to stop it retrying.")
                .textStyle(.dim)
            LoadStateView(agents) { await load() }
            ForEach(Array((agents.value ?? []).enumerated()), id: \.element.id) { i, agent in
                card(agent).entrance(i).transition(.opacity)
            }
        }
        .animation(Motion.standard, value: agents.value?.map(\.id))
        .animation(Motion.standard, value: deleting)
        .polling(every: 15) { await load() }
        .alert("Delete this stuck item?", isPresented: $confirming.ownerIsPresent(), presenting: confirming) { item in
            Button("Cancel", role: .cancel) {}
            Button("Delete", role: .destructive) { Task { await delete(item) } }
        } message: { item in
            Text("\(item.primary)\n\nThe agent will stop retrying it.")
        }
        .ownerNoticeAlert($error)
    }

    // MARK: Pieces

    private func card(_ agent: AgentHealth) -> some View {
        let all = StuckItem.all(of: agent)
        return Card {
            HStack(spacing: Theme.Spacing.sm) {
                Text(agent.agentId)
                    .font(Theme.Fonts.serif(16)).foregroundStyle(Theme.Colors.paper)
                    .frame(maxWidth: .infinity, alignment: .leading)
                OwnerOnlineBadge(online: ownerAgentIsOnline(agent.lastSeenAt))
            }
            if let description = agent.description, !description.isEmpty {
                meta(description, size: 12)
            }

            if all.isEmpty {
                Text("✓ All clear — everything is syncing")
                    .font(Theme.Fonts.sans(13)).foregroundStyle(Theme.Colors.good)
                    .padding(.top, Theme.Spacing.sm)
            } else {
                VStack(alignment: .leading, spacing: Theme.Spacing.sm) {
                    ForEach(all.filter { !deleting.contains($0.id) }) { item in
                        Hairline(color: Theme.Colors.border2)
                        row(item)
                    }
                    ForEach(all.filter { deleting.contains($0.id) }) { item in
                        Hairline(color: Theme.Colors.border2)
                        HStack(spacing: Theme.Spacing.sm) {
                            primary(item).frame(maxWidth: .infinity, alignment: .leading)
                            meta("Deleting…")
                        }
                        .opacity(0.5)
                    }
                }
                .padding(.top, Theme.Spacing.sm)
            }

            if let reported = agent.reportedAt, !reported.isEmpty {
                meta("reported \(relativeTime(reported))").padding(.top, Theme.Spacing.sm)
            }
        }
    }

    private func row(_ item: StuckItem) -> some View {
        HStack(alignment: .top, spacing: Theme.Spacing.sm) {
            VStack(alignment: .leading, spacing: 3) {
                HStack(spacing: Theme.Spacing.sm) {
                    Badge(item.type == .queue ? "Retrying" : "Unreadable", tone: item.type == .queue ? .warn : .bad)
                    primary(item)
                }
                if let secondary = item.secondary, !secondary.isEmpty {
                    Text(secondary)
                        .font(Theme.Fonts.sans(12)).foregroundStyle(Theme.Colors.paperMute)
                        .lineLimit(2)
                }
                if let attempts = item.attempts { meta("retried \(attempts)×") }
                if let age = item.ageSeconds { meta("waiting \(Self.age(age))") }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            Button("Delete") { confirming = item }
                .buttonStyle(.ownerCompact(.danger))
                .accessibilityLabel("Delete \(item.primary)")
        }
    }

    private func primary(_ item: StuckItem) -> some View {
        Text(item.primary)
            .font(Theme.Fonts.sans(13)).foregroundStyle(Theme.Colors.paper)
            .lineLimit(1)
    }

    private func meta(_ text: String, size: CGFloat = 11) -> some View {
        Text(text).font(Theme.Fonts.sans(size)).foregroundStyle(Theme.Colors.paperMute).padding(.top, 2)
    }

    private static func age(_ s: Double) -> String {
        if s < 90 { return "\(Int(s))s" }
        if s < 5400 { return "\(Int((s / 60).rounded()))m" }
        if s < 172_800 { return "\(Int((s / 3600).rounded()))h" }
        return "\(Int((s / 86400).rounded()))d"
    }

    // MARK: Server

    private func load() async {
        await agents.load { try await model.api.agentHealth.list() }
        // Forget finished deletions, so the same file failing again shows up anew.
        if let list = agents.value { deleting.formIntersection(list.flatMap(StuckItem.all).map(\.id)) }
    }

    /// Not a `ServerAction`: several items may be deleted at the same time.
    private func delete(_ item: StuckItem) async {
        deleting.insert(item.id)
        do {
            try await model.api.agentHealth.cancel(agentId: item.agentId, type: item.type, itemId: item.itemId)
            await load()
        } catch {
            deleting.remove(item.id)
            if !(error is CancellationError) {
                self.error = OwnerNotice(title: "Delete failed", message: error.localizedDescription)
            }
        }
    }
}

/// One line of an agent's card, from any of its three lists.
private struct StuckItem: Identifiable {
    struct ID: Hashable {
        let agentId: String
        let type: AgentFailureType
        let itemId: String
    }

    let agentId: String
    let type: AgentFailureType
    /// What the server wants to be told: the queue item's id or the file's name.
    let itemId: String
    let primary: String
    let secondary: String?
    var attempts: Int?
    var ageSeconds: Double?

    var id: ID { ID(agentId: agentId, type: type, itemId: itemId) }

    static func all(of agent: AgentHealth) -> [StuckItem] {
        func files(_ items: [AgentFailureItem], _ type: AgentFailureType) -> [StuckItem] {
            items.compactMap { item in
                guard let name = item.name else { return nil }
                return StuckItem(agentId: agent.agentId, type: type, itemId: name, primary: name,
                                 secondary: nonEmpty(item.reason) ?? "Could not be read",
                                 ageSeconds: item.ageSeconds)
            }
        }
        let queue = agent.queueFailed.compactMap { item -> StuckItem? in
            guard let id = item.id else { return nil }
            return StuckItem(agentId: agent.agentId, type: .queue, itemId: String(id),
                             primary: nonEmpty(item.label) ?? nonEmpty(item.endpoint) ?? "Stuck sync",
                             secondary: item.lastError, attempts: item.attempts)
        }
        return queue + files(agent.bookingFailed, .bookingFailed) + files(agent.reportFailed, .reportFailed)
    }

    private static func nonEmpty(_ s: String?) -> String? { s?.isEmpty == false ? s : nil }
}
