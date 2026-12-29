import SwiftUI

/// Dates as the records screens show and send them.
enum RecordDates {
    /// DD/MM/YYYY, what the server filters by.
    static func api(_ date: Date) -> String { format(date, "dd/MM/yyyy", locale: "en_US_POSIX") }

    /// "5 Mar"
    static func short(_ date: Date) -> String { format(date, "d MMM") }

    /// "Today, 5 Mar", "Yesterday, 4 Mar", "Tue, 3 Mar"
    static func stepperLabel(_ date: Date) -> String {
        if Calendar.current.isDateInToday(date) { return "Today, \(short(date))" }
        if Calendar.current.isDateInYesterday(date) { return "Yesterday, \(short(date))" }
        return format(date, "EEE, d MMM")
    }

    private static func format(_ date: Date, _ pattern: String, locale: String = "en_IN") -> String {
        let f = DateFormatter()
        f.locale = Locale(identifier: locale)
        f.calendar = Calendar(identifier: .gregorian)
        f.dateFormat = pattern
        return f.string(from: date)
    }
}

enum RecordSerials {
    /// The number a serial starts with; serials without one sort last.
    static func sortValue(_ serial: String?) -> Int {
        let digits = (serial ?? "").trimmingCharacters(in: .whitespaces).prefix { "0"..."9" ~= $0 }
        return Int(digits) ?? .min
    }

    /// Gaps in a day's serial numbers. Each thousand (0–999, 1xxx, 2xxx, …) is a
    /// series of its own, so going from 26 to 2001 is not a gap.
    static func missing(in serials: [String?]) -> [Int] {
        let numbers = serials.compactMap { serial -> Int? in
            let s = (serial ?? "").trimmingCharacters(in: .whitespaces)
            return s.allSatisfy { "0"..."9" ~= $0 } ? Int(s) : nil
        }
        return Dictionary(grouping: numbers) { $0 / 1000 }.values.flatMap { band -> [Int] in
            let present = Set(band)
            guard let low = present.min(), let high = present.max() else { return [] }
            return (low...high).filter { !present.contains($0) }
        }
        .sorted()
    }
}

extension Optional where Wrapped == String {
    /// nil for "" too: the server stores a cleared text field as "".
    var nonEmpty: String? { self?.isEmpty == false ? self : nil }
}

/// Lays its children out in a row and continues on the next line when full.
struct RecordsWrapLayout: Layout {
    var spacing: CGFloat = 6

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let lines = lines(of: subviews, width: proposal.width ?? .infinity)
        return CGSize(width: lines.map(\.width).max() ?? 0,
                      height: lines.map(\.height).reduce(0, +) + spacing * CGFloat(max(0, lines.count - 1)))
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        var y = bounds.minY
        for line in lines(of: subviews, width: bounds.width) {
            var x = bounds.minX
            for (index, size) in line.items {
                subviews[index].place(at: CGPoint(x: x, y: y + (line.height - size.height) / 2),
                                      proposal: ProposedViewSize(size))
                x += size.width + spacing
            }
            y += line.height + spacing
        }
    }

    private struct Line {
        var items: [(Int, CGSize)] = []
        var width: CGFloat = 0
        var height: CGFloat = 0
    }

    private func lines(of subviews: Subviews, width: CGFloat) -> [Line] {
        var lines: [Line] = []
        for index in subviews.indices {
            var size = subviews[index].sizeThatFits(.unspecified)
            // Wider than a whole line: let its text wrap.
            if size.width > width {
                size = subviews[index].sizeThatFits(ProposedViewSize(width: width, height: nil))
            }
            // Half a point of slack against rounding.
            if let last = lines.last, last.width + spacing + size.width <= width + 0.5 {
                lines[lines.count - 1].width += spacing + size.width
            } else {
                lines.append(Line(width: size.width))
            }
            lines[lines.count - 1].items.append((index, size))
            lines[lines.count - 1].height = max(lines[lines.count - 1].height, size.height)
        }
        return lines
    }
}
