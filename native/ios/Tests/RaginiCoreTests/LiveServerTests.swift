import XCTest
@testable import RaginiCore

/// Runs against a live disposable server; skipped when there is none. Leaves the
/// server usable: deletes no records and changes no passwords.
final class LiveServerTests: XCTestCase {
    private var server: TestServer!

    override func setUp() async throws { server = try await TestServer.require() }

    func testOwnerLoginAndMe() async throws {
        let s = try await server.signedIn(as: server.owner)
        XCTAssertEqual(s.currentUser?.username, server.owner.username)
        XCTAssertTrue(s.hasRole(.owner))
        XCTAssertFalse(s.hasRole(.staff))
        let me = try await s.reloadUser()
        XCTAssertEqual(me.username, server.owner.username)
        XCTAssertNotNil(me.lastLoginAt)
        XCTAssertEqual(s.currentUser, me)
    }

    func testWrongPassword() async throws {
        let s = server.session()
        let e = await assertAPIError(401) {
            try await s.login(username: server.owner.username, password: "definitely-not-it")
        }
        XCTAssertEqual(e?.message, "Invalid credentials")
        XCTAssertNil(s.currentUser)
    }

    func testSecondDeviceGetsConflictAndLogoutReleasesTheAccount() async throws {
        let first = try await server.signedIn(as: server.staff)
        let second = server.session()
        let e = await assertAPIError(409) {
            try await second.login(username: server.staff.username, password: server.staff.password)
        }
        XCTAssertTrue(e?.message.contains("already signed in") ?? false)

        await first.logout()
        XCTAssertNil(first.currentUser)
        // No `force` needed: the server really ended the first session.
        try await second.login(username: server.staff.username, password: server.staff.password)

        // Signing out must also work when the access token has gone stale.
        second.tokens.update { $0.accessToken = "garbage" }
        await second.logout()
        let third = server.session()
        try await third.login(username: server.staff.username, password: server.staff.password)
    }

    func testRecordsMatchTheSeed() async throws {
        let s = try await server.signedIn(as: server.owner)
        let page = try await s.api.records.list(RecordsQuery(limit: 500))
        XCTAssertGreaterThanOrEqual(page.total, server.records.count)
        for seeded in server.records {
            let row = try XCTUnwrap(page.records.first { $0.id == seeded.id })
            XCTAssertEqual(row.patientName, seeded.patient_name)
            XCTAssertEqual(row.patientId, seeded.patient_id)
            XCTAssertEqual(row.date, seeded.date)
            XCTAssertEqual(row.totalCharged, seeded.total_charged)
            XCTAssertEqual(row.discount, seeded.discount)
            XCTAssertEqual(row.balance, seeded.balance)

            let d = try await s.api.records.detail(seeded.id)
            XCTAssertEqual(d.id, seeded.id)
            XCTAssertEqual(d.patientName, seeded.patient_name)
            XCTAssertEqual(d.totalCharged, seeded.total_charged)
            XCTAssertEqual(d.discount, seeded.discount)
            XCTAssertEqual(d.balance, seeded.balance)
            XCTAssertEqual(d.tests?.reduce(0) { $0 + $1.charge }, seeded.total_charged)
            _ = try await s.api.records.history(seeded.id)
        }
    }

    func testRecordFilters() async throws {
        let s = try await server.signedIn(as: server.owner)
        let seeded = try XCTUnwrap(server.records.first { $0.balance > 0 })
        let due = try await s.api.records.list(RecordsQuery(paidStatus: "due", search: seeded.patient_name))
        XCTAssertTrue(due.records.contains { $0.id == seeded.id })
        let onDate = try await s.api.records.list(RecordsQuery(date: seeded.date))
        XCTAssertTrue(onDate.records.allSatisfy { $0.date == seeded.date })
        let one = try await s.api.records.list(RecordsQuery(limit: 1, offset: 1))
        XCTAssertEqual(one.records.count, 1)
        XCTAssertEqual(one.offset, 1)
    }

    func testMissingRecordIs404() async throws {
        let s = try await server.signedIn(as: server.owner)
        let e = await assertAPIError(404) { _ = try await s.api.records.detail(999_999) }
        XCTAssertEqual(e?.message, "Record not found")
    }

    func testStats() async throws {
        let s = try await server.signedIn(as: server.owner)
        let stats = try await s.api.stats.get()
        XCTAssertGreaterThanOrEqual(stats.totalRecords, server.records.count)
        XCTAssertGreaterThan(stats.totalRevenue, 0)
        XCTAssertEqual(stats.revenueSeries.count, 30)
    }

    /// The server's dues per day are what adding up the unpaid records gives.
    func testDuesByDayMatchTheUnpaidRecords() async throws {
        let s = try await server.signedIn(as: server.owner)
        let stats = try await s.api.stats.get()
        let byServer = try XCTUnwrap(stats.duesByDay)
        let unpaid = try await s.api.records.list(RecordsQuery(paidStatus: "due", limit: 500)).records
        let first = try XCTUnwrap(byServer.first).date
        XCTAssertFalse(byServer.isEmpty)
        XCTAssertEqual(byServer, DayDues.byDate(unpaid).filter { $0.date >= first })
    }

