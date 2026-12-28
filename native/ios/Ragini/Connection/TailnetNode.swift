import Foundation
#if canImport(Tailnet)
import Tailnet
#endif

/// Swift face of the embedded Tailscale node (the Go framework `Tailnet`).
/// Every call can block for a moment, so all of them run off the main actor.
/// Without the framework `isAvailable` is false and the calls throw.
enum TailnetNode {
    struct Status: Decodable, Sendable {
        /// Off, NoState, NeedsLogin, NeedsMachineAuth, Starting, Running, Stopped
        let state: String
        let authUrl: String
        let hostname: String
        let tailnet: String
        let ip: String
        let health: [String]
        let error: String
    }

    struct Failure: LocalizedError {
        let message: String
        var errorDescription: String? { message }
    }

    /// Safe to call again while running.
    static func start(hostname: String) async throws {
        try await background {
            let dir = try stateDirectory()
            try core.start(dir, hostname)
        }
    }

    static func status() async throws -> Status {
        try await background {
            try JSONDecoder().decode(Status.self, from: Data(core.state().utf8))
        }
    }

    /// Opens (or finds) the local forwarder to `target`; returns the base URL to
    /// use in its place.
    static func proxy(to target: String) async throws -> String {
        try await background { try core.proxy(target) }
    }

    /// iOS closes the forwarder's socket while the app is suspended; this
    /// reopens it. Returns its base URL, or nil if there is no forwarder.
    static func resume(_ target: String) async -> String? {
        let url = try? await background { core.resume(target) }
        return url?.isEmpty == false ? url : nil
    }

    /// Removes this phone from the Tailscale network.
    static func logout() async throws { try await background { try core.logout() } }

    static func stop() async { try? await background { core.stop() } }

    static func logs() async -> String { (try? await background { core.logs() }) ?? "" }

    private static func background<T: Sendable>(_ work: @escaping @Sendable () throws -> T) async throws -> T {
        try await withCheckedThrowingContinuation { continuation in
            DispatchQueue.global(qos: .userInitiated).async {
                continuation.resume(with: Result(catching: work))
            }
        }
    }

    /// Holds the node's identity, so it must persist — and must not be backed
    /// up, or the device key could end up on another phone.
    private static func stateDirectory() throws -> String {
        let base = try FileManager.default.url(for: .applicationSupportDirectory, in: .userDomainMask,
                                               appropriateFor: nil, create: true)
        var dir = base.appendingPathComponent("tailnet", isDirectory: true)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try dir.setResourceValues(values)
        return dir.path
    }

    #if canImport(Tailnet)
    static let isAvailable = true

    private enum core {
        static func start(_ dir: String, _ hostname: String) throws {
            try check { TailnetStart(dir, hostname, $0) }
        }
        static func state() -> String { TailnetState() }
        static func proxy(_ target: String) throws -> String {
            var error: NSError?
            let url = TailnetProxy(target, &error)
            if let error { throw Failure(message: error.localizedDescription) }
            return url
        }
        static func resume(_ target: String) -> String { TailnetResume(target) }
        static func logout() throws { try check { TailnetLogout($0) } }
        static func stop() { TailnetStop() }
        static func logs() -> String { TailnetLogs() }

        private static func check(_ call: (NSErrorPointer) -> Bool) throws {
            var error: NSError?
            let ok = call(&error)
            if !ok { throw Failure(message: error?.localizedDescription ?? "Tailscale failed.") }
        }
    }
    #else
    static let isAvailable = false

    private enum core {
        private static let missing = Failure(message: "This build does not include Tailscale.")
        static func start(_ dir: String, _ hostname: String) throws { throw missing }
        static func state() -> String { "" }
        static func proxy(_ target: String) throws -> String { throw missing }
        static func resume(_ target: String) -> String { "" }
        static func logout() throws { throw missing }
        static func stop() {}
        static func logs() -> String { "" }
    }
    #endif
}
