import Foundation

/// The last answer to every read, so that a screen opens with what was there
/// before and only its numbers change when the connection is up.
///
/// Everything is kept in memory until sign-out. Only Home's totals also go to
/// disk (see `HomeFigures`): patient details never do.
@MainActor
final class Snapshots {
    static let shared = Snapshots()

    struct Saved<Value> {
        let value: Value
        let at: Date
    }

    static let stats = "stats"
    static let dues = "dues"

    private var saved: [String: (value: Any, at: Date)] = [:]
    private var summaries: [Int: RecordSummary] = [:]
    private var userId: Int?
    /// Goes up when the store is emptied, so that an answer to a request sent
    /// before a sign-out is not stored after it.
    private(set) var epoch = 0

    // Every search and day has its own entry; the oldest make room.
    private static let limit = 80

    func value<Value>(_ key: String) -> Saved<Value>? {
        guard let s = saved[key], let value = s.value as? Value else { return nil }
        return Saved(value: value, at: s.at)
    }

    func store(_ value: Any, for key: String, epoch: Int) {
        guard epoch == self.epoch else { return }
        saved[key] = (value, Date())
        if saved.count > Self.limit,
           let oldest = saved.filter({ $0.key != Self.stats && $0.key != Self.dues }).min(by: { $0.value.at < $1.value.at }) {
            saved[oldest.key] = nil
        }
        if key == Self.stats || key == Self.dues { writeFigures() }
    }

    /// The row a record was opened from: its page shows that much at once.
    func remember(_ row: RecordSummary) { summaries[row.id] = row }
    func summary(_ id: Int) -> RecordSummary? { summaries[id] }

    // MARK: Users

    /// Call before the first screen of a signed-in user is made.
    func open(for user: User) {
        guard userId != user.id else { return }
        if userId != nil { clear() }
        userId = user.id
        guard let url = Self.file, let data = try? Data(contentsOf: url) else { return }
        guard let figures = try? JSONDecoder().decode(HomeFigures.self, from: data), figures.userId == user.id else {
            try? FileManager.default.removeItem(at: url) // someone else's, or an older format
            return
        }
        if let stats = figures.stats, let at = figures.statsAt { saved[Self.stats] = (stats, at) }
        if let dues = figures.dues, let at = figures.duesAt { saved[Self.dues] = (dues, at) }
    }

    /// Forgets everything, on disk too: after a sign-out or an ended session.
    func clear() {
        epoch += 1
        userId = nil
        saved = [:]
        summaries = [:]
        Self.disk.async { if let url = Self.file { try? FileManager.default.removeItem(at: url) } }
    }

    // MARK: Disk

    // One queue, so that a write can never land after the removal that follows it.
    private static let disk = DispatchQueue(label: "ragini.home-figures", qos: .utility)

    private func writeFigures() {
        guard let userId else { return }
        var figures = HomeFigures(userId: userId)
        if let s: Saved<Stats> = value(Self.stats) { figures.stats = s.value; figures.statsAt = s.at }
        if let d: Saved<UnpaidTotals> = value(Self.dues) { figures.dues = d.value; figures.duesAt = d.at }
        let copy = figures
        Self.disk.async {
            guard var url = Self.file, let data = try? JSONEncoder().encode(copy) else { return }
            // Unreadable while the phone is locked.
            try? data.write(to: url, options: [.atomic, .completeFileProtection])
            var values = URLResourceValues()
            values.isExcludedFromBackup = true
            try? url.setResourceValues(values)
        }
    }

    private nonisolated static var file: URL? {
        try? FileManager.default.url(for: .applicationSupportDirectory, in: .userDomainMask,
                                     appropriateFor: nil, create: true)
            .appendingPathComponent("home-figures.json")
    }
}
