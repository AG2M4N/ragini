import SwiftUI

/// Home tab. Staff see only the server status, today's two figures and "Needs
/// attention"; revenue, month stats and recent activity are for owners.
struct DashboardView: View {
    @Environment(AppModel.self) private var model
    @Environment(Router.self) private var router
    @State private var stats = Loader<Stats>(Snapshots.stats)
    /// Owner only.
    @State private var recent = Loader<[RecordSummary]>("recent")
    /// What is unpaid, per booking date.
    @State private var dues = Loader<UnpaidTotals>(Snapshots.dues)
    @State private var showMenu = false
    /// The day picked in the chart, as an index into the series; nil = today.
    @State private var selectedIndex: Int?
    /// First day the chart shows; nil = the latest window.
    @State private var windowStart: Int?

    var body: some View {
        Screen(title: "Hello, \(greetingName).", crumb: Self.todayLabel(),
               onRefresh: { await load() },
               onMenu: model.isOwner ? { showMenu = true } : nil) {
            serverStatus.entrance(0)
            if let s = stats.value {
                figures(s)
                attention(s).entrance(7)
            } else {
                LoadStateView(stats, retry: loadStats) { DashboardSkeleton(owner: model.isOwner) }
            }
            if model.isOwner { recentActivity.entrance(8) }
        }
        .ownerMenu(isPresented: $showMenu)
        .polling(every: 30) { await load() }
    }

    // MARK: Loading

    private func load() async {
        async let recent: Void = loadRecent()
        await loadStats()
        await loadDues()
        await recent
    }

    private func loadStats() async {
        await stats.load { try await model.api.stats.get() }
    }

    private func loadDues() async {
        guard stats.isFresh, stats.error == nil, let s = stats.value else { return }
        if let days = s.duesByDay {
            await dues.load { UnpaidTotals(basis: .init(s), days: days) }
        } else if Refresh.askedByUser || UnpaidTotals.areOutdated(dues.value, from: dues.fetchedAt, by: s) {
            await dues.load {
                let unpaid = try await model.api.records.list(RecordsQuery(paidStatus: "due", limit: 500)).records
                return UnpaidTotals(basis: .init(s), days: DayDues.byDate(unpaid))
            }
        }
    }

    private func loadRecent() async {
        guard model.isOwner else { return }
        await recent.load { try await model.api.records.list(RecordsQuery(limit: 8)).records }
    }

    // MARK: Server status

    /// Whether the figures below are current; if not, from when they are. The
    /// stats request doubles as the check that the server is reachable.
    private var serverStatus: some View {
        let connected = model.connection.isReady
        let (text, color): (String, Color) =
            connected && stats.error != nil ? ("Server offline", Theme.Colors.bad)
            : connected && stats.isFresh ? ("Server online", Theme.Colors.good)
            : stats.fetchedAt.map { (numbersFrom($0), Theme.Colors.paperMute) }
            ?? ("Checking server…", Theme.Colors.paperMute)
        return HStack(spacing: 6) {
            StatusDot(color: color)
            Text(text).textStyle(.dim).contentTransition(.opacity)
        }
        .animation(Motion.standard, value: text)
        .padding(.bottom, Theme.Spacing.sm)
    }

    // MARK: Figures

