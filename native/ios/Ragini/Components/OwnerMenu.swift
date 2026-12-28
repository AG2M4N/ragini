import SwiftUI

extension View {
    /// Attaches the owner-tools sheet. Pair it with `Screen(onMenu:)`, for
    /// owners only.
    func ownerMenu(isPresented: Binding<Bool>) -> some View {
        sheet(isPresented: isPresented) {
            FittedSheet { OwnerMenu(isPresented: isPresented) }
        }
    }
}

struct OwnerMenu: View {
    @Binding var isPresented: Bool
    @Environment(Router.self) private var router

    private struct Item: Identifiable {
        let label: String
        let route: Route
        let glyph: String
        let sub: String
        var id: Route { route }
    }

    private let items = [
        Item(label: "Users", route: .ownerUsers, glyph: "👤", sub: "Manage staff and owner accounts"),
        Item(label: "Agent Keys", route: .ownerAgentKeys, glyph: "🔑", sub: "Reception PC API keys"),
        Item(label: "Audit Log", route: .ownerAudit, glyph: "📋", sub: "Every action by every actor"),
        Item(label: "Backups", route: .ownerBackups, glyph: "🗄️", sub: "Snapshots and restore"),
        Item(label: "Config", route: .ownerConfig, glyph: "⚙️", sub: "Server config + recovery password"),
    ]

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Text("Owner tools")
                .font(Theme.Fonts.serif(22)).tracking(-0.4)
                .foregroundStyle(Theme.Colors.paper)
                .accessibilityAddTraits(.isHeader)
            Text("Administrative settings — only owners see this menu.")
                .font(Theme.Fonts.sans(13))
                .foregroundStyle(Theme.Colors.paperDim)
                .padding(.top, 2)

            VStack(spacing: 0) {
                ForEach(Array(items.enumerated()), id: \.element.id) { i, item in
                    if i > 0 { Hairline() }
                    Button {
                        isPresented = false
                        router.open(item.route)
                    } label: {
                        row(item)
                    }
                    .buttonStyle(MenuRowStyle())
                }
            }
            .padding(.top, Theme.Spacing.lg)

            Button("Close") { isPresented = false }
                .buttonStyle(.ragini(.ghost))
                .padding(.top, Theme.Spacing.lg)
        }
        .padding(.horizontal, Theme.Spacing.lg)
        .padding(.top, Theme.Spacing.xl)
        .padding(.bottom, Theme.Spacing.lg)
    }

    private func row(_ item: Item) -> some View {
        HStack(spacing: Theme.Spacing.md) {
            Text(item.glyph).font(.system(size: 22)).frame(width: 28).accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 2) {
                Text(item.label)
                    .font(Theme.Fonts.sans(15, .medium)).foregroundStyle(Theme.Colors.paper)
                Text(item.sub)
                    .font(Theme.Fonts.sans(12)).foregroundStyle(Theme.Colors.paperMute)
            }
            Spacer(minLength: 0)
            Text("›").font(Theme.Fonts.sans(20)).foregroundStyle(Theme.Colors.paperMute)
                .accessibilityHidden(true)
        }
        .padding(.vertical, Theme.Spacing.md)
        .padding(.horizontal, Theme.Spacing.sm)
    }

    private struct MenuRowStyle: ButtonStyle {
        func makeBody(configuration: Configuration) -> some View {
            configuration.label
                .background(configuration.isPressed ? Theme.Colors.cardAlt : .clear)
                .contentShape(Rectangle())
        }
    }
}
