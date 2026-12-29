import Foundation

/// Unpaid balances of one booking date, without saying whose they are.
struct DayDues: Codable, Hashable, Sendable {
    /// YYYY-MM-DD
    let date: String
    @Amount var amount: Double
    var count: Int

    /// Adds up unpaid records by date.
    static func byDate(_ records: [RecordSummary]) -> [DayDues] {
        var days: [String: DayDues] = [:]
        for r in records {
            guard let slashed = r.date, !slashed.isEmpty else { continue }
            let date = isoDate(slashed)
            var day = days[date] ?? DayDues(date: date, amount: 0, count: 0)
            day.amount += r.balance
            day.count += 1
            days[date] = day
        }
        return days.values.sorted { $0.date < $1.date }
    }
}

/// The unpaid balances per date, with the totals the server gave at the time.
struct UnpaidTotals: Codable, Hashable, Sendable {
    /// While these stay the same, nothing has been paid or become due.
    struct Basis: Codable, Hashable, Sendable {
        let totalDue: Double
        let dueCount: Int
        let totalRecords: Int

        init(_ s: Stats) {
            totalDue = s.totalDue
            dueCount = s.dueCount
            totalRecords = s.totalRecords
        }
    }

    let basis: Basis
    let days: [DayDues]

    /// Whether every unpaid record has to be downloaded again to add them up:
    /// hundreds of kilobytes, so only when the totals say something changed —
    /// and once an hour, for changes that leave the totals the same.
    static func areOutdated(_ known: UnpaidTotals?, from: Date?, by stats: Stats, now: Date = Date()) -> Bool {
        guard let known, let from else { return true }
        return known.basis != Basis(stats) || now.timeIntervalSince(from) > 3600
    }
}

/// What the phone keeps on disk so that Home is complete the moment the app
/// opens, before there is a connection. Totals only: nothing in here may
/// identify a patient, because the file outlives the app's process.
struct HomeFigures: Codable, Equatable, Sendable {
    /// Whose figures these are; another user must not see them.
    let userId: Int
    var stats: Stats?
    var statsAt: Date?
    var dues: UnpaidTotals?
    var duesAt: Date?
}

/// "Numbers from 10:42 am", or with the day when that was not today.
func numbersFrom(_ date: Date, now: Date = Date(), calendar: Calendar = .current) -> String {
    let f = DateFormatter()
    f.locale = Locale(identifier: "en_IN")
    f.calendar = calendar
    f.timeZone = calendar.timeZone
    f.dateFormat = calendar.isDate(date, inSameDayAs: now) ? "h:mm a" : "d MMM, h:mm a"
    return "Numbers from " + f.string(from: date).replacingOccurrences(of: "AM", with: "am")
        .replacingOccurrences(of: "PM", with: "pm")
}