    func testContactUpdateRoundTrips() async throws {
        let s = try await server.signedIn(as: server.staff)
        let id = try XCTUnwrap(server.records.first).id
        let before = try await s.api.records.detail(id)
        let phone = "+91 98" + String(Int.random(in: 10_000_000...99_999_999))
        try await s.api.records.updateContact(id, ContactUpdate(
            phoneNumber: phone, whatsappFlag: !before.whatsappFlag, expectedReportTime: "6:30 PM"))
        let after = try await s.api.records.detail(id)
        XCTAssertEqual(after.phoneNumber, phone)
        XCTAssertEqual(after.whatsappFlag, !before.whatsappFlag)
        XCTAssertEqual(after.expectedReportTime, "6:30 PM")

        // Put it back; a nil original can only be restored as "".
        try await s.api.records.updateContact(id, ContactUpdate(
            phoneNumber: before.phoneNumber ?? "", whatsappFlag: before.whatsappFlag,
            expectedReportTime: before.expectedReportTime ?? ""))
        let restored = try await s.api.records.detail(id)
        XCTAssertEqual(restored.whatsappFlag, before.whatsappFlag)
    }

    func testBillIsAPDF() async throws {
        let s = try await server.signedIn(as: server.staff)
        let id = try XCTUnwrap(server.records.first).id
        do {
            let pdf = try await s.api.records.billPDF(id)
            XCTAssertEqual(pdf.prefix(5), Data("%PDF-".utf8))
        } catch let e as APIError where e.status == 500 {
            throw XCTSkip("The server cannot render bills here: \(e.message)")
        }
    }

    func testGarbageAccessTokenIsRenewedOnceForConcurrentCalls() async throws {
        let s = try await server.signedIn(as: server.owner)
        let good = s.tokens.state
        s.tokens.update { $0.accessToken = "garbage" }
        async let a = s.api.auth.me()
        async let b = s.api.stats.get()
        async let c = s.api.records.list()
        let (me, _, _) = try await (a, b, c)
        XCTAssertEqual(me.username, server.owner.username)
        XCTAssertNotEqual(s.tokens.state.accessToken, "garbage")
        XCTAssertEqual(s.tokens.state.refreshToken, good.refreshToken)
        XCTAssertEqual(s.currentUser, good.user)
    }

    func testRefusedRefreshTokenSignsOutOnce() async throws {
        let expired = expectation(description: "onAuthExpired")
        expired.assertForOverFulfill = true
        let user = User(id: 1, username: "x", role: .owner)
        let s = server.session(AuthState(accessToken: "garbage", refreshToken: "garbage", user: user),
                               onAuthExpired: { expired.fulfill() })
        async let a = assertAPIError(401) { _ = try await s.api.auth.me() }
        async let b = assertAPIError(401) { _ = try await s.api.stats.get() }
        _ = await (a, b)
        await fulfillment(of: [expired], timeout: 5)
        XCTAssertEqual(s.tokens.state, .signedOut)
    }

    func testStaffMayNotListUsers() async throws {
        let s = try await server.signedIn(as: server.staff)
        let e = await assertAPIError(403) { _ = try await s.api.users.list() }
        XCTAssertFalse(e?.message.isEmpty ?? true)
        XCTAssertNotNil(s.currentUser)
    }

    func testOwnerListsDecode() async throws {
        let s = try await server.signedIn(as: server.owner)
        let users = try await s.api.users.list()
        XCTAssertEqual(users.first { $0.username == server.staff.username }?.role, .staff)
        XCTAssertEqual(users.first { $0.username == server.staff.username }?.active, true)
        let audit = try await s.api.audit.list(AuditQuery(limit: 20))
        XCTAssertFalse(audit.isEmpty)
        _ = try await s.api.agentKeys.list()
        _ = try await s.api.agentHealth.list()
        _ = try await s.api.backups.list()
        _ = try await s.api.reports.pending()
        _ = try await s.api.reports.mismatch()
        _ = try await s.api.reports.stuck()
        _ = try await s.api.records.reportPrinters()
        _ = try await s.api.auth.recoveryStatus()
        let config = try await s.api.config.get()
        XCTAssertNil(config["db_password"])
        XCTAssertNotNil(config["server_port"])
    }
}

/// No server needed.
final class UnreachableServerTests: XCTestCase {
    /// Losing the network must not sign the user out.
    func testUnreachableServerKeepsTheSession() async throws {
        let state = AuthState(accessToken: "a", refreshToken: "r", user: User(id: 1, username: "x", role: .owner))
        let tokens = InMemoryTokenStore(state)
        // Port 1 on loopback: nothing listens there.
        let s = Session(tokens: tokens, client: APIClient(baseURL: { _ in "http://127.0.0.1:1" }, tokens: tokens))
        let e = await assertAPIError(0) { _ = try await s.api.stats.get() }
        XCTAssertTrue(e?.isUnreachable ?? false)
        XCTAssertEqual(tokens.state, state)
    }
}
