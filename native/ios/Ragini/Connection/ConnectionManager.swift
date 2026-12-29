import Network
import SwiftUI
import UIKit

enum ConnectionMode: String, CaseIterable, Identifiable {
    /// The clinic's Wi-Fi when it answers, otherwise Tailscale.
    case automatic
    case clinicWifi
    case tailscale

    var id: String { rawValue }
    var label: String {
        switch self {
        case .automatic: return "Automatic"
        case .clinicWifi: return "Clinic Wi-Fi only"
        case .tailscale: return "Tailscale only"
        }
    }
}

enum ConnectionRoute {
    case lan, tailscale

    var label: String { self == .lan ? "Clinic Wi-Fi" : "Tailscale" }
}

/// Decides how to reach the clinic server — directly on its Wi-Fi, or through
/// the embedded Tailscale node — and keeps that up to date.
@MainActor @Observable
final class ConnectionManager {
    enum Phase: Equatable {
        /// Looking for the server on the local network.
        case checking
        /// Bringing Tailscale up.
        case connecting
        /// This phone must be signed in to the Tailscale network, once.
        case needsLogin(URL)
        /// Signed in; an admin still has to approve the phone.
        case needsApproval
        case ready(ConnectionRoute)
        case failed(String)
    }

    private(set) var phase: Phase = .checking
    private(set) var mode: ConnectionMode
    /// True from the first time the server was reachable since launch.
    private(set) var hasConnected = false

    var isReady: Bool { route != nil }
    var route: ConnectionRoute? {
        if case .ready(let r) = phase { return r }
        return nil
    }

    /// The server's address as people know it (never the local forwarder's).
    var serverAddress: String {
        let useTailnet = route == .tailscale || (route == nil && mode == .tailscale)
        return useTailnet ? config.tailnetBaseUrl : config.lanBaseUrl
    }

    @ObservationIgnored private let config: ServerConfig
    /// Where requests really go.
    @ObservationIgnored private var baseURL: String
    @ObservationIgnored private var followTask: Task<Void, Never>?
    @ObservationIgnored private var recheckTask: Task<Void, Never>?
    @ObservationIgnored private var repairTask: Task<Bool, Never>?
    @ObservationIgnored private var lastRepair = Date.distantPast
    /// This phone's name and the Tailscale network it joined, once known —
    /// shown so that a sign-in to the wrong network is easy to spot.
    private(set) var tailscaleIdentity: String?
    @ObservationIgnored private let pathMonitor = NWPathMonitor()
    @ObservationIgnored private var started = false

    private static let modeKey = "connectionMode"
    private static let probeSession: URLSession = {
        let c = URLSessionConfiguration.ephemeral
        c.timeoutIntervalForRequest = 1.5
        c.timeoutIntervalForResource = 1.5
        c.requestCachePolicy = .reloadIgnoringLocalCacheData
        return URLSession(configuration: c)
    }()

    init() {
        do {
            config = try ServerConfig.load(from: .main)
        } catch {
            // Only possible if the app was packaged without the file.
            assertionFailure("server-config.json is missing or invalid: \(error)")
            config = ServerConfig(lanBaseUrl: "", tailnetBaseUrl: "")
        }
        baseURL = config.lanBaseUrl
        mode = UserDefaults.standard.string(forKey: Self.modeKey)
            .flatMap(ConnectionMode.init) ?? .automatic
    }

    // MARK: Control

    func start() {
        guard !started else { return }
        started = true
        connect()
        // Joining or leaving the clinic's Wi-Fi while the app is open.
        var first = true
        pathMonitor.pathUpdateHandler = { [weak self] _ in
            Task { @MainActor in
                if first { first = false; return } // the state at launch
                self?.recheck()
            }
        }
        pathMonitor.start(queue: .global(qos: .utility))
    }

    func setMode(_ new: ConnectionMode) {
        guard new != mode else { return }
        mode = new
        UserDefaults.standard.set(new.rawValue, forKey: Self.modeKey)
        connect()
    }

    /// Starts over ("Try again").
    func connect() {
        recheckTask?.cancel()
        phase = .checking
        follow { manager in
            if manager.mode != .tailscale, await manager.lanAnswers() {
                manager.ready(.lan, at: manager.config.lanBaseUrl)
            } else if !Task.isCancelled {
                await manager.lanUnavailable()
            }
        }
    }

    func returnedToForeground() { recheck() }

    /// A request could not be delivered at all. Looks at the connection again
    /// (on the Tailscale route this reopens the forwarder) and says whether
    /// the request is worth sending once more. Simultaneous callers share one
    /// attempt.
    func repair() async -> Bool {
        if let repairTask { return await repairTask.value }
        // One attempt every so often: if the server itself is down, repeating
        // this for every failed request would only add delay and traffic.
        guard Date().timeIntervalSince(lastRepair) > 10 else { return false }
        let task = Task { @MainActor [weak self] () -> Bool in
            guard let self, self.started else { return false }
            self.recheck()
            await self.recheckTask?.value
            return self.hasConnected
        }
        repairTask = task
        let repaired = await task.value
        repairTask = nil
        lastRepair = Date()
        return repaired
    }

    /// Removes this phone from the Tailscale network; using Tailscale again
    /// needs a new sign-in.
    func signOutOfTailscale() async throws {
        // The node may never have been started this launch (clinic Wi-Fi only);
        // it has to be running to be told to sign out.
        try await TailnetNode.start(hostname: Self.hostname)
        try await TailnetNode.logout()
        connect()
    }

