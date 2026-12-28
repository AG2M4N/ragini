import Foundation

/// Every failure of a server call. `localizedDescription` is fit to show.
/// (A cancelled call throws `CancellationError` instead.)
struct APIError: Error, LocalizedError, Sendable {
    /// HTTP status, or 0 when there was no usable HTTP response.
    let status: Int
    /// The server's `detail` message, or a description of what went wrong.
    let message: String
    /// The raw response body, when there was one.
    let body: Data

    init(status: Int, message: String, body: Data = Data()) {
        self.status = status
        self.message = message
        self.body = body
    }

    /// True when the server could not be reached at all.
    var isUnreachable: Bool { status == 0 }
    var errorDescription: String? { message }

    static func from(status: Int, body: Data) -> APIError {
        APIError(status: status, message: detail(in: body) ?? "HTTP \(status)", body: body)
    }

    /// FastAPI's `{"detail": …}`: a string, a list of validation errors, or
    /// (for the login conflict) an object with a `message`.
    private static func detail(in body: Data) -> String? {
        guard let root = try? JSONDecoder().decode([String: JSONValue].self, from: body),
              let detail = root["detail"] else { return nil }
        switch detail {
        case .array(let items):
            let lines = items.compactMap { item -> String? in
                guard case .object(let o) = item, case .string(let msg)? = o["msg"] else { return nil }
                if case .array(let loc)? = o["loc"], loc.count > 1, let field = loc.last {
                    return "\(field.displayString.replacingOccurrences(of: "_", with: " ")): \(msg)"
                }
                return msg
            }
            return lines.isEmpty ? nil : lines.joined(separator: "\n")
        case .object(let o):
            if case .string(let msg)? = o["message"] { return msg }
            return nil
        case .null: return nil
        default: return detail.displayString
        }
    }
}
