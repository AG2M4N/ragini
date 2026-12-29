import SwiftUI

enum AppTab: Hashable, CaseIterable {
    case home, records, reports, account

    var label: String {
        switch self {
        case .home: return "Home"
        case .records: return "Records"
        case .reports: return "Reports"
        case .account: return "Account"
        }
    }

    var glyph: String {
        switch self {
        case .home: return "◐"
        case .records: return "≣"
        case .reports: return "▤"
        case .account: return "◯"
        }
    }
}

/// Screens pushed on top of a tab.
enum Route: Hashable {
    case recordDetail(id: Int)
    // Owner only
    case ownerUsers, ownerAgentKeys, ownerAgents, ownerAudit, ownerBackups, ownerConfig
}

/// Navigation from code: `@Environment(Router.self) private var router`.
/// Created per sign-in, so the next user starts at Home.
@MainActor @Observable
final class Router {
    var tab: AppTab = .home
    private var paths: [AppTab: [Route]] = [:]

    /// Pushes a screen on the current tab.
    func open(_ route: Route) { paths[tab, default: []].append(route) }

    /// Opens a record from its row; the page shows what the row says at once.
    func open(_ record: RecordSummary) {
        Snapshots.shared.remember(record)
        open(.recordDetail(id: record.id))
    }

    /// Goes back one screen on the current tab.
    func back() { _ = paths[tab]?.popLast() }

    /// Shows a tab's own (root) screen.
    func show(_ tab: AppTab) {
        paths[tab] = []
        self.tab = tab
    }

    func path(for tab: AppTab) -> Binding<[Route]> {
        Binding(get: { self.paths[tab] ?? [] }, set: { self.paths[tab] = $0 })
    }
}
