import SwiftUI

/// The scaffold of every screen: background, scrolling, the crumb/title/subtitle
/// header, pull-to-refresh and the owner-menu button.
struct Screen<Content: View, Accessory: View>: View {
    var title: String?
    var crumb: String?
    var subtitle: String?
    /// Pull-to-refresh; the spinner stays until this returns.
    var onRefresh: (() async -> Void)?
    /// Shows the three-line button at the top right.
    var onMenu: (() -> Void)?
    let accessory: Accessory
    let content: Content

    init(title: String? = nil, crumb: String? = nil, subtitle: String? = nil,
         onRefresh: (() async -> Void)? = nil, onMenu: (() -> Void)? = nil,
         @ViewBuilder accessory: () -> Accessory,
         @ViewBuilder content: () -> Content) {
        self.title = title
        self.crumb = crumb
        self.subtitle = subtitle
        self.onRefresh = onRefresh
        self.onMenu = onMenu
        self.accessory = accessory()
        self.content = content()
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                if title != nil || crumb != nil { header }
                VStack(alignment: .leading, spacing: Theme.Spacing.md) { content }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.horizontal, Theme.Spacing.lg)
            }
            .padding(.bottom, Theme.Spacing.xxl)
        }
        .scrollDismissesKeyboard(.interactively)
        .modifier(PullToRefresh(action: onRefresh))
        .background(Theme.Colors.bg.ignoresSafeArea())
        // Without this, scrolled content shows through behind the clock and
        // battery. A zero-height strip at the top whose background, like any
        // shape-style background, spreads into the status bar area.
        .safeAreaInset(edge: .top, spacing: 0) {
            Color.clear.frame(height: 0).background(Theme.Colors.bg)
        }
    }

    private var header: some View {
        HStack(alignment: .bottom, spacing: 8) {
            VStack(alignment: .leading, spacing: 0) {
                if let crumb {
                    Text(crumb)
                        .font(Theme.Fonts.sans(11)).tracking(1.2).textCase(.uppercase)
                        .foregroundStyle(Theme.Colors.paperMute)
                        .padding(.bottom, 4)
                        .rolls(crumb)
                }
                if let title {
                    Text(title)
                        .font(Theme.Fonts.serif(26)).tracking(-0.5)
                        .foregroundStyle(Theme.Colors.paper)
                        .accessibilityAddTraits(.isHeader)
                }
                if let subtitle {
                    Text(subtitle)
                        .font(Theme.Fonts.sans(13))
                        .foregroundStyle(Theme.Colors.paperDim)
                        .padding(.top, 2)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            accessory
            if let onMenu { MenuButton(action: onMenu) }
        }
        .padding(.horizontal, Theme.Spacing.lg)
        .padding(.top, Theme.Spacing.lg)
        .padding(.bottom, Theme.Spacing.md)
    }
}

extension Screen where Accessory == EmptyView {
    init(title: String? = nil, crumb: String? = nil, subtitle: String? = nil,
         onRefresh: (() async -> Void)? = nil, onMenu: (() -> Void)? = nil,
         @ViewBuilder content: () -> Content) {
        self.init(title: title, crumb: crumb, subtitle: subtitle, onRefresh: onRefresh, onMenu: onMenu,
                  accessory: { EmptyView() }, content: content)
    }
}

private struct PullToRefresh: ViewModifier {
    let action: (() async -> Void)?
    @Environment(AppModel.self) private var model

    func body(content: Content) -> some View {
        if let action {
            content.refreshable {
                guard model.connection.isReady else {
                    // Nothing to wait for with a spinner: the screen updates by
                    // itself once there is a connection.
                    if case .failed = model.connection.phase { model.connection.connect() }
                    return
                }
                // Its own task: SwiftUI cancels the refresh task when the view
                // updates, which would abort the requests half-way.
                await Task { await Refresh.$askedByUser.withValue(true) { await action() } }.value
            }
            .tint(Theme.Colors.accent)
        } else {
            content
        }
    }
}

/// Three-line button that opens the owner menu.
struct MenuButton: View {
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            VStack(spacing: 4) {
                ForEach(0..<3, id: \.self) { _ in
                    Capsule().fill(Theme.Colors.paper2).frame(width: 16, height: 1.5)
                }
            }
            .frame(width: 36, height: 36)
            .surface(Theme.Colors.cardAlt, radius: 8, border: Theme.Colors.border2)
            .contentShape(Rectangle().inset(by: -6))
        }
        .buttonStyle(.press)
        .accessibilityLabel("Owner tools")
    }
}
