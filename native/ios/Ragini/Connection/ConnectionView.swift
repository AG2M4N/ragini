import SwiftUI

/// Full screen shown to a signed-in user while the server is out of reach.
struct ConnectionView: View {
    var body: some View {
        GeometryReader { g in
            ScrollView {
                ConnectionStatus()
                    .padding(Theme.Spacing.xl)
                    .frame(maxWidth: .infinity, minHeight: g.size.height, alignment: .leading)
            }
            .scrollBounceBehavior(.basedOnSize)
        }
        .background(Theme.Colors.bg.ignoresSafeArea())
    }
}

/// What is happening with the connection, and what the user can do about it:
/// sign in to Tailscale, try again, change the mode, see the log.
struct ConnectionStatus: View {
    @Environment(AppModel.self) private var model
    @Environment(\.openURL) private var openURL
    @State private var details: String?

    var body: some View {
        let connection = model.connection
        VStack(alignment: .leading, spacing: 0) {
            Text("Clinic network")
                .font(Theme.Fonts.sans(11)).tracking(2).textCase(.uppercase)
                .foregroundStyle(Theme.Colors.accent)
                .padding(.bottom, Theme.Spacing.sm)

            switch connection.phase {
            case .checking:
                title("Connecting…")
                copy("Looking for the clinic server.")
                spinner
            case .connecting:
                title("Connecting…")
                copy("Reaching the clinic server over Tailscale.")
                spinner
            case .needsLogin(let url):
                title("Sign this phone in")
                copy("This phone has to be added to the clinic's Tailscale network once. "
                    + "Sign in with the clinic's Tailscale account, then come back to this app.")
                Button("Sign in with Tailscale") { openURL(url) }
                    .buttonStyle(.ragini(.primary))
                    .padding(.top, Theme.Spacing.xl)
                hint("Waiting for the sign-in to finish…").padding(.top, Theme.Spacing.md)
            case .needsApproval:
                title("Waiting for approval")
                copy("This phone is signed in, but an admin still has to approve it on the "
                    + "Machines page of the Tailscale admin console.")
                spinner
            case .failed(let message):
                title("Could not connect")
                copy(message, color: Theme.Colors.bad)
                Button("Try again") { connection.connect() }
                    .buttonStyle(.ragini(.primary))
                    .padding(.top, Theme.Spacing.xl)
            case .ready(let route):
                title("Connected")
                copy("Reaching the clinic server over \(route.label).")
            }

            HStack {
                ConnectionModeMenu()
                Spacer()
                if TailnetNode.isAvailable {
                    Button { Task { await toggleDetails() } } label: {
                        hint(details == nil ? "Show details" : "Hide details")
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.top, Theme.Spacing.xl)

            if let details {
                Text(details)
                    .font(Theme.Fonts.mono(10))
                    .foregroundStyle(Theme.Colors.paperDim)
                    .textSelection(.enabled)
                    .padding(.top, Theme.Spacing.sm)
            }
        }
    }

    private func toggleDetails() async {
        if details != nil { details = nil; return }
        let lines = await TailnetNode.logs().split(separator: "\n").suffix(40)
        details = lines.isEmpty ? "No log lines yet." : lines.joined(separator: "\n")
    }

    private func title(_ s: String) -> some View {
        Text(s).font(Theme.Fonts.serif(28)).foregroundStyle(Theme.Colors.paper)
            .padding(.bottom, Theme.Spacing.md)
            .accessibilityAddTraits(.isHeader)
    }

    private func copy(_ s: String, color: Color = Theme.Colors.paper2) -> some View {
        Text(s).font(Theme.Fonts.sans(15)).lineSpacing(4).foregroundStyle(color)
            .fixedSize(horizontal: false, vertical: true)
    }

    private func hint(_ s: String) -> some View {
        Text(s).font(Theme.Fonts.sans(13)).foregroundStyle(Theme.Colors.paperMute)
    }

    private var spinner: some View {
        ProgressView().tint(Theme.Colors.accent).padding(.top, Theme.Spacing.xl)
    }
}

/// "Connection: Automatic ▾" — a menu to change how the server is reached.
struct ConnectionModeMenu: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        let connection = model.connection
        Menu {
            Picker("Connection", selection: Binding(get: { connection.mode },
                                                    set: { connection.setMode($0) })) {
                ForEach(ConnectionMode.allCases) { Text($0.label).tag($0) }
            }
        } label: {
            HStack(spacing: 4) {
                Text("Connection: \(connection.mode.label)")
                Image(systemName: "chevron.up.chevron.down").imageScale(.small)
            }
            .font(Theme.Fonts.sans(13))
            .foregroundStyle(Theme.Colors.paperDim)
        }
    }
}
