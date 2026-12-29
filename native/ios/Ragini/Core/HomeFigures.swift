import Foundation

/// Unpaid balances of one booking date, without saying whose they are.
struct DayDues: Codable, Hashable, Sendable {
    /// DD/MM/YYYY
    let date: String
    var amount: Double
    var count: Int

    /// Adds up unpaid records by date.
    static func byDate(_ records: [RecordSummary]) -> [DayDues] {
        var days: [String: DayDues] = [:]
        for r in records {
            guard let date = r.date, !date.isEmpty else { continue }
            var day = days[date] ?? DayDues(date: date, amount: 0, count: 0)
            day.amount += r.balance
            day.count += 1
            days[date] = day
        }
        return days.values.sorted { $0.date < $1.date }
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
    var dues: [DayDues]?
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
