import Foundation

/// native/server-config.json, bundled with the app.
struct ServerConfig: Codable, Equatable, Sendable {
    /// The server on the clinic's Wi-Fi.
    let lanBaseUrl: String
    /// The same server as addressed inside the Tailscale network.
    let tailnetBaseUrl: String

    static func load(from bundle: Bundle) throws -> ServerConfig {
        guard let url = bundle.url(forResource: "server-config", withExtension: "json") else {
            throw CocoaError(.fileNoSuchFile)
        }
        return try JSONDecoder().decode(ServerConfig.self, from: Data(contentsOf: url))
    }
}
