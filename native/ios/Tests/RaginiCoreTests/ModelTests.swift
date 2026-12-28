import XCTest
@testable import RaginiCore

final class ModelTests: XCTestCase {
    private func decode<T: Decodable>(_ json: String) throws -> T {
        try JSONDecoder().decode(T.self, from: Data(json.utf8))
    }

    func testFlagsAndAmountsInEveryShapeTheServerUses() throws {
        let list: RecordSummary = try decode("""
            {"id": 1, "total_charged": 400, "discount": null, "balance": 12.5,
             "whatsapp_flag": 1, "report_ready": 0}
            """)
        XCTAssertTrue(list.whatsappFlag)
        XCTAssertFalse(list.reportReady)
        XCTAssertFalse(list.reportSent) // missing key
        XCTAssertEqual(list.discount, 0)
        XCTAssertEqual(list.balance, 12.5)

        let detail: RecordDetail = try decode("""
            {"id": 1, "whatsapp_flag": true, "age": 34, "_version": 2, "total_charged": 400,
             "tests": [{"sr": "1", "name": "CBC", "charge": 400, "sub_items": []}]}
            """)
        XCTAssertTrue(detail.whatsappFlag)
        XCTAssertEqual(detail.age, "34")
        XCTAssertEqual(detail.version, 2)
        XCTAssertNil(detail.balance)
        XCTAssertEqual(detail.tests?.first?.charge, 400)
    }

    func testUserRoundTripsForTheKeychain() throws {
        let user = User(id: 3, username: "x", role: .staff, fullName: nil)
        let back = try JSONDecoder().decode(User.self, from: JSONEncoder().encode(user))
        XCTAssertEqual(back, user)
        let listed: User = try decode(#"{"id": 1, "username": "a", "role": "owner", "active": 0}"#)
        XCTAssertEqual(listed.active, false)
    }

    func testErrorMessages() {
        func message(_ json: String) -> String { APIError.from(status: 400, body: Data(json.utf8)).message }
        XCTAssertEqual(message(#"{"detail": "Record not found"}"#), "Record not found")
        XCTAssertEqual(message(#"{"detail": {"code": "active_session", "message": "Signed in elsewhere"}}"#),
                       "Signed in elsewhere")
        XCTAssertEqual(message(#"{"detail": [{"loc": ["body", "new_password"], "msg": "Too short"}]}"#),
                       "new password: Too short")
        XCTAssertEqual(message("<html>"), "HTTP 400")
    }

    func testConfigNumbersStayIntegers() throws {
        let v: [String: JSONValue] = try decode(#"{"server_port": 8000}"#)
        XCTAssertEqual(String(decoding: try JSONEncoder().encode(v), as: UTF8.self), #"{"server_port":8000}"#)
    }

    func testQueryEscaping() {
        XCTAssertEqual("+91 98/&é".urlEscaped, "%2B91%2098%2F%26%C3%A9")
    }
}