    @ViewBuilder
    private func figures(_ s: Stats) -> some View {
        let series = s.revenueSeries
        let last = series.count - 1
        let selected = min(max(selectedIndex ?? last, 0), last) // -1 when there is no series
        let day = selected >= 0 ? series[selected] : nil
        let isLatest = selected == last
        // The figures can be saved ones from an earlier day.
        let endsToday = series.last.map { $0.date == Self.format(Date(), "yyyy-MM-dd") } ?? true
        let isToday = isLatest && endsToday

        if model.isOwner {
            hero(series: series, selected: selected, day: day, isToday: isToday,
                 endsToday: endsToday, back: isLatest ? nil : endsToday ? "Today ›" : "Latest ›").entrance(1)
            RevenueTrendCard(series: series, selected: selected).entrance(2)
        }

        // The selected day's figures: they change with the chart.
        let when = isToday ? "today" : "that day"
        let due = total(where: { $0 == day?.date })
        tiles(3) {
            StatTile(label: "Outstanding",
                     value: due.map { "₹" + indianNumber($0.amount) } ?? "—",
                     hint: due.map { "\(when) · \(Self.records($0.count))" } ?? when,
                     tone: due.map { $0.amount > 0 ? .bad : .good } ?? .neutral)
            StatTile(label: "Total records", value: indianNumber(day?.bookings ?? 0), hint: when)
        }
        if dues.error != nil, dues.value == nil {
            LoadStateView(dues) { await loadDues() }
        }

        if model.isOwner {
            monthStats(series, discounts: s.totalDiscount)
            DuesByAgeCard(upTo7: s.dues0to7, upTo30: s.dues8to30, older: s.dues30plus).entrance(6)
        }
    }

