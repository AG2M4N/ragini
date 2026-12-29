import SwiftUI

/// All bookings: search, day stepper, payment/report filters, and which serial
/// numbers are missing on the chosen day. Refreshes itself every few seconds.
struct RecordsView: View {
    @Environment(AppModel.self) private var model
    @Environment(Router.self) private var router

    @State private var search = ""
    /// `search`, 300 ms after the last keystroke.
    @State private var appliedSearch = ""
    @State private var paid = PaidFilter.all
    @State private var report: ReportStatusFilter?
    /// nil = all dates.
    @State private var day: Date? = Date()
    /// Whether `day` last moved to a later one.
    @State private var forward = true
    @State private var showPicker = false

    @State private var records = Loader<Listing>()
    @State private var serials = Loader<DayCheck>()

    private static let pageSize = 100
    /// Less often over Tailscale, where the whole list may come through a relay.
    private var refreshSeconds: Double { model.connection.route == .lan ? 5 : 20 }

    private enum PaidFilter: String {
        case all = "", paid, due
    }

    /// The rows loaded so far for one combination of filters.
    private struct Listing {
        let query: RecordsQuery
        var pages: Int
        var total: Int
        var rows: [RecordSummary]
        /// Rows received, counting ones that a new booking shifted onto two pages.
        var fetched: Int

        var hasMore: Bool { fetched < total }

        mutating func append(_ page: RecordsPage) {
            var seen = Set(rows.map(\.id))
            rows += page.records.filter { seen.insert($0.id).inserted }
            fetched += page.records.count
            total = page.total
            pages += 1
        }
    }

    /// What the whole of one day says, whatever the search and filters are.
    private struct DayCheck: Equatable {
        let date: String
        let missing: [Int]
        /// nil when the day has more records than one request returns.
        let summary: DaySummary?

        init(date: String, records: [RecordSummary], total: Int) {
            self.date = date
            missing = RecordSerials.missing(in: records.map(\.serialNo))
            summary = records.count >= total ? DaySummary(records) : nil
        }
    }

    var body: some View {
        Screen(title: "Records", crumb: crumb, onRefresh: refresh) {
            Group {
                if day != nil {
                    if let check = dayCheck {
                        if let summary = check.summary { DaySummaryStrip(summary: summary).transition(.opacity) }
                    } else if serials.error == nil {
                        DaySummarySkeleton().transition(.opacity)
                    }
                }
            }
            .entrance(0)
            SearchField(text: $search).entrance(1)
            dateControl.entrance(2)
            Hairline(color: Theme.Colors.border2)
            filters.entrance(3)
            if let check = dayCheck {
                MissingSerials(missing: check.missing, day: serialsDayLabel).transition(.expand)
            }
            list.entrance(4)
        }
        .animation(Motion.standard, value: dayCheck)
        .animation(Motion.standard, value: listing?.rows.map(\.id))
        .animation(Motion.standard, value: query)
        .task(id: search) {
            guard search != appliedSearch else { return }
            try? await Task.sleep(for: .milliseconds(300))
            guard !Task.isCancelled else { return }
            appliedSearch = search
        }
        .polling(query, every: { refreshSeconds }) {
            records.show("records/\(query)")
            await loadRecords()
        }
        .polling(serialsDate, every: { refreshSeconds }) {
            serials.show("serials/\(serialsDate)")
            // Otherwise the list brings it along.
            if !isWholeDay { await loadSerials() }
        }
        .modalSheet(isPresented: $showPicker) { picker }
    }

    // MARK: Pieces

    private var crumb: String? {
        if let listing { return "\(indianNumber(listing.total)) record\(listing.total == 1 ? "" : "s")" }
        return records.error == nil ? "Loading…" : nil
    }