    /// The base URL for the next request. While the connection is being
    /// re-checked after a return to the foreground this waits (about 3 s at
    /// most) rather than send the request to a dead address.
    func requestBaseURL() async -> String {
        while let task = recheckTask {
            await task.value
            if recheckTask == task { recheckTask = nil } // else a newer check began
        }
        return baseURL
    }

    // MARK: Following the connection

    /// Replaces whatever is being followed now.
    private func follow(_ work: @escaping @MainActor (ConnectionManager) async -> Void) {
        followTask?.cancel()
        followTask = Task { [weak self] in
            guard let self else { return }
            await work(self)
        }
    }

    private func ready(_ route: ConnectionRoute, at url: String) {
        guard !Task.isCancelled else { return }
        baseURL = url
        hasConnected = true
        if phase != .ready(route) { phase = .ready(route) }
    }

    /// What to do when the server does not answer on the local network.
    private func lanUnavailable() async {
        if mode == .clinicWifi {
            phase = .failed("The clinic server does not answer at \(config.lanBaseUrl). "
                + "Check that this phone is on the clinic's Wi-Fi and that the server is running.")
        } else if TailnetNode.isAvailable {
            await followTailscale()
        } else {
            phase = .failed("The clinic server does not answer on this Wi-Fi network, "
                + "and this build does not include Tailscale.")
        }
    }

    /// Starts the node, then follows its state for as long as this route is used.
    private func followTailscale() async {
        phase = .connecting
        do {
            try await TailnetNode.start(hostname: Self.hostname)
            var forwarding = false
            var notRunning = 0
            while !Task.isCancelled {
                // Until Tailscale is carrying traffic, keep trying the clinic's
                // Wi-Fi address as well: the first check can simply have been too
                // early (the phone had just joined the network, or the server was
                // slow to answer), and a direct connection needs no sign-in.
                if !forwarding, mode == .automatic, await lanAnswers() {
                    ready(.lan, at: config.lanBaseUrl)
                    return
                }
                let status = try await TailnetNode.status()
                guard !Task.isCancelled else { return }
                let identity = [status.hostname, status.tailnet].filter { !$0.isEmpty }.joined(separator: " · ")
                if tailscaleIdentity != identity { tailscaleIdentity = identity.isEmpty ? nil : identity }
                if status.state == "Running" {
                    notRunning = 0
                    if !forwarding {
                        let url = try await TailnetNode.proxy(to: config.tailnetBaseUrl)
                        ready(.tailscale, at: url)
                        forwarding = true
                    }
                } else if status.state == "NeedsLogin", let url = URL(string: status.authUrl), url.scheme != nil {
                    forwarding = false
                    if phase != .needsLogin(url) { phase = .needsLogin(url) }
                } else if status.state == "NeedsMachineAuth" {
                    forwarding = false
                    if phase != .needsApproval { phase = .needsApproval }
                } else {
                    // Starting, or a brief hiccup after the phone wakes: do not
                    // cover a working screen until it has lasted a few seconds.
                    notRunning += 1
                    if !forwarding || notRunning > 3 {
                        forwarding = false
                        if phase != .connecting { phase = .connecting }
                    }
                }
                // Keep watching once connected: the sign-in can expire or be revoked.
                try await Task.sleep(for: .seconds(forwarding && notRunning == 0 ? 5 : 1.5))
            }
        } catch {
            if !Task.isCancelled { phase = .failed(error.localizedDescription) }
        }
    }

    /// Looks again, without disturbing the screen unless the answer changed.
    private func recheck() {
        guard started else { return }
        recheckTask?.cancel()
        recheckTask = Task {
            async let resumed = TailnetNode.resume(config.tailnetBaseUrl)
            var lan = false
            if mode != .tailscale {
                lan = await lanAnswers()
                // Wi-Fi can need a moment after the phone wakes up.
                if !lan, route == .lan, !Task.isCancelled { lan = await lanAnswers() }
            }
            let forwarder = await resumed
            guard !Task.isCancelled else { return }

            if route == .tailscale, let forwarder { baseURL = forwarder }
            if lan {
                followTask?.cancel()
                ready(.lan, at: config.lanBaseUrl)
            } else if route == .lan || isFailed {
                follow { manager in
                    if manager.mode == .tailscale {
                        await manager.followTailscale()
                    } else {
                        await manager.lanUnavailable()
                    }
                }
            }
        }
    }

    private var isFailed: Bool {
        if case .failed = phase { return true }
        return false
    }

    /// Whether the clinic server itself answers at its Wi-Fi address.
    private func lanAnswers() async -> Bool {
        guard let url = URL(string: config.lanBaseUrl + "/healthz"),
              let (data, response) = try? await Self.probeSession.data(from: url),
              (response as? HTTPURLResponse)?.statusCode == 200,
              let body = try? JSONDecoder().decode([String: String].self, from: data) else { return false }
        return body["status"] == "ok"
    }

    /// This phone's name in the Tailscale admin console.
    private static var hostname: String {
        let device = UIDevice.current.name.lowercased()
            .replacing(#/[^a-z0-9]+/#, with: "-")
            .prefix(30)
            .trimmingCharacters(in: CharacterSet(charactersIn: "-"))
        return "ragini-ios-\(device.isEmpty ? "phone" : device)"
    }
}
