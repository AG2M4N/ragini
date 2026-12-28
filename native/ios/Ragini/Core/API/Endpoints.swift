import Foundation

/// Every server call, grouped as in shared/src/api/endpoints.ts:
/// `try await model.api.records.list(...)`.
struct API: Sendable {
    let auth: AuthAPI
    let records: RecordsAPI
    let stats: StatsAPI
    let audit: AuditAPI
    let reports: ReportsAPI
    let users: UsersAPI
    let agentKeys: AgentKeysAPI
    let agentHealth: AgentHealthAPI
    let backups: BackupsAPI
    let config: ConfigAPI

    init(_ c: APIClient) {
        auth = AuthAPI(c: c)
        records = RecordsAPI(c: c)
        stats = StatsAPI(c: c)
        audit = AuditAPI(c: c)
        reports = ReportsAPI(c: c)
        users = UsersAPI(c: c)
        agentKeys = AgentKeysAPI(c: c)
        agentHealth = AgentHealthAPI(c: c)
        backups = BackupsAPI(c: c)
        config = ConfigAPI(c: c)
    }
}

// MARK: - Auth

struct AuthAPI: Sendable {
    fileprivate let c: APIClient

    /// Use `AppModel.login`, which also stores the session.
    func login(username: String, password: String, force: Bool = false) async throws -> LoginResponse {
        struct Body: Encodable { let username, password: String; let force: Bool }
        return try await c.send(.post, "/auth/login",
                                body: Body(username: username, password: password, force: force),
                                auth: .none)
    }

    /// Use `AppModel.logout`, which also clears the session.
    @discardableResult
    func logout(refreshToken: String, accessToken: String) async throws -> StatusResult {
        try await c.send(.post, "/auth/logout", body: ["refresh_token": refreshToken],
                         auth: .token(accessToken), timeout: 8)
    }

    func refresh(refreshToken: String) async throws -> RefreshResponse {
        try await c.send(.post, "/auth/refresh", body: ["refresh_token": refreshToken],
                         auth: .none, timeout: 8)
    }

    func me() async throws -> User { try await c.send(.get, "/auth/me") }

    /// The server ends every session of the user: sign out afterwards.
    @discardableResult
    func changePassword(current: String, new: String) async throws -> StatusResult {
        try await c.send(.post, "/auth/change-password",
                         body: ["current_password": current, "new_password": new])
    }

    /// Whether "Forgot password" can work at all. Needs no sign-in.
    func recoveryStatus() async throws -> RecoveryStatus {
        try await c.send(.get, "/auth/recovery-status", auth: .none)
    }

    /// Owner only. The recovery password must have at least 12 characters.
    @discardableResult
    func setRecovery(currentPassword: String, newRecoveryPassword: String) async throws -> StatusResult {
        try await c.send(.post, "/auth/set-recovery",
                         body: ["current_password": currentPassword,
                                "new_recovery_password": newRecoveryPassword])
    }

    /// Forgot password. Needs no sign-in.
    @discardableResult
    func recover(username: String, recoveryPassword: String, newPassword: String) async throws -> StatusResult {
        try await c.send(.post, "/auth/recover",
                         body: ["username": username,
                                "recovery_password": recoveryPassword,
                                "new_password": newPassword],
                         auth: .none)
    }
}

// MARK: - Records

struct RecordsAPI: Sendable {
    fileprivate let c: APIClient

    func list(_ q: RecordsQuery = RecordsQuery()) async throws -> RecordsPage {
        func nonEmpty(_ s: String?) -> String? { s?.isEmpty == true ? nil : s }
        return try await c.send(.get, "/records", query: [
            ("date", nonEmpty(q.date)),
            ("paid_status", nonEmpty(q.paidStatus)),
            ("search", nonEmpty(q.search)),
            ("report_status", q.reportStatus?.rawValue),
            ("limit", q.limit.map(String.init)),
            ("offset", q.offset.map(String.init)),
        ])
    }

    func detail(_ id: Int) async throws -> RecordDetail {
        try await c.send(.get, "/records/\(id)")
    }

    /// Previous versions, oldest first.
    func history(_ id: Int) async throws -> [RecordDetail] {
        try await c.send(.get, "/records/\(id)/history")
    }

    /// `status` is "noop" when nothing was sent.
    @discardableResult
    func updateContact(_ id: Int, _ body: ContactUpdate) async throws -> StatusResult {
        try await c.send(.patch, "/records/\(id)/contact", body: body)
    }

    func reportPDF(_ id: Int) async throws -> Data {
        try await c.data(.get, "/records/\(id)/report", accept: "application/pdf")
    }

    /// Booking bill (thermal receipt), rendered on demand by the server.
    func billPDF(_ id: Int) async throws -> Data {
        try await c.data(.get, "/records/\(id)/bill.pdf", accept: "application/pdf")
    }

    /// Prints the bill on the clinic's thermal printer.
    @discardableResult
    func printBill(_ id: Int) async throws -> PrintResult {
        try await c.send(.post, "/records/\(id)/print")
    }

    /// Labels of the printers `printReport` can use.
    func reportPrinters() async throws -> [String] {
        let r: ReportPrinters = try await c.send(.get, "/report-printers")
        return r.printers
    }

