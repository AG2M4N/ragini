import Foundation

// MARK: - Users

struct NewUser: Encodable, Sendable {
    var username: String
    var password: String
    var role: UserRole
    var fullName: String?

    enum CodingKeys: String, CodingKey {
        case username, password, role
        case fullName = "full_name"
    }
}

/// Only non-nil fields are sent and changed.
struct UserUpdate: Encodable, Sendable {
    var role: UserRole?
    var fullName: String?
    var active: Bool?
    var password: String?

    enum CodingKeys: String, CodingKey {
        case role, active, password
        case fullName = "full_name"
    }
}

// MARK: - Agent keys

struct AgentKey: Codable, Hashable, Identifiable, Sendable {
    let id: Int
    let agentId: String
    let description: String?
    @Flag var active: Bool
    let createdAt: String?
    let lastSeenAt: String?
    let lastSeenIp: String?

    enum CodingKeys: String, CodingKey {
        case id, description, active
        case agentId = "agent_id"
        case createdAt = "created_at"
        case lastSeenAt = "last_seen_at"
        case lastSeenIp = "last_seen_ip"
    }
}

/// The plaintext key is returned once, at creation, and never again.
struct NewAgentKey: Decodable, Sendable {
    let agentId: String
    let apiKey: String
    let warning: String

    enum CodingKeys: String, CodingKey {
        case warning
        case agentId = "agent_id"
        case apiKey = "api_key"
    }
}

// MARK: - Agent health

/// Something an agent PC is stuck on. Outbound-queue items have `id`, `label`,
/// `lastError`; files in a failed/ folder have `name` and `reason`.
struct AgentFailureItem: Codable, Hashable, Sendable {
    let id: Int?
    let name: String?
    let kind: String?
    let label: String?
    let endpoint: String?
    let attempts: Int?
    let lastError: String?
    let reason: String?
    let createdAt: String?
    let ageSeconds: Double?

    enum CodingKeys: String, CodingKey {
        case id, name, kind, label, endpoint, attempts, reason
        case lastError = "last_error"
        case createdAt = "created_at"
        case ageSeconds = "age_seconds"
    }
}

struct AgentHealth: Codable, Hashable, Identifiable, Sendable {
    let agentId: String
    let description: String?
    let lastSeenAt: String?
    let reportedAt: String?
    let queueFailed: [AgentFailureItem]
    let bookingFailed: [AgentFailureItem]
    let reportFailed: [AgentFailureItem]

    var id: String { agentId }

    enum CodingKeys: String, CodingKey {
        case description
        case agentId = "agent_id"
        case lastSeenAt = "last_seen_at"
        case reportedAt = "reported_at"
        case queueFailed = "queue_failed"
        case bookingFailed = "booking_failed"
        case reportFailed = "report_failed"
    }
}

enum AgentFailureType: String, Encodable, Sendable {
    case queue
    case bookingFailed = "booking_failed"
    case reportFailed = "report_failed"
}

// MARK: - Backups

struct BackupSnapshot: Codable, Hashable, Identifiable, Sendable {
    /// YYYYMMDD_HHMMSS — what `restore` takes.
    let timestamp: String
    let label: String
    let dbFile: String
    let saltFile: String
    @Flag var hasSalt: Bool
    @Amount var dbSizeKb: Double

    var id: String { timestamp }

    enum CodingKeys: String, CodingKey {
        case timestamp, label
        case dbFile = "db_file"
        case saltFile = "salt_file"
        case hasSalt = "has_salt"
        case dbSizeKb = "db_size_kb"
    }
}

struct RestoreResult: Decodable, Sendable {
    let status: String
    let restoredFrom: String

    enum CodingKeys: String, CodingKey {
        case status
        case restoredFrom = "restored_from"
    }
}

// MARK: - Generic results

/// `{status}` and `{status, message}` responses.
struct StatusResult: Decodable, Sendable {
    let status: String
    let message: String?
}

struct ConfigUpdateResult: Decodable, Sendable {
    let status: String
    let updated: [String]
}