    private var dateControl: some View {
        HStack(spacing: Theme.Spacing.sm) {
            Chip("All", on: day == nil) { go(to: nil) }
                .accessibilityLabel("All dates")
            HStack(spacing: 0) {
                arrow("chevron.left", "Previous day", enabled: true) { step(-1) }
                Button { showPicker = true } label: {
                    Text(day.map(RecordDates.stepperLabel) ?? "All dates")
                        .font(Theme.Fonts.sans(14, .bold))
                        .foregroundStyle(isToday ? Theme.Colors.accent : Theme.Colors.paper)
                        .lineLimit(1)
                        .minimumScaleFactor(0.8)
                        // A new text each day, which slides the way the user goes.
                        .id(day)
                        .transition(.asymmetric(
                            insertion: .move(edge: forward ? .trailing : .leading).combined(with: .opacity),
                            removal: .move(edge: forward ? .leading : .trailing).combined(with: .opacity)))
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                        .contentShape(Rectangle())
                        .clipped()
                }
                .buttonStyle(.press)
                .accessibilityLabel("Choose a date")
                .accessibilityValue(day.map(RecordDates.stepperLabel) ?? "All dates")
                arrow("chevron.right", "Next day", enabled: canStepForward) { step(1) }
            }
            .frame(height: 44)
            .sensoryFeedback(.selection, trigger: day)
            .background(Theme.Colors.card, in: Capsule())
            .overlay(Capsule().strokeBorder(Theme.Colors.border2, lineWidth: 1))
        }
    }

    private func arrow(_ symbol: String, _ label: String, enabled: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: symbol)
                .font(.system(size: 15, weight: .bold))
                .foregroundStyle(enabled ? Theme.Colors.accent : Theme.Colors.paperMute)
                .frame(width: 48, height: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(PressStyle(scale: 0.85))
        .disabled(!enabled)
        .accessibilityLabel(label)
    }

    private var isToday: Bool { day.map(Calendar.current.isDateInToday) ?? false }

    @ViewBuilder
    private var picker: some View {
        DatePicker("Date", selection: Binding(get: { day ?? Date() }, set: { go(to: $0) }),
                   displayedComponents: .date)
            .datePickerStyle(.graphical)
            .labelsHidden()
            .tint(Theme.Colors.accent)
        Button("Done") { showPicker = false }
            .buttonStyle(.ragini(.primary))
    }

    private var filters: some View {
        VStack(alignment: .leading, spacing: Theme.Spacing.sm) {
            RecordsWrapLayout {
                Text("Pay").textStyle(.label).padding(.trailing, 6)
                Chip("All", on: paid == .all) { paid = .all }
                Chip("Paid", on: paid == .paid) { paid = .paid }
                Chip("Has dues", on: paid == .due) { paid = .due }
            }
            RecordsWrapLayout {
                Text("Report").textStyle(.label).padding(.trailing, 6)
                Chip("All", on: report == nil) { report = nil }
                Chip("Pending", on: report == .pending) { report = .pending }
                Chip("Ready", on: report == .ready) { report = .ready }
                Chip("Sent", on: report == .sent) { report = .sent }
            }
        }
    }

    @ViewBuilder
    private var list: some View {
        if records.value == nil || records.visibleError != nil {
            LoadStateView(records, retry: loadRecords) { SkeletonRows(count: 6) }
        }
        if let listing {
            if listing.rows.isEmpty {
                EmptyNote("No records match these filters.").transition(.opacity)
            } else {
                LazyVStack(spacing: Theme.Spacing.sm) {
                    ForEach(sorted(listing.rows)) { r in
                        Button { router.open(r) } label: { RecordRow(r: r, showsDate: day == nil) }
                            .buttonStyle(RecordRowStyle())
                            .transition(.opacity.combined(with: .scale(scale: 0.98)))
                    }
                    if listing.hasMore {
                        Text("Loading more…")
                            .textStyle(.dim)
                            .padding(Theme.Spacing.md)
                            .task(id: listing.rows.count) {
                                while await !loadMore(), !Task.isCancelled {
                                    try? await Task.sleep(for: .seconds(refreshSeconds))
                                }
                            }
                    }
                }
            }
        }
    }

    // MARK: Day

    private var canStepForward: Bool {
        guard let day else { return false }
        return Calendar.current.startOfDay(for: day) < Calendar.current.startOfDay(for: Date())
    }

    /// One day back or forward, never into the future. From "All" it lands on today.
    private func step(_ delta: Int) {
        let calendar = Calendar.current
        let today = calendar.startOfDay(for: Date())
        guard let day else { go(to: today); return }
        guard let next = calendar.date(byAdding: .day, value: delta, to: calendar.startOfDay(for: day)),
              next <= today else { return }
        go(to: next)
    }