    /// Prints the raw (un-branded) report; nil = the first configured printer.
    @discardableResult
    func printReport(_ id: Int, printer: String? = nil) async throws -> PrintResult {
        struct Body: Encodable { let printer: String? }
        return try await c.send(.post, "/records/\(id)/print-report", body: Body(printer: printer))
    }

    /// Throws status 409 when the patient has dues, unless `confirmWithDues`.
    @discardableResult
    func sendReport(_ id: Int, confirmWithDues: Bool = false) async throws -> SendReportResult {
        try await c.send(.post, "/records/\(id)/send-report",
                         body: ["confirm_with_dues": confirmWithDues])
    }

    /// Throws status 403 when the owner password is wrong.
    func edit(_ id: Int, _ body: RecordEdit) async throws -> RecordDetail {
        try await c.send(.patch, "/records/\(id)", body: body)
    }

    /// Permanent. Throws status 403 when the owner password is wrong.
    @discardableResult
    func delete(_ id: Int, ownerPassword: String) async throws -> RecordActionResult {
        try await c.send(.post, "/records/\(id)/delete", body: ["owner_password": ownerPassword])
    }
}

// MARK: - Stats / audit

struct StatsAPI: Sendable {
    fileprivate let c: APIClient

    func get() async throws -> Stats { try await c.send(.get, "/stats") }
}

struct AuditAPI: Sendable {
    fileprivate let c: APIClient

    /// Newest first. Owner only.
    func list(_ q: AuditQuery = AuditQuery()) async throws -> [AuditEntry] {
        try await c.send(.get, "/audit", query: [
            ("actor_id", q.actorId),
            ("entity_type", q.entityType),
            ("entity_id", q.entityId),
            ("limit", q.limit.map(String.init)),
            ("offset", q.offset.map(String.init)),
        ])
    }
}

// MARK: - Reports waiting for a record

struct ReportsAPI: Sendable {
    fileprivate let c: APIClient

    func pending() async throws -> [PendingReport] { try await c.send(.get, "/reports/pending") }
    func mismatch() async throws -> [PendingReport] { try await c.send(.get, "/reports/mismatch") }
    func stuck() async throws -> [PendingReport] { try await c.send(.get, "/reports/stuck") }

    @discardableResult
    func retryPending() async throws -> StatusResult {
        try await c.send(.post, "/reports/retry-pending", timeout: 120)
    }

    @discardableResult
    func retryOne(_ pendingId: Int) async throws -> RetryResult {
        try await c.send(.post, "/reports/\(pendingId)/retry", timeout: 60)
    }

    @discardableResult
    func assign(_ pendingId: Int, toRecord recordId: Int) async throws -> RecordActionResult {
        try await c.send(.post, "/reports/\(pendingId)/assign/\(recordId)", timeout: 60)
    }

    @discardableResult
    func discard(_ pendingId: Int) async throws -> StatusResult {
        try await c.send(.delete, "/reports/\(pendingId)")
    }
}

// MARK: - Owner only

struct UsersAPI: Sendable {
    fileprivate let c: APIClient

    func list() async throws -> [User] { try await c.send(.get, "/users") }

    @discardableResult
    func create(_ body: NewUser) async throws -> User {
        try await c.send(.post, "/users", body: body)
    }

    @discardableResult
    func update(_ id: Int, _ body: UserUpdate) async throws -> StatusResult {
        try await c.send(.put, "/users/\(id)", body: body)
    }
}

struct AgentKeysAPI: Sendable {
    fileprivate let c: APIClient

    func list() async throws -> [AgentKey] { try await c.send(.get, "/agent-keys") }

    func create(agentId: String, description: String? = nil) async throws -> NewAgentKey {
        struct Body: Encodable { let agent_id: String; let description: String? }
        return try await c.send(.post, "/agent-keys",
                                body: Body(agent_id: agentId, description: description))
    }

    @discardableResult
    func revoke(agentId: String) async throws -> StatusResult {
        try await c.send(.delete, "/agent-keys/\(agentId.urlEscaped)")
    }
}

struct AgentHealthAPI: Sendable {
    fileprivate let c: APIClient

    func list() async throws -> [AgentHealth] { try await c.send(.get, "/agents/health") }

    /// Deletes a stuck item so the agent stops retrying it. `itemId` is the
    /// queue item's `id`, or the `name` of a failed file.
    @discardableResult
    func cancel(agentId: String, type: AgentFailureType, itemId: String) async throws -> StatusResult {
        try await c.send(.post, "/agents/\(agentId.urlEscaped)/failures/cancel",
                         body: ["item_type": type.rawValue, "item_id": itemId])
    }
}

struct BackupsAPI: Sendable {
    fileprivate let c: APIClient

    @discardableResult
    func run() async throws -> StatusResult { try await c.send(.post, "/backup", timeout: 120) }

    /// Newest first.
    func list() async throws -> [BackupSnapshot] { try await c.send(.get, "/backups") }

    @discardableResult
    func restore(timestamp: String) async throws -> RestoreResult {
        try await c.send(.post, "/restore/\(timestamp.urlEscaped)", timeout: 120)
    }
}

struct ConfigAPI: Sendable {
    fileprivate let c: APIClient

    func get() async throws -> [String: JSONValue] { try await c.send(.get, "/config") }

    @discardableResult
    func update(_ body: [String: JSONValue]) async throws -> ConfigUpdateResult {
        try await c.send(.put, "/config", body: body)
    }
}
