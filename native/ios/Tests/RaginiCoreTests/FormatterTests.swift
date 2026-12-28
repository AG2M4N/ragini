import XCTest
@testable import RaginiCore

final class FormatterTests: XCTestCase {
    func testRupees() {
        XCTAssertEqual(rupees(nil), "—")
        XCTAssertEqual(rupees(0), "Rs.0")
        XCTAssertEqual(rupees(950), "Rs.950")
        XCTAssertEqual(rupees(1200), "Rs.1,200")
        XCTAssertEqual(rupees(123456), "Rs.1,23,456")
        XCTAssertEqual(rupees(12345678), "Rs.1,23,45,678")
        XCTAssertEqual(rupees(-2500), "-Rs.2,500")
        XCTAssertEqual(rupees(1234.5), "Rs.1,234.5")
    }

    func testIsPaid() {
        XCTAssertTrue(isPaid("** PAID **"))
        XCTAssertTrue(isPaid("paid"))
        XCTAssertFalse(isPaid("DUE: Rs.700"))
        XCTAssertFalse(isPaid(nil))
    }

    func testIsoDate() {
        XCTAssertEqual(isoDate("05/06/2026"), "2026-06-05")
        XCTAssertEqual(isoDate("2026-06-05"), "2026-06-05")
        XCTAssertEqual(isoDate("5/6/2026"), "5/6/2026")
        XCTAssertEqual(isoDate(nil), "")
    }

    func testRelativeTime() throws {
        let now = try XCTUnwrap(parseServerDate("2026-06-05 12:00:00"))
        XCTAssertEqual(relativeTime("2026-06-05 11:59:18", now: now), "42s ago")
        XCTAssertEqual(relativeTime("2026-06-05T11:55:00", now: now), "5m ago")
        XCTAssertEqual(relativeTime("2026-06-05 08:59:59", now: now), "3h ago")
        XCTAssertEqual(relativeTime("2026-06-03 12:00:00.123456", now: now), "2d ago")
        XCTAssertEqual(relativeTime("2026-06-05 12:00:05", now: now), "0s ago")
        XCTAssertEqual(relativeTime("not a date", now: now), "not a date")
        XCTAssertEqual(relativeTime(nil, now: now), "")
        XCTAssertEqual(parseServerDate("2026-06-05T06:30:00Z"),
                       parseServerDate("2026-06-05T12:00:00+05:30"))
    }
}
