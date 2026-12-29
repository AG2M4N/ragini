import SwiftUI

/// The app's root state: who is signed in and how the server is reached.
/// Views get it with `@Environment(AppModel.self) private var model`.
@MainActor @Observable
final class AppModel {
    enum Stage {
        /// Reading the stored session.
        case loading
        /// Signed in, but the server has not been reached yet since launch.
        case connecting
        case login
        case main
    }

    let connection: ConnectionManager
    @ObservationIgnored let session: Session
    /// Mirrors the session's user so views update when it changes.
    private(set) var user: User?
    private(set) var isLoaded = false
    /// Why the user is back at the login screen, when they did not sign out.
    private(set) var loginNotice: String?
    @ObservationIgnored private var signingOut: Task<Void, Never>?

    /// Every server call: `try await model.api.records.list(…)`.
    var api: API { session.api }
    var isOwner: Bool { user?.role == .owner }

    var stage: Stage {
        if !isLoaded { return .loading }
        if user == nil { return .login }
        return connection.hasConnected ? .main : .connecting
    }

    init() {
        let connection = ConnectionManager()
        let tokens = KeychainTokenStore()
        self.connection = connection
        session = Session(tokens: tokens, client: APIClient(
            baseURL: { await connection.requestBaseURL() },
            tokens: tokens))
    }

    /// Call once, at launch.
    func start() async {
        guard !isLoaded else { return }
        await session.client.setOnAuthExpired { [weak self] in await self?.sessionExpired() }
        await session.client.setOnConnectionLost { [connection] in await connection.repair() }
        user = session.currentUser
        isLoaded = true
        connection.start()
    }

    /// Throws an `APIError` with status 409 when the account is in use on
    /// another device; pass `force` to sign that device out.
    func login(username: String, password: String, force: Bool = false) async throws {
        // Let the server hear about the previous sign-out first, or it would
        // answer "already signed in elsewhere".
        await signingOut?.value
        user = try await session.login(username: username, password: password, force: force)
        loginNotice = nil
    }

    /// Re-reads the signed-in user from the server, e.g. after an owner edits
    /// their own name or role. Keeps the current value if the request fails.
    func reloadUser() async {
        if let fresh = try? await session.reloadUser() { user = fresh }
    }

    /// Back to the login screen immediately; the server is told in the background.
    func logout() {
        user = nil
        loginNotice = nil
        signingOut = Task { [session] in await session.logout() }
    }

    private func sessionExpired() {
        // A sign-in may have completed while this was on its way.
        guard session.currentUser == nil, user != nil else { return }
        user = nil
        loginNotice = "You have been signed out: the session expired, or this account signed in on another device."
    }
}