    private func go(to new: Date?) {
        // "All" lies before every day.
        forward = (new ?? .distantPast) >= (day ?? .distantPast)
        // The direction must be drawn before the change that uses it.
        DispatchQueue.main.async { withAnimation(Motion.standard) { day = new } }
    }

    // MARK: Loading

    private var query: RecordsQuery {
        RecordsQuery(date: day.map(RecordDates.api), paidStatus: paid.rawValue, search: appliedSearch,
                     reportStatus: report, limit: Self.pageSize)
    }

    /// What was loaded, unless it belongs to filters that have since changed.
    private var listing: Listing? {
        guard let value = records.value, value.query == query else { return nil }
        return value
    }

    /// One day is a single page, so it can be sorted by serial. All dates keep
    /// the server's order (newest first), or rows would move while scrolling.
    private func sorted(_ rows: [RecordSummary]) -> [RecordSummary] {
        guard day != nil else { return rows }
        let keyed = rows.enumerated().map { (RecordSerials.sortValue($1.serialNo), $0, $1) }
        return keyed.sorted { a, b in a.0 != b.0 ? a.0 > b.0 : a.1 < b.1 }.map { $0.2 }
    }

    private func refresh() async {
        async let a: Void = loadRecords()
        async let b: Void = loadSerials()
        _ = await (a, b)
    }

    /// (Re)loads every page that is on screen.
    private func loadRecords() async {
        let query = query
        await records.load {
            var fresh = Listing(query: query, pages: 0, total: 0, rows: [], fetched: 0)
            repeat {
                fresh.append(try await page(fresh.pages, of: query))
                // `loadMore` may add a page while this is running.
            } while fresh.hasMore && fresh.pages < (records.value?.pages ?? 1)
            return fresh
        }
        guard isWholeDay, let listing else { return }
        if listing.hasMore {
            await loadSerials()
        } else {
            let check = DayCheck(date: serialsDate, records: listing.rows, total: listing.total)
            await serials.load { check }
        }
    }

    /// The list shows everything of one day: what the serials check needs too.
    private var isWholeDay: Bool {
        day != nil && paid == .all && report == nil && appliedSearch.isEmpty
    }

    /// Returns false when the page could not be fetched.
    private func loadMore() async -> Bool {
        guard let listing, listing.hasMore else { return true }
        guard let next = try? await page(listing.pages, of: listing.query) else { return false }
        records.update {
            // Unless a refresh or a filter change got there first.
            if $0.query == listing.query, $0.pages == listing.pages { $0.append(next) }
        }
        return true
    }

    private func page(_ index: Int, of query: RecordsQuery) async throws -> RecordsPage {
        var q = query
        q.offset = index * Self.pageSize
        return try await model.api.records.list(q)
    }

    // With a search or a filter, the missing-serials check and the day's totals
    // have their own request, because the list no longer has all of the day.

    private var serialsDate: String { RecordDates.api(day ?? Date()) }

    private var dayCheck: DayCheck? {
        serials.value.flatMap { $0.date == serialsDate ? $0 : nil }
    }

    private var serialsDayLabel: String {
        let day = day ?? Date()
        return Calendar.current.isDateInToday(day) ? "today" : RecordDates.short(day)
    }

    private func loadSerials() async {
        let date = serialsDate
        await serials.load {
            let page = try await model.api.records.list(RecordsQuery(date: date, limit: 500))
            return DayCheck(date: date, records: page.records, total: page.total)
        }
    }
}

// MARK: - Row

private struct RecordRow: View {
    let r: RecordSummary
    let showsDate: Bool

