import Foundation

private let indianFormatter: NumberFormatter = {
    let f = NumberFormatter()
    f.locale = Locale(identifier: "en_IN")
    f.numberStyle = .decimal
    f.maximumFractionDigits = 3
    f.roundingMode = .halfUp
    return f
}()

/// Indian digit grouping: 123456 → "1,23,456". For the `₹` amounts and counts
/// that the screens build themselves.
func indianNumber(_ value: Double) -> String {
    indianFormatter.string(from: NSNumber(value: value)) ?? String(value)
}

func indianNumber(_ value: Int) -> String { indianNumber(Double(value)) }

/// "Rs.1,23,456"; "—" when there is no value.
func rupees(_ value: Double?) -> String {
    guard let value else { return "—" }
    let s = indianNumber(abs(value))
    return value < 0 ? "-Rs.\(s)" : "Rs.\(s)"
}

func isPaid(_ paidStatus: String?) -> Bool {
    paidStatus?.uppercased().contains("PAID") ?? false
}

/// "DD/MM/YYYY" → "YYYY-MM-DD" (sortable). Anything else is returned unchanged.
func isoDate(_ s: String?) -> String {
    guard let s, !s.isEmpty else { return "" }
    guard let m = s.wholeMatch(of: #/([0-9]{2})/([0-9]{2})/([0-9]{4})/#) else { return s }
    return "\(m.3)-\(m.2)-\(m.1)"
}

/// "42s ago", "5m ago", "3h ago", "2d ago". Takes the server's local
/// "YYYY-MM-DD HH:MM:SS" timestamps or ISO 8601; returns other text unchanged.
func relativeTime(_ iso: String?, now: Date = Date()) -> String {
    guard let iso, !iso.isEmpty else { return "" }
    guard let date = parseServerDate(iso) else { return iso }
    // A phone clock slightly behind the server's must not read "-3s ago".
    let s = max(0, Int(now.timeIntervalSince(date).rounded(.down)))
    if s < 60 { return "\(s)s ago" }
    if s < 3600 { return "\(s / 60)m ago" }
    if s < 86400 { return "\(s / 3600)h ago" }
    return "\(s / 86400)d ago"
}

/// Parses the server's timestamps. Ones without a zone are local time.
func parseServerDate(_ raw: String) -> Date? {
    let s = raw.replacingOccurrences(of: " ", with: "T")
    let pattern = #/([0-9]{4}-[0-9]{2}-[0-9]{2})(?:T([0-9]{2}:[0-9]{2})(:[0-9]{2})?(?:\.[0-9]+)?(Z|[+-][0-9]{2}:?[0-9]{2})?)?/#
    guard let m = s.wholeMatch(of: pattern) else { return nil }
    let f = DateFormatter()
    f.locale = Locale(identifier: "en_US_POSIX")
    f.calendar = Calendar(identifier: .gregorian)
    f.timeZone = .current
    let time = "\(m.2 ?? "00:00")\(m.3 ?? ":00")"
    if let zone = m.4 {
        f.dateFormat = "yyyy-MM-dd'T'HH:mm:ssZZZZZ"
        return f.date(from: "\(m.1)T\(time)\(zone)")
    }
    f.dateFormat = "yyyy-MM-dd'T'HH:mm:ss"
    return f.date(from: "\(m.1)T\(time)")
}
