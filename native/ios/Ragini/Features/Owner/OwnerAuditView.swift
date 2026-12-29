import SwiftUI

struct OwnerAuditView: View {
    @Environment(AppModel.self) private var model
    @State private var entries = Loader<[AuditEntry]>("audit/0")
    @State private var page = 0

    private static let pageSize = 50

    var body: some View {
        Screen(title: "Audit log", crumb: "Every action is recorded", onRefresh: load) {
            LoadStateView(entries) { await load() }
            if let list = entries.value {
                if list.isEmpty { Text("No entries.").textStyle(.dim) }
                LazyVStack(alignment: .leading, spacing: 0) {
                    ForEach(list) { entry in
                        if entry.id != list.first?.id { Hairline(color: Theme.Colors.border2) }
                        row(entry).transition(.opacity)
                    }
                }
            }
            footer
        }
        .animation(Motion.standard, value: entries.value?.map(\.id))
        .loads { await load() }
    }

    private func row(_ entry: AuditEntry) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: 8) {
                Badge(entry.action, tone: Self.tone(of: entry.action))
                mono(entry.timestamp, size: 11, color: Theme.Colors.paperDim)
            }
            if let actor = entry.actorName {
                Text(actor)
                    .font(Theme.Fonts.sans(13, .medium)).foregroundStyle(Theme.Colors.paper)
                    .padding(.top, 6)
            }
            if let type = entry.entityType, !type.isEmpty {
                mono("\(type)/\(entry.entityId ?? "")", size: 12, color: Theme.Colors.paperMute).padding(.top, 2)
            }
            if let details = entry.details, !details.isEmpty {
                Text(details)
                    .font(Theme.Fonts.sans(12)).foregroundStyle(Theme.Colors.paperDim)
                    .lineLimit(3)
                    .padding(.top, 4)
            }
            if let ip = entry.ipAddress, !ip.isEmpty {
                mono(ip, size: 11, color: Theme.Colors.paperDim).padding(.top, 4)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.vertical, Theme.Spacing.md)
    }

    private func mono(_ text: String, size: CGFloat, color: Color) -> some View {
        Text(text).font(Theme.Fonts.mono(size)).foregroundStyle(color)
    }

    @ViewBuilder
    private var footer: some View {
        // A full page means there may be older entries.
        let hasOlder = entries.value?.count == Self.pageSize
        if page > 0 || hasOlder {
            HStack {
                if page > 0 { Button("Back to top") { show(page: 0) } }
                Spacer()
                if hasOlder { Button("Older →") { show(page: page + 1) } }
            }
            .font(Theme.Fonts.sans(13))
            .foregroundStyle(Theme.Colors.accent2)
            .buttonStyle(.press)
            .padding(.vertical, Theme.Spacing.lg)
        }
    }

    /// Emptying the list first also puts the new page at its top.
    private func show(page new: Int) {
        entries.show("audit/\(new)")
        page = new
        Task { await load() }
    }

    private func load() async {
        let query = AuditQuery(limit: Self.pageSize, offset: page * Self.pageSize)
        await entries.load { try await model.api.audit.list(query) }
    }

    private static func tone(of action: String) -> Tone {
        switch action {
        case "login", "report_matched", "report_assigned_manual", "create_user", "create_agent_key":
            return .good
        case "login_failed", "report_mismatch", "revoke_agent_key", "recovery_failed":
            return .bad
        case "report_pending", "password_recovered":
            return .warn
        case "ingest_inserted", "ingest_updated", "contact_added", "contact_updated", "update_user",
             "change_password", "set_recovery_password":
            return .info
        case "report_sent":
            return .accent
        default:
            return .neutral
        }
    }
}
