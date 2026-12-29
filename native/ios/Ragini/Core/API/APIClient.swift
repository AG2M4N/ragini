import Foundation

enum HTTPMethod: String, Sendable {
    case get = "GET", post = "POST", put = "PUT", patch = "PATCH", delete = "DELETE"
}

/// Sends requests to the clinic server: adds the bearer token, renews it once
/// on a 401 (concurrent 401s share one renewal), and turns failures into
/// `APIError`. Screens use the typed calls in `API`, not this.
actor APIClient {
    enum Auth: Sendable {
        /// The signed-in user's token, with renewal.
        case session
        /// No token — sign-in, recovery.
        case none
        /// Exactly this token, no renewal.
        case token(String)
    }

    private enum RefreshOutcome: Sendable {
        case renewed(String)
        case rejected
        case failed(APIError)
    }

    private let baseURL: @Sendable (_ isRead: Bool) async throws -> String
    private let tokens: TokenStore
    private let urlSession: URLSession
    private var onAuthExpired: @Sendable () async -> Void
    private var refreshTask: Task<RefreshOutcome, Never>?
    /// Called when a request could not be delivered at all; returns whether
    /// the connection was repaired and the request is worth sending again.
    private var onConnectionLost: @Sendable () async -> Bool = { false }

    /// - Parameter baseURL: asked before every request, because the address
    ///   changes at runtime (clinic Wi-Fi ↔ Tailscale forwarder). It may wait
    ///   until there is a connection, or throw; it is told whether the request
    ///   only reads.
    /// - Parameter onAuthExpired: called after the tokens were cleared because
    ///   the server no longer accepts them.
    init(baseURL: @escaping @Sendable (_ isRead: Bool) async throws -> String,
         tokens: TokenStore,
         urlSession: URLSession = APIClient.defaultURLSession(),
         onAuthExpired: @escaping @Sendable () async -> Void = {}) {
        self.baseURL = baseURL
        self.tokens = tokens
        self.urlSession = urlSession
        self.onAuthExpired = onAuthExpired
    }

    /// Nothing is cached on disk: responses contain patient data.
    static func defaultURLSession() -> URLSession {
        let c = URLSessionConfiguration.ephemeral
        c.urlCache = nil
        c.requestCachePolicy = .reloadIgnoringLocalCacheData
        c.httpCookieStorage = nil
        c.timeoutIntervalForRequest = 30
        return URLSession(configuration: c)
    }

    func setOnAuthExpired(_ handler: @escaping @Sendable () async -> Void) {
        onAuthExpired = handler
    }

    func setOnConnectionLost(_ handler: @escaping @Sendable () async -> Bool) {
        onConnectionLost = handler
    }

    // MARK: Calls

    /// A call whose JSON response is decoded as `T`.
    func send<T: Decodable>(_ method: HTTPMethod, _ path: String,
                            query: [(String, String?)] = [],
                            body: (any Encodable & Sendable)? = nil,
                            auth: Auth = .session,
                            timeout: TimeInterval? = nil) async throws -> T {
        let data = try await data(method, path, query: query, body: body, auth: auth, timeout: timeout)
        do {
            return try JSONDecoder().decode(T.self, from: data)
        } catch {
            #if DEBUG
            print("Could not decode \(T.self) from \(path): \(error)")
            #endif
            throw APIError(status: 0, message: "The server sent a reply this app does not understand.", body: data)
        }
    }

    /// A call whose response body is returned as is (PDFs).
    func data(_ method: HTTPMethod, _ path: String,
              query: [(String, String?)] = [],
              body: (any Encodable & Sendable)? = nil,
              accept: String = "application/json",
              auth: Auth = .session,
              timeout: TimeInterval? = nil) async throws -> Data {
        guard method == .get, case .session = auth else {
            // What was read before a change must not pass for what is there after it.
            reads = [:]
            defer { reads = [:] }
            return try await fetch(method, path, query: query, body: body, accept: accept, auth: auth, timeout: timeout)
        }
        let key = ([path, accept] + query.map { "\($0)=\($1 ?? "")" }).joined(separator: "\n")
        return try await shareRead(key) {
            try await self.fetch(method, path, query: query, body: body, accept: accept, auth: auth, timeout: timeout)
        }
    }

    // MARK: Identical reads

    /// A read on its way, and how many callers are waiting for it.
    private struct Read {
        let id = UUID()
        let task: Task<Data, Error>
        var callers = 0
    }

    private var reads: [String: Read] = [:]

    /// Asking twice for the same thing at the same time gets one request and one
    /// answer: every request counts when it goes through a relay.
    private func shareRead(_ key: String, _ fetch: @escaping @Sendable () async throws -> Data) async throws -> Data {
        var read = reads[key] ?? Read(task: Task { try await fetch() })
        read.callers += 1
        reads[key] = read
        let id = read.id, task = read.task
        let result = await withTaskCancellationHandler {
            await task.result
        } onCancel: {
            Task { await self.leave(key, id) }
        }
        if reads[key]?.id == id { reads[key] = nil }
        try Task.checkCancellation()
        return try result.get()
    }

    /// One caller has lost interest; when it was the last, the request stops.
    private func leave(_ key: String, _ id: UUID) {
        guard reads[key]?.id == id else { return }
        reads[key]?.callers -= 1
        if reads[key]?.callers == 0 {
            reads[key]?.task.cancel()
            reads[key] = nil
        }
    }

    private func fetch(_ method: HTTPMethod, _ path: String, query: [(String, String?)],
                       body: (any Encodable & Sendable)?, accept: String, auth: Auth,
                       timeout: TimeInterval?) async throws -> Data {
        let payload = try body.map { try JSONEncoder().encode($0) }

        func attempt(token: String?) async throws -> (Data, Int) {
            var req = URLRequest(url: try await url(path, query, isRead: method == .get))
            req.httpMethod = method.rawValue
            req.setValue(accept, forHTTPHeaderField: "Accept")
            if let payload {
                req.httpBody = payload
                req.setValue("application/json", forHTTPHeaderField: "Content-Type")
            }
            if let token { req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization") }
            if let timeout { req.timeoutInterval = timeout }
            return try await perform(req)
        }

        let token: String?
        switch auth {
        case .session: token = tokens.state.accessToken
        case .none: token = nil
        case .token(let t): token = t
        }

        var data: Data
        var status: Int
        do {
            (data, status) = try await attempt(token: token)
        } catch let lost as Undelivered {
            // Nothing reached the server, so sending again cannot repeat an
            // action. Typical cause: iOS closed the Tailscale forwarder's
            // socket while the app was in the background.
            guard await onConnectionLost() else { throw lost.error }
            do {
                (data, status) = try await attempt(token: token)
            } catch let again as Undelivered {
                throw again.error
            }
        }
        if status == 401, case .session = auth, tokens.state.refreshToken != nil {
            switch await refresh(replacing: token) {
            case .renewed(let fresh): (data, status) = try await attempt(token: fresh)
            case .rejected: break // signed out; report the original 401
            case .failed(let error): throw error
            }
        }
        guard (200..<300).contains(status) else { throw APIError.from(status: status, body: data) }
        return data
    }

    // MARK: Token renewal

    private func refresh(replacing used: String?) async -> RefreshOutcome {
        if let running = refreshTask { return await running.value }
        let state = tokens.state
        // Another request renewed the token while this one was in flight.
        if let current = state.accessToken, current != used { return .renewed(current) }
        guard let refreshToken = state.refreshToken else { return .rejected }

        let task = Task { await renew(with: refreshToken) }
        refreshTask = task
        let outcome = await task.value
        refreshTask = nil
        return outcome
    }

    /// Signs the user out only when the server refuses the refresh token. Being
    /// offline, or a server/forwarder error, leaves the session alone.
    private func renew(with refreshToken: String) async -> RefreshOutcome {
        do {
            var req = URLRequest(url: try await url("/auth/refresh", [], isRead: false))
            req.httpMethod = "POST"
            req.setValue("application/json", forHTTPHeaderField: "Content-Type")
            req.httpBody = try JSONEncoder().encode(["refresh_token": refreshToken])
            let (data, status) = try await perform(req)
            if (200..<300).contains(status) {
                let fresh = try JSONDecoder().decode(RefreshResponse.self, from: data).accessToken
                tokens.update { if $0.refreshToken == refreshToken { $0.accessToken = fresh } }
                return .renewed(fresh)
            }
            guard [400, 401, 403, 422].contains(status) else {
                return .failed(.from(status: status, body: data))
            }
            var expired = false
            tokens.update {
                // Unless the user signed out or in again in the meantime.
                if $0.refreshToken == refreshToken { $0 = .signedOut; expired = true }
            }
            if expired { await onAuthExpired() }
            return .rejected
        } catch let error as APIError {
            return .failed(error)
        } catch let lost as Undelivered {
            return .failed(lost.error)
        } catch {
            return .failed(APIError(status: 0, message: error.localizedDescription))
        }
    }

    // MARK: Plumbing

    private func perform(_ req: URLRequest) async throws -> (Data, Int) {
        do {
            let (data, response) = try await urlSession.data(for: req)
            guard let http = response as? HTTPURLResponse else {
                throw APIError(status: 0, message: "Unexpected reply from the server.")
            }
            return (data, http.statusCode)
        } catch let error as URLError {
            if error.code == .cancelled { throw CancellationError() }
            let failure = APIError(status: 0, message: Self.describe(error))
            // Refused outright, or (for a read) dropped before any answer.
            let undelivered = error.code == .cannotConnectToHost
                || (error.code == .networkConnectionLost && req.httpMethod == "GET")
            if undelivered { throw Undelivered(error: failure) }
            throw failure
        }
    }

    /// A request that certainly did not take effect on the server.
    private struct Undelivered: Error {
        let error: APIError
    }

    private static func describe(_ error: URLError) -> String {
        switch error.code {
        case .timedOut: return "The clinic server took too long to answer."
        case .notConnectedToInternet: return "This phone is offline."
        case .cannotConnectToHost, .cannotFindHost, .networkConnectionLost, .dnsLookupFailed:
            return "Could not reach the clinic server."
        default: return error.localizedDescription
        }
    }

    private func url(_ path: String, _ query: [(String, String?)], isRead: Bool) async throws -> URL {
        var base = try await baseURL(isRead)
        while base.hasSuffix("/") { base.removeLast() }
        let pairs = query.compactMap { key, value in
            value.map { "\(key.urlEscaped)=\($0.urlEscaped)" }
        }
        let qs = pairs.isEmpty ? "" : "?" + pairs.joined(separator: "&")
        guard let url = URL(string: base + path + qs), url.host != nil else {
            throw APIError(status: 0, message: "The server address is not valid: \(base)")
        }
        return url
    }
}

extension String {
    /// Percent-encoded for one query value or path segment. ("+" is escaped too:
    /// in a query the server would read it as a space.)
    var urlEscaped: String {
        let allowed = CharacterSet(charactersIn:
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~")
        return addingPercentEncoding(withAllowedCharacters: allowed) ?? self
    }
}
