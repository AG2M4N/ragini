import Foundation

/// A report PDF the server could not (yet) attach to a record.
struct PendingReport: Codable, Hashable, Identifiable, Sendable {
    let id: Int
    let patientId: String
    let patientName: String?
    @LooseText var age: String?
    let gender: String?
    let filePath: String
    let agentId: String?
    let firstReceived: String?
    let lastAttempt: String?
    let attempts: Int?
    let status: Status

    enum Status: String, Codable, Sendable {
        case pending, mismatch, stuck, matched
        case matchedManual = "matched_manual"
        case expired
        case missingFile = "missing_file"
        case discarded
        /// A status added to the server after this app was built.
        case unknown

        init(from decoder: Decoder) throws {
            let raw = try decoder.singleValueContainer().decode(String.self)
            self = Status(rawValue: raw) ?? .unknown
        }
    }

    enum CodingKeys: String, CodingKey {
        case id, age, gender, attempts, status
        case patientId = "patient_id"
        case patientName = "patient_name"
        case filePath = "file_path"
        case agentId = "agent_id"
        case firstReceived = "first_received"
        case lastAttempt = "last_attempt"
    }
}

struct RetryResult: Decodable, Sendable {
    let status: String
    let result: String
}