    var body: some View {
        let due = r.balance > 0
        HStack(alignment: .top, spacing: Theme.Spacing.md) {
            Text(mark)
                // Fixed: the square does not grow with the phone's text size.
                .font(.system(size: mark.count <= 3 ? 18 : mark.count == 4 ? 15 : 11, weight: .bold).monospacedDigit())
                .foregroundStyle(due ? Theme.Colors.bad : Theme.Colors.good)
                .lineLimit(1)
                .minimumScaleFactor(0.5)
                .padding(.horizontal, 4)
                .frame(width: 46, height: 46)
                .background(due ? Theme.Colors.badSoft : Theme.Colors.goodSoft,
                            in: RoundedRectangle(cornerRadius: Theme.Radius.md, style: .continuous))
                .accessibilityLabel(r.serialNo.nonEmpty.map { "Serial \($0)" } ?? "No serial")

            VStack(alignment: .leading, spacing: 4) {
                Text(r.patientName.nonEmpty ?? "—")
                    .font(Theme.Fonts.sans(16, .semibold))
                    .foregroundStyle(Theme.Colors.paper)
                    .lineLimit(2)
                Text(meta)
                    .font(Theme.Fonts.mono(11))
                    .foregroundStyle(Theme.Colors.paperDim)
                RecordsWrapLayout {
                    Badge(due ? "Due ₹" + indianNumber(r.balance) : "Paid", tone: due ? .bad : .good, dot: true)
                    if r.reportSent {
                        Badge("Sent", tone: .info, dot: true)
                    } else if r.reportReady {
                        Badge("Ready", tone: .accent, dot: true)
                    } else {
                        Badge("Pending", dot: true)
                    }
                }
                .padding(.top, 4)
            }
            .multilineTextAlignment(.leading)
            .fixedSize(horizontal: false, vertical: true)
            .frame(maxWidth: .infinity, alignment: .leading)

            WidthCap(max: 110) {
                VStack(alignment: .trailing, spacing: 4) {
                    Text("₹" + indianNumber(r.payable))
                        .font(Theme.Fonts.figure(15))
                        .foregroundStyle(Theme.Colors.paper)
                    Text(relativeTime(r.updatedAt)).textStyle(.mute)
                }
                .lineLimit(1)
                .minimumScaleFactor(0.6)
            }
        }
        .padding(14)
        .accessibilityElement(children: .combine)
    }

    /// What the square shows.
    private var mark: String { r.serialNo.nonEmpty ?? Avatar.initials(r.patientName) }

    private var meta: String {
        [r.patientId.nonEmpty ?? "—", showsDate ? r.date.nonEmpty : nil].compactMap { $0 }.joined(separator: " · ")
    }
}

/// As wide as its one child wants to be, up to `max`.
private struct WidthCap: Layout {
    let max: CGFloat

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        guard let child = subviews.first else { return .zero }
        let ideal = child.sizeThatFits(.unspecified)
        return ideal.width <= max ? ideal : child.sizeThatFits(ProposedViewSize(width: max, height: nil))
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        subviews.first?.place(at: bounds.origin, proposal: ProposedViewSize(bounds.size))
    }
}

private struct RecordRowStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .surface(configuration.isPressed ? Theme.Colors.cardAlt : Theme.Colors.card, radius: Theme.Radius.lg)
            .contentShape(Rectangle())
            .modifier(PressEffect(pressed: configuration.isPressed, scale: 0.985))
    }
}

// MARK: - Pieces

private struct DaySummary: Equatable {
    let bookings: Int
    let billed: Double
    let due: Double

    init(_ records: [RecordSummary]) {
        bookings = records.count
        billed = records.reduce(0) { $0 + $1.payable }
        due = records.reduce(0) { $0 + max(0, $1.balance) }
    }
}

/// The chosen day at a glance: bookings, money billed, money still due.
private struct DaySummaryStrip: View {
    let summary: DaySummary

    var body: some View {
        let settled = summary.due == 0
        HStack(spacing: Theme.Spacing.sm) {
            block(indianNumber(summary.bookings), "Bookings", color: Theme.Colors.paper,
                  caption: Theme.Colors.paper.opacity(0.75), fill: Theme.Colors.indigo)
            block("₹" + indianNumber(summary.billed), "Billed", color: Theme.Colors.paper,
                  caption: Theme.Colors.paperDim, fill: Theme.Colors.card, border: Theme.Colors.border2)
            block("₹" + indianNumber(summary.due), settled ? "All paid" : "Due",
                  color: settled ? Theme.Colors.good : Theme.Colors.bad,
                  caption: settled ? Theme.Colors.good : Theme.Colors.bad,
                  fill: settled ? Theme.Colors.goodSoft : Theme.Colors.badSoft)
        }
    }

