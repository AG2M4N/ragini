import SwiftUI
import UIKit

/// The signed-in app: four tabs, each with its own navigation stack.
struct MainView: View {
    @State private var router = Router()

    var body: some View {
        VStack(spacing: 0) {
            ConnectionBar()
            tabs
        }
        .background(Theme.Colors.bg.ignoresSafeArea())
        .environment(router)
        .onAppear(perform: Self.styleBars)
    }

    private var tabs: some View {
        TabView(selection: $router.tab) {
            ForEach(AppTab.allCases, id: \.self) { tab in
                NavigationStack(path: router.path(for: tab)) {
                    root(of: tab)
                        .modifier(TabFade(active: router.tab == tab))
                        .toolbar(.hidden, for: .navigationBar)
                        .navigationDestination(for: Route.self) { RouteView(route: $0) }
                }
                .tabItem {
                    Image(uiImage: tab.icon)
                    Text(tab.label)
                }
                .tag(tab)
            }
        }
        .sensoryFeedback(.selection, trigger: router.tab)
    }

    @ViewBuilder
    private func root(of tab: AppTab) -> some View {
        switch tab {
        case .home: DashboardView()
        case .records: RecordsView()
        case .reports: ReportsView()
        case .account: AccountView()
        }
    }

    private static func styleBars() {
        let bar = UITabBarAppearance()
        bar.configureWithOpaqueBackground()
        bar.backgroundColor = UIColor(Theme.Colors.card)
        bar.shadowColor = UIColor(Theme.Colors.border)
        for item in [bar.stackedLayoutAppearance, bar.inlineLayoutAppearance, bar.compactInlineLayoutAppearance] {
            item.normal.iconColor = UIColor(Theme.Colors.paperMute)
            item.normal.titleTextAttributes = [.foregroundColor: UIColor(Theme.Colors.paperMute)]
            item.selected.iconColor = UIColor(Theme.Colors.accent)
            item.selected.titleTextAttributes = [.foregroundColor: UIColor(Theme.Colors.accent)]
        }
        UITabBar.appearance().standardAppearance = bar
        UITabBar.appearance().scrollEdgeAppearance = bar
    }
}

/// The system switches tabs without a transition: this fades the new one in.
/// Not from nothing, which on a black background would be a black flash.
private struct TabFade: ViewModifier {
    let active: Bool
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    func body(content: Content) -> some View {
        content
            .opacity(active ? 1 : 0.45)
            .offset(y: active || reduceMotion ? 0 : 8)
            .animation(active ? Motion.standard : nil, value: active)
    }
}

/// Maps a route to its screen, with the navigation bar title the old app used.
private struct RouteView: View {
    let route: Route

    var body: some View {
        screen
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbarBackground(Theme.Colors.bg, for: .navigationBar)
            .toolbar(.hidden, for: .tabBar)
    }

    @ViewBuilder
    private var screen: some View {
        switch route {
        case .recordDetail(let id): RecordDetailView(id: id)
        case .ownerUsers: OwnerUsersView()
        case .ownerAgentKeys: OwnerAgentKeysView()
        case .ownerAgents: OwnerAgentsView()
        case .ownerAudit: OwnerAuditView()
        case .ownerBackups: OwnerBackupsView()
        case .ownerConfig: OwnerConfigView()
        }
    }

    private var title: String {
        switch route {
        case .recordDetail: return "Record"
        case .ownerUsers: return "Users"
        case .ownerAgentKeys: return "Agent keys"
        case .ownerAgents: return "Agents"
        case .ownerAudit: return "Audit log"
        case .ownerBackups: return "Backups"
        case .ownerConfig: return "Config"
        }
    }
}

private extension AppTab {
    /// Tab bars only take images, so the glyph is drawn into one.
    var icon: UIImage {
        let text = NSAttributedString(string: glyph, attributes: [
            .font: UIFont.systemFont(ofSize: 20), .foregroundColor: UIColor.black,
        ])
        let size = text.size()
        return UIGraphicsImageRenderer(size: size).image { _ in text.draw(at: .zero) }
            .withRenderingMode(.alwaysTemplate)
    }
}