    /// - Parameter back: title of the button to the newest day, unless it is selected.
    private func hero(series: [RevenuePoint], selected: Int, day: RevenuePoint?, isToday: Bool,
                      endsToday: Bool, back: String?) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack {
                DashboardCaption(isToday ? "Today's revenue" : Self.dayLabel(day?.date),
                                 color: Theme.Colors.paper.opacity(0.7))
                    .rolls(selected)
                Spacer(minLength: Theme.Spacing.sm)
                if let back {
                    Button {
                        withAnimation(Motion.standard) {
                            selectedIndex = nil
                            windowStart = nil
                        }
                    } label: {
                        Text(back)
                            .font(Theme.Fonts.sans(12, .semibold))
                            .foregroundStyle(Theme.Colors.accent)
                            .contentShape(Rectangle().inset(by: -12))
                    }
                    .buttonStyle(.press)
                    .transition(.opacity)
                }
            }
            // Counts up only when there was nothing before.
            CountingText(value: day?.revenue ?? 0, fromZero: stats.isFresh) { amount in
                Text(DashboardFormat.amount(amount))
                    .font(Theme.Fonts.sans(44, .bold).monospacedDigit()).foregroundColor(Theme.Colors.paper)
                    .tracking(-0.8)
            }
            .lineLimit(1)
            .minimumScaleFactor(0.5)
            .padding(.top, 6)
            if let day {
                ChangePill(now: day.revenue, before: DashboardFormat.previousRevenue(in: series, at: selected),
                           than: isToday ? "yesterday" : "the day before")
                    .padding(.top, 8)
            }
            if series.count >= 2 {
                RevenueWeekChart(series: series, start: start(in: series), selected: selected, endsToday: endsToday,
                                 onSelect: { select($0, in: series) },
                                 onPage: { page($0, from: selected, in: series) })
                    .padding(.top, Theme.Spacing.xl)
            }
        }
        .modifier(HeroBlock())
    }

    @ViewBuilder
    private func monthStats(_ series: [RevenuePoint], discounts: Double) -> some View {
        // Of the month the figures are from, which saved ones may have left.
        let now = stats.fetchedAt ?? Date()
        let isThisMonth = Calendar.current.isDate(now, equalTo: Date(), toGranularity: .month)
        let isoMonth = Self.format(now, "yyyy-MM")
        let points = series.filter { $0.date.hasPrefix(isoMonth) }
        let revenue = points.reduce(0) { $0 + $1.revenue }
        let bills = points.reduce(0) { $0 + $1.bookings }
        // nil until the unpaid records have arrived: what follows from them is unknown.
        let due = total(where: { $0.hasPrefix(isoMonth) })
        let collected = due.map { max(0, revenue - $0.amount) }
        let rate = collected.map { revenue > 0 ? $0 / revenue : 0 }
        let average = bills > 0 ? (revenue / Double(bills)).rounded() : 0

        sectionLabel("Stats · " + (isThisMonth ? "this month" : Self.format(now, "MMMM"))).entrance(4)
        tiles(4) {
            StatTile(label: "Total revenue", value: DashboardFormat.amount(revenue), hint: "\(bills) bills")
            StatTile(label: "Collected", value: collected.map(DashboardFormat.amount) ?? "—", hint: "received")
        }
        tiles(5) {
            StatTile(label: "Outstanding",
                     value: due.map { "₹" + indianNumber($0.amount) } ?? "—",
                     hint: due.map { Self.records($0.count) },
                     tone: due.map { $0.amount > 0 ? .bad : .good } ?? .neutral)
            StatTile(label: "Avg bill", value: DashboardFormat.amount(average), hint: "per bill")
        }
        CollectionCard(rate: rate, collected: collected, outstanding: due?.amount, discounts: discounts)
            .entrance(6)
    }

    /// Unpaid balances of the days that match; nil until loaded.
    private func total(where matches: (String) -> Bool) -> (amount: Double, count: Int)? {
        guard let days = dues.value?.days else { return nil }
        let hits = days.filter { matches($0.date) }
        return (hits.reduce(0) { $0 + $1.amount }, hits.reduce(0) { $0 + $1.count })
    }

    // MARK: Chart selection

    private func start(in series: [RevenuePoint]) -> Int {
        let latest = max(0, series.count - RevenueWeekChart.window)
        return min(max(windowStart ?? latest, 0), latest)
    }

    /// Selects a day; the window scrolls only when that day would be off-screen.
    private func select(_ index: Int, in series: [RevenuePoint]) {
        let last = series.count - 1
        let new = min(max(index, 0), last)
        let start = start(in: series)
        withAnimation(Motion.standard) {
            selectedIndex = new == last ? nil : new
            if new < start {
                windowStart = new
            } else if new >= start + RevenueWeekChart.window {
                windowStart = new - RevenueWeekChart.window + 1
            }
        }
    }

    /// Shows the week before or after; the same day of it is selected.
    private func page(_ step: Int, from selected: Int, in series: [RevenuePoint]) {
        let latest = max(0, series.count - RevenueWeekChart.window)
        let old = start(in: series)
        let new = min(max(old + step * RevenueWeekChart.window, 0), latest)
        guard new != old else { return }
        let day = selected + new - old
        withAnimation(Motion.standard) {
            windowStart = new == latest ? nil : new
            selectedIndex = day == series.count - 1 ? nil : day
        }
    }

    // MARK: Needs attention

    @ViewBuilder
    private func attention(_ s: Stats) -> some View {
        let review = s.reportsPending + s.reportsMismatch + s.reportsStuck
        VStack(alignment: .leading, spacing: Theme.Spacing.sm) {
            sectionLabel("Needs attention")
            AttentionCard(glyph: "✓", color: Theme.Colors.mint, count: s.reportsReady,
                          title: "Reports ready to send via WhatsApp",
                          sub: "Patient phone present, report uploaded") { router.show(.records) }
            AttentionCard(glyph: "!", color: Theme.Colors.violet, count: review,
                          title: "Reports needing review",
                          sub: "\(s.reportsPending) pending · \(s.reportsMismatch) mismatch · \(s.reportsStuck) stuck") { router.show(.reports) }
            AttentionCard(glyph: "₹", color: Theme.Colors.rose, count: s.dueCount,
                          title: "Records with outstanding dues",
                          sub: "₹\(indianNumber(s.totalDue)) unpaid") { router.show(.records) }
        }
    }

    // MARK: Recent activity

    private var recentActivity: some View {
        VStack(alignment: .leading, spacing: Theme.Spacing.sm) {
            sectionLabel("Recent activity")
            if recent.value == nil, recent.error != nil {
                LoadStateView(recent) { await loadRecent() }
            } else {
                Card(flush: true) {
                    if let records = recent.value {
                        if records.isEmpty { EmptyNote("No records yet.") }
                        ForEach(records) { record in
                            VStack(spacing: 0) {
                                if record.id != records.first?.id { Hairline() }
                                Button { router.open(record) } label: { RecentRow(record: record) }
                                    .buttonStyle(.pressRow)
                            }
                            .transition(.opacity)
                        }
                    } else {
                        RecentSkeleton().transition(.opacity)
                    }
                }
                .animation(Motion.gentle, value: recent.value?.map(\.id))
            }
        }
    }

    // MARK: Pieces

    private func sectionLabel(_ text: String) -> some View {
        Text(text)
            .font(Theme.Fonts.sans(11)).tracking(1.2).textCase(.uppercase)
            .foregroundStyle(Theme.Colors.paperMute)
            .padding(.top, Theme.Spacing.sm)
            .accessibilityAddTraits(.isHeader)
    }

    /// A row of tiles of equal width and height.
    private func tiles<Content: View>(_ step: Int, @ViewBuilder content: () -> Content) -> some View {
        HStack(spacing: Theme.Spacing.sm) { content() }
            .fixedSize(horizontal: false, vertical: true)
            .entrance(step)
    }

    // MARK: Text

    private var greetingName: String {
        let full = (model.user?.fullName ?? "")
            .replacing(#/^(Mr\.|Mrs\.|Smt\.|Mst\.|Ms\.|Dr\.)\s*/#.ignoresCase(), with: "")
        let first = full.components(separatedBy: " ").first ?? ""
        return first.isEmpty ? model.user?.username ?? "" : first
    }

    private static func records(_ count: Int) -> String { "\(count) record\(count == 1 ? "" : "s")" }

    private static func todayLabel() -> String {
        "Today, " + format(Date(), "EEEE d MMMM", locale: "en_GB")
    }

    /// "2026-03-05" → "Thu, 5 Mar"
    static func dayLabel(_ iso: String?) -> String {
        guard let iso else { return "Revenue" }
        guard let date = parseServerDate(iso) else { return iso }
        return format(date, "EEE, d MMM", locale: "en_IN")
    }

    static func format(_ date: Date, _ pattern: String, locale: String = "en_US_POSIX") -> String {
        let f = DateFormatter()
        f.locale = Locale(identifier: locale)
        f.calendar = Calendar(identifier: .gregorian)
        f.dateFormat = pattern
        return f.string(from: date)
    }
}