    private func block(_ value: String, _ label: String, color: Color, caption: Color, fill: Color,
                       border: Color = .clear) -> some View {
        VStack(alignment: .leading, spacing: 3) {
            Text(value)
                .font(Theme.Fonts.figure(value.count > 9 ? 14 : value.count > 7 ? 16 : 18))
                .foregroundStyle(color)
                .lineLimit(1)
                .minimumScaleFactor(0.6)
                .rolls(value)
            BlockCaption(label, color: caption)
        }
        .padding(.horizontal, Theme.Spacing.md)
        .frame(maxWidth: .infinity, minHeight: 64, alignment: .leading)
        .surface(fill, border: border, lineWidth: 1)
        .accessibilityElement(children: .combine)
    }
}

private struct DaySummarySkeleton: View {
    var body: some View {
        HStack(spacing: Theme.Spacing.sm) {
            ForEach(0..<3, id: \.self) { i in
                VStack(alignment: .leading, spacing: 9) {
                    SkeletonBar(width: 60, height: 18, color: Theme.Colors.paper.opacity(0.12))
                    SkeletonBar(width: 44, height: 8, color: Theme.Colors.paper.opacity(0.12))
                }
                .padding(.horizontal, Theme.Spacing.md)
                .frame(maxWidth: .infinity, minHeight: 64, alignment: .leading)
                .surface(i == 0 ? Theme.Colors.indigo : Theme.Colors.card, lineWidth: 1)
            }
        }
        .loadingShimmer()
    }
}

private struct SearchField: View {
    @Binding var text: String
    @FocusState private var focused: Bool

    var body: some View {
        HStack(spacing: 10) {
            Image(systemName: "magnifyingglass")
                .font(.system(size: 16, weight: .medium))
                .foregroundStyle(Theme.Colors.paperDim)
                .accessibilityHidden(true)
            TextField("", text: $text, prompt: Text("Search patient name, ID or serial…")
                .foregroundStyle(Theme.Colors.paperDim))
                .font(Theme.Fonts.sans(14))
                .foregroundStyle(Theme.Colors.paper)
                .tint(Theme.Colors.accent)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .submitLabel(.search)
                .focused($focused)
            if !text.isEmpty {
                Button { text = "" } label: {
                    Image(systemName: "xmark.circle.fill")
                        .font(.system(size: 17))
                        .foregroundStyle(Theme.Colors.paperDim)
                        .frame(width: 44, height: 46)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.press)
                .transition(.opacity.combined(with: .scale(scale: 0.6)))
                .padding(.trailing, -14)
                .accessibilityLabel("Clear search")
            }
        }
        .animation(Motion.standard, value: text.isEmpty)
        .padding(.horizontal, 14)
        .frame(minHeight: 46)
        .surface(Theme.Colors.cardAlt, radius: Theme.Radius.lg,
                 border: focused ? Theme.Colors.accent.opacity(0.6) : Theme.Colors.border2, lineWidth: 1)
        .animation(Motion.standard, value: focused)
        .contentShape(Rectangle())
        .onTapGesture { focused = true }
    }
}

private struct MissingSerials: View {
    let missing: [Int]
    let day: String

    var body: some View {
        if missing.isEmpty {
            HStack(spacing: Theme.Spacing.sm) {
                Circle().fill(Theme.Colors.mint).frame(width: 7, height: 7)
                Text("All serials accounted for").textStyle(.dim)
            }
            .accessibilityElement(children: .combine)
        } else {
            let shown = missing.prefix(20).map(String.init).joined(separator: ",  ")
            let extra = missing.count - 20
            VStack(alignment: .leading, spacing: 5) {
                BlockCaption("Missing serials · \(day) (\(missing.count))", color: Theme.Colors.paper2)
                Text(shown + (extra > 0 ? "  +\(extra) more" : ""))
                    .font(Theme.Fonts.mono(13).bold())
                    .foregroundStyle(Theme.Colors.bad)
                    .fixedSize(horizontal: false, vertical: true)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, 14)
            .padding(.vertical, 10)
            .surface(Theme.Colors.badSoft, border: Theme.Colors.bad, lineWidth: 1)
            .accessibilityElement(children: .combine)
        }
    }
}
