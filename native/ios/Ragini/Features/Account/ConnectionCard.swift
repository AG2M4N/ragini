import SwiftUI

/// The server's address, how this phone reaches it right now, and the ways to
/// change that.
struct ConnectionCard: View {
    @Environment(AppModel.self) private var model
    /// The embedded Tailscale node's state; nil until read.
    @State private var nodeState: String?
    @State private var confirmSignOut = false
    @State private var signOut = ServerAction()

    var body: some View {
        let connection = model.connection
        Card {
            Text("Server").textStyle(.label)
            Text(connection.serverAddress)
                .font(Theme.Fonts.mono(13)).foregroundStyle(Theme.Colors.paper)
                .padding(.top, Theme.Spacing.sm)
            Text(connection.route.map { "Connected over \($0.label)" } ?? "Not connected right now")
                .font(Theme.Fonts.sans(11)).foregroundStyle(Theme.Colors.paperDim)
                .padding(.top, 4)
            ConnectionModeMenu().padding(.top, Theme.Spacing.md)
            if TailnetNode.isAvailable { tailscale.padding(.top, Theme.Spacing.md) }
        }
        .task(id: connection.route) { await readNodeState() }
        .alert("Sign this phone out of Tailscale?", isPresented: $confirmSignOut) {
            Button("Cancel", role: .cancel) {}
            Button("Sign out", role: .destructive) {
                Task {
                    await signOut.run { try await model.connection.signOutOfTailscale() }
                    await readNodeState()
                }
            }
        } message: {
            Text("This phone will be removed from the clinic's Tailscale network. "
                + "Using Tailscale again needs a new sign-in.")
        }
        .errorAlert("Failed", signOut)
    }

    /// The node can only sign out while it is running, and it is not started
    /// when the clinic's Wi-Fi was used from the beginning.
    @ViewBuilder
    private var tailscale: some View {
        switch nodeState {
        case "Running", "NeedsMachineAuth":
            Button("Sign this phone out of Tailscale") { confirmSignOut = true }
                .buttonStyle(.ragini(.ghost, busy: signOut.isRunning))
                .disabled(signOut.isRunning)
        case "Off":
            Text("Tailscale is not running. To sign this phone out of it, "
                + "first switch the connection to \"\(ConnectionMode.tailscale.label)\".")
                .font(Theme.Fonts.sans(11)).foregroundStyle(Theme.Colors.paperDim)
        default:
            EmptyView()
        }
    }

    private func readNodeState() async {
        nodeState = try? await TailnetNode.status().state
    }
}