private struct RecentRow: View {
    let record: RecordSummary

    var body: some View {
        HStack(spacing: Theme.Spacing.sm) {
            Avatar(name: record.patientName, size: 32)
            VStack(alignment: .leading, spacing: 2) {
                Text(name)
                    .font(Theme.Fonts.sans(14, .medium)).foregroundStyle(Theme.Colors.paper)
                (Text(record.patientId ?? "").font(Theme.Fonts.mono(11))
                    + Text("  ·  \(record.date ?? "") · \(relativeTime(record.updatedAt))")
                    .font(Theme.Fonts.sans(11)))
                    .foregroundStyle(Theme.Colors.paperMute)
            }
            .lineLimit(1)
            .frame(maxWidth: .infinity, alignment: .leading)
            VStack(alignment: .trailing, spacing: 4) {
                Text("₹" + indianNumber(record.payable))
                    .font(Theme.Fonts.sans(13).monospacedDigit()).foregroundStyle(Theme.Colors.paper)
                if record.reportSent {
                    Badge("Sent", tone: .info, dot: true)
                } else if record.reportReady {
                    Badge("Ready", tone: .accent, dot: true)
                } else {
                    Badge("Pending", dot: true)
                }
            }
        }
        .padding(Theme.Spacing.md)
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
    }

    private var name: String {
        guard let name = record.patientName, !name.isEmpty else { return "—" }
        return name
    }
}
