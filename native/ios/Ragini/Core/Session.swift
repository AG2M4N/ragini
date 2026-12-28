import Foundation

/// Signing in and out, and who is signed in. Not observable: views read
/// `AppModel`, which mirrors this.
final class Session: Sendable {
    let tokens: TokenStore
    let client: APIClient
    let api: API

    init(tokens: TokenStore, client: APIClient) {
        self.tokens = tokens
        self.client = client
        self.api = API(client)
    }

    var currentUser: User? {
        let s = tokens.state
        return s.isSignedIn ? s.user : nil
    }

    func hasRole(_ allowed: UserRole...) -> Bool {
        currentUser.map { allowed.contains($0.role) } ?? false
    }

    /// Throws an `APIError` with status 409 when the account is signed in on
    /// another device; `force` signs that device out instead.
    @discardableResult
    func login(username: String, password: String, force: Bool = false) async throws -> User {
        let r = try await api.auth.login(username: username, password: password, force: force)
        tokens.update {
            $0 = AuthState(accessToken: r.accessToken, refreshToken: r.refreshToken, user: r.user)
        }
        return r.user
    }

    /// Re-reads the signed-in user from the server and stores it.
    @discardableResult
    func reloadUser() async throws -> User {
        let user = try await api.auth.me()
        tokens.update { if $0.user?.id == user.id { $0.user = user } }
        return user
    }

    /// Signs out on this phone at once, then tells the server (best effort).
    ///
    /// The server only accepts a logout that carries a valid access token. If it
    /// never gets one, the old session stays open and the next sign-in asks
    /// "already signed in elsewhere", so an expired token is renewed first.
    func logout() async {
        let old = tokens.state
        tokens.clear()
        guard let refresh = old.refreshToken else { return }
        do {
            do {
                guard let access = old.accessToken else { throw APIError(status: 401, message: "") }
                try await api.auth.logout(refreshToken: refresh, accessToken: access)
            } catch let e as APIError where e.status == 401 {
                let access = try await api.auth.refresh(refreshToken: refresh).accessToken
                try await api.auth.logout(refreshToken: refresh, accessToken: access)
            }
        } catch {
            // Offline or already revoked: this phone is signed out either way.
        }
    }
}
