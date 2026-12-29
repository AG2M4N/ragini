import XCTest
@testable import RaginiCore

final class HomeFiguresTests: XCTestCase {
    private func record(_ id: Int, _ date: String?, _ balance: Double) throws -> RecordSummary {
        let dateJSON = date.map { "\"\($0)\"" } ?? "null"
        return try JSONDecoder().decode(RecordSummary.self, from: Data("""
            {"id": \(id), "patient_name": "Asha Devi", "patient_id": "PID-77", "phone_number": "9876543210",
             "date": \(dateJSON), "total_charged": 900, "balance": \(balance)}
            """.utf8))
    }

    func testDuesAreAddedUpPerDate() throws {
        let days = DayDues.byDate([try record(1, "05/03/2026", 100), try record(2, "05/03/2026", 50),
                                   try record(3, "06/03/2026", 20), try record(4, nil, 999)])
        XCTAssertEqual(days, [DayDues(date: "2026-03-05", amount: 150, count: 2),
                              DayDues(date: "2026-03-06", amount: 20, count: 1)])
    }

    /// The file on the phone must survive a round trip, and hold totals only.
    func testFileHoldsNoPatientDetails() throws {
        let stats = try stats()
        let at = Date(timeIntervalSince1970: 1_772_000_000)
        let dues = UnpaidTotals(basis: .init(stats), days: DayDues.byDate([try record(1, "05/03/2026", 100)]))
        let figures = HomeFigures(userId: 1, stats: stats, statsAt: at, dues: dues, duesAt: at)
        let data = try JSONEncoder().encode(figures)
        XCTAssertEqual(try JSONDecoder().decode(HomeFigures.self, from: data), figures)
        let text = String(decoding: data, as: UTF8.self)
        for detail in ["Asha", "PID-77", "9876543210", "patient"] {
            XCTAssertFalse(text.contains(detail), "\(detail) must not be stored")
        }
    }

    /// Hundreds of kilobytes are only fetched again when something changed.
    func testUnpaidRecordsAreFetchedAgainOnlyWhenNeeded() throws {
        let now = Date()
        let known = UnpaidTotals(basis: .init(try stats()), days: [])
        func outdated(_ known: UnpaidTotals?, _ age: TimeInterval, _ s: Stats) -> Bool {
            UnpaidTotals.areOutdated(known, from: now.addingTimeInterval(-age), by: s, now: now)
        }
        XCTAssertFalse(outdated(known, 60, try stats()))
        XCTAssertTrue(outdated(nil, 60, try stats()))
        XCTAssertTrue(outdated(known, 4000, try stats()))
        XCTAssertTrue(outdated(known, 60, try stats(due: 90)))
        XCTAssertTrue(outdated(known, 60, try stats(records: 4)))
    }

    /// From a server that is not up to date: without dues per day.
    private func stats(due: Int = 100, records: Int = 3) throws -> Stats {
        try JSONDecoder().decode(Stats.self, from: Data("""
            {"total_records": \(records), "total_revenue": 1000, "total_collected": 900, "total_discount": 0,
             "total_charged": 1000, "total_due": \(due), "due_count": 1, "today_records": 1, "today_revenue": 500,
             "reports_ready": 0, "reports_pending": 0, "reports_mismatch": 0, "reports_stuck": 0,
             "reports_sent_today": 0, "avg_bill_value": 333, "collection_rate": 0.9, "dues_0_7": 100,
             "dues_8_30": 0, "dues_30_plus": 0,
             "revenue_series": [{"date": "2026-03-05", "revenue": 500, "bookings": 1}]}
            """.utf8))
    }

    func testAgeOfTheFigures() throws {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = try XCTUnwrap(TimeZone(identifier: "Asia/Kolkata"))
        func at(_ day: Int, _ hour: Int, _ minute: Int) throws -> Date {
            try XCTUnwrap(calendar.date(from: DateComponents(year: 2026, month: 12, day: day, hour: hour, minute: minute)))
        }
        let now = try at(29, 18, 0)
        XCTAssertEqual(numbersFrom(try at(29, 10, 42), now: now, calendar: calendar), "Numbers from 10:42 am")
        XCTAssertEqual(numbersFrom(try at(28, 18, 10), now: now, calendar: calendar), "Numbers from 28 Dec, 6:10 pm")
    }

    func testARowShowsWhatItKnowsOfTheRecord() throws {
        let row = try record(8, "05/03/2026", 100)
        let detail = RecordDetail(row: row)
        XCTAssertEqual(detail.id, 8)
        XCTAssertEqual(detail.patientName, "Asha Devi")
        XCTAssertEqual(detail.balance, 100)
        XCTAssertNil(detail.age)
        XCTAssertNil(detail.tests)
    }

    /// A request waits for its address, and an address that never comes is
    /// reported in the words of whoever was asked for it.
    func testRequestsWaitForAnAddress() async throws {
        let tokens = InMemoryTokenStore()
        let refused = APIClient(baseURL: { isRead in
            XCTAssertFalse(isRead)
            throw APIError(status: 0, message: "Not connected")
        }, tokens: tokens)
        do {
            _ = try await refused.data(.post, "/x", auth: .none)
            XCTFail("sent without an address")
        } catch let error as APIError {
            XCTAssertEqual(error.message, "Not connected")
        }
        let waiting = APIClient(baseURL: { _ in
            try await Task.sleep(for: .seconds(60))
            return ""
        }, tokens: tokens)
        let read = Task { try await waiting.data(.get, "/x", auth: .none) }
        try await Task.sleep(for: .milliseconds(50))
        read.cancel()
        do {
            _ = try await read.value
            XCTFail("finished without an address")
        } catch is CancellationError {}
    }
}
