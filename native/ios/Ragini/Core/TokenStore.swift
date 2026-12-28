import Foundation

/// Everything that makes up a signed-in session.
struct AuthState: Equatable, Sendable {
    var accessToken: String?
    var refreshToken: String?
    var user: User?

    static let signedOut = AuthState()
    var isSignedIn: Bool { accessToken != nil && user != nil }
}

/// Where the session lives. Implementations must be safe to call from any thread.
protocol TokenStore: AnyObject, Sendable {
    var state: AuthState { get }
    /// Applies `change` to the current state and stores the result, atomically.
    func update(_ change: (inout AuthState) -> Void)
}

extension TokenStore {
    func clear() { update { $0 = .signedOut } }
}

final class InMemoryTokenStore: TokenStore, @unchecked Sendable {
    private let lock = NSLock()
    private var _state: AuthState

    init(_ state: AuthState = .signedOut) { _state = state }

    var state: AuthState { lock.withLock { _state } }

    func update(_ change: (inout AuthState) -> Void) {
        lock.withLock { change(&_state) }
    }
}
