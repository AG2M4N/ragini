import Foundation

enum UserRole: String, Codable, CaseIterable, Sendable {
    case owner, staff
}

struct User: Codable, Hashable, Identifiable, Sendable {
    let id: Int
    var username: String
    var role: UserRole
    var fullName: String?
    var lastLoginAt: String?
    /// Only `GET /users` sends this; nil elsewhere.
    @OptionalFlag var active: Bool?
    /// Only `GET /users` sends this; nil elsewhere.
    var createdAt: String?

    enum CodingKeys: String, CodingKey {
        case id, username, role, active
        case fullName = "full_name"
        case lastLoginAt = "last_login_at"
        case createdAt = "created_at"
    }

    /// Full name if there is one, else the username.
    var displayName: String {
        if let fullName, !fullName.isEmpty { return fullName }
        return username
    }
}

struct LoginResponse: Decodable, Sendable {
    let accessToken: String
    let refreshToken: String
    let user: User

    enum CodingKeys: String, CodingKey {
        case user
        case accessToken = "access_token"
        case refreshToken = "refresh_token"
    }
}

struct RefreshResponse: Decodable, Sendable {
    let accessToken: String

    enum CodingKeys: String, CodingKey {
        case accessToken = "access_token"
    }
}

struct RecoveryStatus: Decodable, Sendable {
    let configured: Bool
}
