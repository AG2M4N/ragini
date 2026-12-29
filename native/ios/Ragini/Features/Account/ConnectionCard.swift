import SwiftUI

/// How this phone reaches the server right now, the server's address, and the
/// ways to change that.
struct ConnectionCard: View {
    @Environment(AppModel.self) private var model
    /// The embedded Tailscale node's recent log lines, while they are shown.
    @State private var details: String?
    @State private var confirmSignOut = false
    @State private var signOut = ServerAction()

    var body: some View {
        let connection = model.connection
        Card {
            Text("Connection").textStyle(.label)
            HStack(spacing: Theme.Spacing.sm) {
                StatusDot(color: status.color, pulses: status.waiting)
                Text(status.text).font(Theme.Fonts.sans(15, .semibold)).foregroundStyle(Theme.Colors.paper)
                    .contentTransition(.opacity)
            }
            .animation(Motion.standard, value: status.text)
            .padding(.top, 14)
            Text(connection.serverAddress)
                .font(Theme.Fonts.mono(12)).foregroundStyle(Theme.Colors.paperDim)
                .fixedSize(horizontal: false, vertical: true)
                .padding(.top, 6)
            if let identity = connection.tailscaleIdentity {
                Text("Tailscale: \(identity)")
                    .font(Theme.Fonts.sans(11)).foregroundStyle(Theme.Colors.paperDim)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.top, 4)
            }

            RecordsWrapLayout(spacing: Theme.Spacing.sm) {
                ForEach(ConnectionMode.allCases) { mode in
                    Chip(Self.label(mode), on: connection.mode == mode) { connection.setMode(mode) }
                }
            }
            .padding(.top, Theme.Spacing.lg)

            if TailnetNode.isAvailable { detailsToggle.padding(.top, Theme.Spacing.sm) }

            Button("Sign this phone out of Tailscale") { confirmSignOut = true }
                .buttonStyle(.ragini(.ghost, busy: signOut.isRunning))
                .disabled(signOut.isRunning)
                .padding(.top, Theme.Spacing.sm)
        }
        .alert("Sign this phone out of Tailscale?", isPresented: $confirmSignOut) {
            Button("Cancel", role: .cancel) {}
            Button("Sign out", role: .destructive) {
                Task { await signOut.run { try await model.connection.signOutOfTailscale() } }
            }
        } message: {
            Text("This phone will be removed from the clinic's Tailscale network. "
                + "Using Tailscale again needs a new sign-in.")
        }
        .errorAlert("Failed", signOut)
    }

    private var status: (text: String, color: Color, waiting: Bool) {
        switch model.connection.phase {
        case .ready(let route): return ("Connected · \(route.label)", Theme.Colors.mint, false)
        case .checking, .connecting: return ("Connecting…", Theme.Colors.warn, true)
        case .needsLogin: return ("Sign this phone in", Theme.Colors.warn, false)
        case .needsApproval: return ("Waiting for approval", Theme.Colors.warn, false)
        case .failed: return ("Could not connect", Theme.Colors.bad, false)
        }
    }

    /// Shorter than `ConnectionMode.label`, so that the three fit in a row.
    private static func label(_ mode: ConnectionMode) -> String {
        switch mode {
        case .automatic: return "Automatic"
        case .clinicWifi: return "Clinic Wi-Fi"
        case .tailscale: return "Tailscale"
        }
    }

    // MARK: Details

    @ViewBuilder
    private var detailsToggle: some View {
        Button { Task { await toggleDetails() } } label: {
            Text(details == nil ? "Show connection details" : "Hide connection details")
                .font(Theme.Fonts.sans(13))
                .foregroundStyle(Theme.Colors.paperDim)
                .frame(minHeight: 36)
                .contentShape(Rectangle())
        }
        .buttonStyle(.press)
        if let details {
            Text(details)
                .font(Theme.Fonts.mono(10))
                .foregroundStyle(Theme.Colors.paperDim)
                .textSelection(.enabled)
                .transition(.expand)
                .padding(.bottom, Theme.Spacing.sm)
        }
    }

    /// Same content as the details on the connection screen.
    private func toggleDetails() async {
        if details != nil { withAnimation(Motion.standard) { details = nil }; return }
        let lines = await TailnetNode.logs().split(separator: "\n").suffix(40)
        withAnimation(Motion.standard) {
            details = lines.isEmpty ? "No log lines yet." : lines.joined(separator: "\n")
        }
    }
}
