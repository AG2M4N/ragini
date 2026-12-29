import SwiftUI

/// The slim bar above the screens while the clinic server is out of reach. The
/// screens stay usable under it with what was last known.
struct ConnectionBar: View {
    @Environment(AppModel.self) private var model
    @State private var visible = false
    @State private var showDetails = false

    var body: some View {
        let connection = model.connection
        VStack(spacing: 0) {
            if visible {
                Button { showDetails = true } label: { bar }
                    .buttonStyle(.press)
                    .transition(.move(edge: .top).combined(with: .opacity))
            }
        }
        .frame(maxWidth: .infinity)
        .background(Theme.Colors.bg)
        .clipped()
        .task(id: connection.isReady) {
            if connection.isReady {
                showDetails = false
                guard visible else { return }
                try? await Task.sleep(for: .seconds(1.2)) // "Connected"
            } else {
                // A quick connection is not worth mentioning.
                try? await Task.sleep(for: .seconds(0.6))
            }
            guard !Task.isCancelled else { return }
            withAnimation(Motion.standard) { visible = !connection.isReady }
        }
        .onChange(of: needsUser, initial: true) { _, needed in
            // Nothing will happen until the user does something, so ask once.
            if needed { showDetails = true }
        }
        .modalSheet(isPresented: $showDetails) { ConnectionStatus() }
    }

    private var needsUser: Bool {
        switch model.connection.phase {
        case .needsLogin, .needsApproval: return true
        default: return false
        }
    }

    private var bar: some View {
        let s = state
        return HStack(spacing: Theme.Spacing.sm) {
            StatusDot(color: s.color, pulses: s.waiting)
            Text(s.text)
                .font(Theme.Fonts.sans(13, .medium)).foregroundStyle(Theme.Colors.paper)
                .contentTransition(.opacity)
                .lineLimit(1)
                .minimumScaleFactor(0.8)
            Spacer(minLength: Theme.Spacing.sm)
            if let action = s.action {
                Text(action).font(Theme.Fonts.sans(13, .semibold)).foregroundStyle(Theme.Colors.accent)
            }
        }
        .padding(.horizontal, 14)
        .frame(height: 38)
        .background(s.color.opacity(0.13), in: Capsule())
        .contentShape(Capsule())
        .padding(.horizontal, Theme.Spacing.lg)
        .padding(.vertical, 4)
        .animation(Motion.standard, value: s.text)
        .accessibilityElement(children: .combine)
    }

    private var state: (text: String, color: Color, waiting: Bool, action: String?) {
        switch model.connection.phase {
        case .checking, .connecting: return ("Connecting to the clinic…", Theme.Colors.accent, true, nil)
        case .failed: return ("Not connected", Theme.Colors.bad, false, "Details")
        case .needsLogin: return ("This phone needs a Tailscale sign-in", Theme.Colors.accent, false, "Open")
        case .needsApproval: return ("Waiting for approval in Tailscale", Theme.Colors.accent, false, "Details")
        case .ready: return ("Connected", Theme.Colors.good, false, nil)
        }
    }
}

/// A coloured dot; pulses while something is being waited for.
struct StatusDot: View {
    let color: Color
    var pulses = false
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        Circle().fill(color).frame(width: 8, height: 8)
            .background {
                if pulses, !reduceMotion {
                    TimelineView(.animation(minimumInterval: 1 / 30)) { timeline in
                        let t = timeline.date.timeIntervalSinceReferenceDate
                            .truncatingRemainder(dividingBy: 1.4) / 1.4
                        Circle().fill(color.opacity(0.5 * (1 - t))).scaleEffect(1 + 1.6 * t)
                    }
                }
            }
            .accessibilityHidden(true)
    }
}
