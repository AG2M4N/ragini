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
    /// Tries the clinic's Wi-Fi while Tailscale is starting.
    @ObservationIgnored private var lanWatch: Task<Void, Never>?
    @ObservationIgnored private var recheckTask: Task<Void, Never>?
    /// Makes sure the Tailscale forwarder is still there.
    @ObservationIgnored private var forwarderTask: Task<Void, Never>?
    /// Requests waiting for a connection.
    @ObservationIgnored private var waiting: [UUID: CheckedContinuation<Void, Error>] = [:]
    @ObservationIgnored private var repairTask: Task<Bool, Never>?
    @ObservationIgnored private var lastRepair = Date.distantPast
    /// This phone's name and the Tailscale network it joined, once known —
    /// shown so that a sign-in to the wrong network is easy to spot.
    private(set) var tailscaleIdentity: String?
    @ObservationIgnored private let pathMonitor = NWPathMonitor()
    @ObservationIgnored private var started = false

    private static let modeKey = "connectionMode"
    private static let lastWasTailscaleKey = "lastRouteWasTailscale"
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
        if mode == .automatic, UserDefaults.standard.bool(forKey: Self.lastWasTailscaleKey) {
            // Probably needed again, and it takes seconds: start it while the
            // clinic's Wi-Fi is being tried.
            Task { try? await TailnetNode.start(hostname: Self.hostname) }
        }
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
            await self.settle()
            // While another route is being set up, sending again waits for it.
            return !self.isFailed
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

    // MARK: Requests

    /// The base URL for the next request, once there is a connection. A read
    /// waits as long as it takes: its screen already shows the last known
    /// figures, and is updated the moment the connection is up. Anything else
    /// was asked for by the user just now, and gives up after a while.
    func requestBaseURL(isRead: Bool) async throws -> String {
        await settle()
        while !isReady {
            if !isRead, isFailed { throw Self.notConnected }
            try await waitUntilReady(limit: isRead ? nil : .seconds(20))
            await settle()
        }
        return baseURL
    }

    private static let notConnected = APIError(
        status: 0, message: "Not connected to the clinic server yet. Try again in a moment.")

    /// Waits for checks that may change the address of the current route — not
    /// for the clinic's Wi-Fi to be tried while Tailscale works.
    private func settle() async {
        if route == .tailscale { await forwarderTask?.value }
        while route == .lan, let task = recheckTask {
            await task.value
            if recheckTask == task { recheckTask = nil } // else a newer check began
        }
    }

    private func waitUntilReady(limit: Duration?) async throws {
        let id = UUID()
        let timer = limit.map { limit in
            Task { [weak self] in
                try await Task.sleep(for: limit)
                self?.endWait(id, .failure(Self.notConnected))
            }
        }
        defer { timer?.cancel() }
        try await withTaskCancellationHandler {
            try await withCheckedThrowingContinuation { (continuation: CheckedContinuation<Void, Error>) in
                if Task.isCancelled {
                    continuation.resume(throwing: CancellationError())
                } else {
                    waiting[id] = continuation
                }
            }
        } onCancel: {
            Task { @MainActor [weak self] in self?.endWait(id, .failure(CancellationError())) }
        }
    }

    private func endWait(_ id: UUID, _ result: Result<Void, Error>) {
        waiting.removeValue(forKey: id)?.resume(with: result)
    }

    // MARK: Following the connection

    /// Replaces whatever is being followed now.
    private func follow(_ work: @escaping @MainActor (ConnectionManager) async -> Void) {
        followTask?.cancel()
        lanWatch?.cancel()
        followTask = Task { [weak self] in
            guard let self else { return }
            await work(self)
        }
    }

    private func ready(_ route: ConnectionRoute, at url: String) {
        guard !Task.isCancelled else { return }
        baseURL = url
        UserDefaults.standard.set(route == .tailscale, forKey: Self.lastWasTailscaleKey)
        if phase != .ready(route) { phase = .ready(route) }
        for id in Array(waiting.keys) { endWait(id, .success(())) }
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
        if mode == .automatic { watchForLan() }
        do {
            try await TailnetNode.start(hostname: Self.hostname)
            let began = Date()
            var forwarding = false
            var notRunning = 0
            func lost() {
                guard forwarding else { return }
                forwarding = false
                if mode == .automatic { watchForLan() }
            }
            while !Task.isCancelled {
                let status = try await TailnetNode.status()
                guard !Task.isCancelled else { return }
                // Before the sign-in there is a name but no network.
                let identity = status.tailnet.isEmpty ? "" : "\(status.hostname) · \(status.tailnet)"
                if (tailscaleIdentity ?? "") != identity { tailscaleIdentity = identity.isEmpty ? nil : identity }
                if status.state == "Running" {
                    notRunning = 0
                    if !forwarding {
                        let url = try await TailnetNode.proxy(to: config.tailnetBaseUrl)
                        guard !Task.isCancelled else { return }
                        ready(.tailscale, at: url)
                        forwarding = true
                        lanWatch?.cancel()
                    }
                } else if status.state == "NeedsLogin", let url = URL(string: status.authUrl), url.scheme != nil {
                    lost()
                    if phase != .needsLogin(url) { phase = .needsLogin(url) }
                } else if status.state == "NeedsMachineAuth" {
                    lost()
                    if phase != .needsApproval { phase = .needsApproval }
                } else {
                    // Starting, or a brief hiccup after the phone wakes: do not
                    // report it until it has lasted a few seconds.
                    notRunning += 1
                    if !forwarding || notRunning > 3 {
                        lost()
                        if phase != .connecting { phase = .connecting }
                    }
                }
                // Keep watching once connected: the sign-in can expire or be
                // revoked. While starting, every moment counts.
                let starting = !forwarding && Date().timeIntervalSince(began) < 15
                try await Task.sleep(for: .seconds(starting ? 0.25 : forwarding && notRunning == 0 ? 5 : 1.5))
            }
        } catch {
            if !Task.isCancelled { phase = .failed(error.localizedDescription) }
        }
    }

    /// Until Tailscale is carrying traffic, keeps trying the clinic's Wi-Fi
    /// address as well: the first check can simply have been too early (the
    /// phone had just joined the network, or the server was slow to answer),
    /// and a direct connection needs no sign-in.
    private func watchForLan() {
        lanWatch?.cancel()
        lanWatch = Task { [weak self] in
            while !Task.isCancelled {
                guard let self else { return }
                if await self.lanAnswers(), !Task.isCancelled {
                    self.followTask?.cancel()
                    self.ready(.lan, at: self.config.lanBaseUrl)
                    return
                }
                try? await Task.sleep(for: .seconds(1.5))
            }
        }
    }

    /// Looks again, without disturbing the screen unless the answer changed.
    private func recheck() {
        guard started else { return }
        // First what requests are waiting for: iOS closes the forwarder's socket
        // while the app is in the background.
        forwarderTask = Task {
            let forwarder = await TailnetNode.resume(config.tailnetBaseUrl)
            if route == .tailscale, let forwarder { baseURL = forwarder }
        }
        recheckTask?.cancel()
        guard mode != .tailscale || isFailed else { return }
        recheckTask = Task {
            var lan = false
            if mode != .tailscale {
                lan = await lanAnswers()
                // Wi-Fi can need a moment after the phone wakes up.
                if !lan, route == .lan, !Task.isCancelled { lan = await lanAnswers() }
            }
            guard !Task.isCancelled else { return }
            if lan {
                followTask?.cancel()
                lanWatch?.cancel()
                ready(.lan, at: config.lanBaseUrl)
            } else if route == .lan || isFailed {
                phase = .connecting // from here on requests wait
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
