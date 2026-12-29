import XCTest
@testable import RaginiCore

/// The disposable server started by native/testserver/start.sh.
struct TestServer: Decodable {
    struct Login: Decodable { let username, password: String }
    struct SeededRecord: Decodable {
        let id: Int
        let patient_name, patient_id, date: String
        let total_charged, discount, balance: Double
    }

    let baseUrl: String
    let owner: Login
    let staff: Login
    let today: String
    let records: [SeededRecord]

    /// Skips the calling test when there is no server to test against.
    static func require() async throws -> TestServer {
        let file: URL
        if let path = ProcessInfo.processInfo.environment["RAGINI_TESTSERVER_INFO"], !path.isEmpty {
            file = URL(fileURLWithPath: path)
        } else {
            file = URL(fileURLWithPath: #filePath)              // native/ios/Tests/RaginiCoreTests/…
                .deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()
                .appendingPathComponent("../testserver/testserver.json").standardizedFileURL
        }
        guard let data = try? Data(contentsOf: file) else {
            throw XCTSkip("No test server description at \(file.path) — run native/testserver/start.sh")
        }
        let info = try JSONDecoder().decode(TestServer.self, from: data)
        var req = URLRequest(url: URL(string: info.baseUrl + "/healthz")!)
        req.timeoutInterval = 3
        guard let (_, r) = try? await URLSession.shared.data(for: req),
              (r as? HTTPURLResponse)?.statusCode == 200 else {
            throw XCTSkip("The test server at \(info.baseUrl) is not answering")
        }
        return info
    }

    func session(_ state: AuthState = .signedOut,
                 onAuthExpired: @escaping @Sendable () async -> Void = {}) -> Session {
        let tokens = InMemoryTokenStore(state)
        let url = baseUrl
        return Session(tokens: tokens,
                       client: APIClient(baseURL: { _ in url }, tokens: tokens, onAuthExpired: onAuthExpired))
    }

    /// An account holds one session at a time, so sign-ins here use `force`.
    func signedIn(as login: Login) async throws -> Session {
        let s = session()
        try await s.login(username: login.username, password: login.password, force: true)
        return s
    }
}

func assertAPIError(_ status: Int, _ body: () async throws -> Void,
                    file: StaticString = #filePath, line: UInt = #line) async -> APIError? {
    do {
        try await body()
        XCTFail("Expected HTTP \(status), got success", file: file, line: line)
    } catch let e as APIError {
        XCTAssertEqual(e.status, status, e.message, file: file, line: line)
        return e
    } catch {
        XCTFail("Expected APIError, got \(error)", file: file, line: line)
    }
    return nil
}
