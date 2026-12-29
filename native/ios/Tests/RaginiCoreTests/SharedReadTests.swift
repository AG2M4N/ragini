import XCTest
@testable import RaginiCore

/// Identical reads at the same time go out once.
final class SharedReadTests: XCTestCase {
    /// Answers every request after a moment, and counts them.
    private final class Stub: URLProtocol {
        static let lock = NSLock()
        nonisolated(unsafe) static var seen: [String] = []
        private var stopped = false

        override class func canInit(with request: URLRequest) -> Bool { true }
        override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }
        override func startLoading() {
            let count = Self.lock.withLock {
                Self.seen.append("\(request.httpMethod ?? "") \(request.url?.path ?? "")")
                return Self.seen.count
            }
            DispatchQueue.global().asyncAfter(deadline: .now() + 0.15) { [self] in
                guard !stopped, let url = request.url,
                      let r = HTTPURLResponse(url: url, statusCode: 200, httpVersion: nil, headerFields: nil) else { return }
                client?.urlProtocol(self, didReceive: r, cacheStoragePolicy: .notAllowed)
                client?.urlProtocol(self, didLoad: Data("\(count)".utf8))
                client?.urlProtocolDidFinishLoading(self)
            }
        }
        override func stopLoading() { stopped = true }
    }

    private var client: APIClient!

    override func setUp() {
        Stub.seen = []
        let c = URLSessionConfiguration.ephemeral
        c.protocolClasses = [Stub.self]
        client = APIClient(baseURL: { _ in "http://stub.test" }, tokens: InMemoryTokenStore(),
                           urlSession: URLSession(configuration: c))
    }

    func testSameReadIsSharedAndDifferentOnesAreNot() async throws {
        let client = client!
        async let a = client.data(.get, "/stats")
        async let b = client.data(.get, "/stats")
        async let c = client.data(.get, "/records", query: [("limit", "8")])
        async let d = client.data(.get, "/records", query: [("limit", "9")])
        let (first, second, _, _) = try await (a, b, c, d)
        XCTAssertEqual(first, second)
        XCTAssertEqual(Stub.seen.sorted(), ["GET /records", "GET /records", "GET /stats"])
        // Not a cache: asking later is a new request.
        _ = try await client.data(.get, "/stats")
        XCTAssertEqual(Stub.seen.count, 4)
    }

    /// Reloading after a change must not get what was asked for before it.
    func testReadAfterAChangeIsANewRequest() async throws {
        let client = client!
        async let before = client.data(.get, "/records/1")
        try await Task.sleep(for: .milliseconds(30))
        _ = try await client.data(.patch, "/records/1")
        async let after = client.data(.get, "/records/1")
        _ = try await (before, after)
        XCTAssertEqual(Stub.seen, ["GET /records/1", "PATCH /records/1", "GET /records/1"])
    }

    func testOneCallerLeavingDoesNotStopTheOther() async throws {
        let client = client!
        let leaves = Task { try await client.data(.get, "/stats") }
        let stays = Task { try await client.data(.get, "/stats") }
        try await Task.sleep(for: .milliseconds(40))
        leaves.cancel()
        let answer = try await stays.value
        XCTAssertEqual(answer, Data("1".utf8))
        do { _ = try await leaves.value; XCTFail("was cancelled") } catch is CancellationError {}
        XCTAssertEqual(Stub.seen.count, 1)
    }
}
