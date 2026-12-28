import SwiftUI

/// All bookings: search, day stepper, payment/report filters, and which serial
/// numbers are missing on the chosen day. Refreshes itself every 5 seconds.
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
    @State private var showPicker = false

    @State private var records = Loader<Listing>()
    @State private var serials = Loader<DaySerials>()

    private static let pageSize = 100
    private static let refreshSeconds = 5.0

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

    private struct DaySerials {
        let date: String
        let missing: [Int]
    }

    var body: some View {
        Screen(title: "Records", crumb: crumb, onRefresh: refresh) {
            if let serials = serials.value, serials.date == serialsDate {
                MissingSerials(missing: serials.missing, day: serialsDayLabel)
            }
            TextInput(text: $search, placeholder: "Search patient name, ID or serial…")
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .submitLabel(.search)
            dateStepper
            Hairline(color: Theme.Colors.border2)
            filters
            list
        }
        .task(id: search) {
            guard search != appliedSearch else { return }
            try? await Task.sleep(for: .milliseconds(300))
            guard !Task.isCancelled else { return }
            appliedSearch = search
        }
        .task(id: query) {
            if records.value?.query != query { records.reset() }
            await repeating { await loadRecords() }
        }
        .task(id: serialsDate) {
            await repeating { await loadSerials() }
        }
        .modalSheet(isPresented: $showPicker) { picker }
    }

    // MARK: Pieces

    private var crumb: String? {
        if let listing { return "\(indianNumber(listing.total)) record\(listing.total == 1 ? "" : "s")" }
        return records.error == nil ? "Loading…" : nil
    }

    private var dateStepper: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text("Date").textStyle(.label)
            HStack(spacing: 6) {
                StepperPill(on: day == nil) { day = nil } label: {
                    Text("All").padding(.horizontal, 14)
                }
                .accessibilityLabel("All dates")
                StepperPill { step(-1) } label: {
                    Image(systemName: "chevron.left").foregroundStyle(Theme.Colors.accent).frame(width: 34)
                }
                .accessibilityLabel("Previous day")
                StepperPill { showPicker = true } label: {
                    Text(day.map(RecordDates.stepperLabel) ?? "All dates")
                        .fontWeight(.medium)
                        .foregroundStyle(Theme.Colors.paper)
                        .minimumScaleFactor(0.8)
                        .padding(.horizontal, 10)
                        .frame(maxWidth: .infinity)
                }
                .accessibilityHint("Opens the calendar")
                StepperPill { step(1) } label: {
                    Image(systemName: "chevron.right")
                        .foregroundStyle(canStepForward ? Theme.Colors.accent : Theme.Colors.border2)
                        .frame(width: 34)
                }
                .disabled(!canStepForward)
                .accessibilityLabel("Next day")
                StepperPill { showPicker = true } label: {
                    Image(systemName: "calendar").foregroundStyle(Theme.Colors.paper2).frame(width: 34)
                }
                .accessibilityLabel("Choose a date")
            }
        }
    }

    @ViewBuilder
    private var picker: some View {
        DatePicker("Date", selection: Binding(get: { day ?? Date() }, set: { day = $0 }),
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
        LoadStateView(records) { await loadRecords() }
        if let listing {
            if listing.rows.isEmpty {
                EmptyNote("No records match these filters.")
            } else {
                LazyVStack(spacing: Theme.Spacing.sm) {
                    ForEach(sorted(listing.rows)) { r in
                        Button { router.open(.recordDetail(id: r.id)) } label: { RecordRow(r: r) }
                            .buttonStyle(RecordRowStyle())
                    }
                    if listing.hasMore {
                        Text("Loading more…")
                            .textStyle(.dim)
                            .padding(Theme.Spacing.md)
                            .task(id: listing.rows.count) {
                                while await !loadMore(), !Task.isCancelled {
                                    try? await Task.sleep(for: .seconds(Self.refreshSeconds))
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
        guard let day else { self.day = today; return }
        guard let next = calendar.date(byAdding: .day, value: delta, to: calendar.startOfDay(for: day)),
              next <= today else { return }
        self.day = next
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

    private func repeating(_ work: () async -> Void) async {
        while !Task.isCancelled {
            await work()
            try? await Task.sleep(for: .seconds(Self.refreshSeconds))
        }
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

    // The missing-serials check has its own request, so that the search and the
    // filters don't change which serials it sees.

    private var serialsDate: String { RecordDates.api(day ?? Date()) }

    private var serialsDayLabel: String {
        let day = day ?? Date()
        return Calendar.current.isDateInToday(day) ? "today" : RecordDates.short(day)
    }

    private func loadSerials() async {
        let date = serialsDate
        await serials.load {
            let page = try await model.api.records.list(RecordsQuery(date: date, limit: 500))
            return DaySerials(date: date, missing: RecordSerials.missing(in: page.records.map(\.serialNo)))
        }
    }
}

// MARK: - Row

private struct RecordRow: View {
    let r: RecordSummary

    var body: some View {
        HStack(spacing: Theme.Spacing.sm) {
            Avatar(name: r.patientName, size: 36)
            VStack(alignment: .leading, spacing: 2) {
                Text(r.patientName.nonEmpty ?? "—")
                    .font(Theme.Fonts.sans(14, .medium))
                    .foregroundStyle(Theme.Colors.paper)
                meta.textStyle(.mute)
                if let phone = r.phoneNumber.nonEmpty {
                    Text("📞 \(phone)").textStyle(.mute)
                }
            }
            .lineLimit(1)
            .frame(maxWidth: .infinity, alignment: .leading)

            VStack(alignment: .trailing, spacing: 4) {
                Text("₹" + indianNumber(r.payable))
                    .font(Theme.Fonts.sans(13).monospacedDigit())
                    .foregroundStyle(Theme.Colors.paper)
                if r.balance > 0 {
                    Text("Due ₹" + indianNumber(r.balance))
                        .font(Theme.Fonts.sans(11).monospacedDigit())
                        .foregroundStyle(Theme.Colors.bad)
                }
                HStack(spacing: 4) {
                    Badge(r.balance == 0 ? "Paid" : "Due", tone: r.balance == 0 ? .good : .bad, dot: true)
                    if r.reportSent {
                        Badge("Sent", tone: .info, dot: true)
                    } else if r.reportReady {
                        Badge("Ready", tone: .accent, dot: true)
                    } else {
                        Badge("Pending", dot: true)
                    }
                }
                Text(relativeTime(r.updatedAt))
                    .font(Theme.Fonts.sans(10))
                    .foregroundStyle(Theme.Colors.paperMute)
            }
            .fixedSize()
        }
        .padding(Theme.Spacing.md)
        .accessibilityElement(children: .combine)
    }

    private var meta: Text {
        let serial = Text("Sl# \(r.serialNo ?? "—")")
            .font(Theme.Fonts.sans(11.5, .bold)).foregroundStyle(Theme.Colors.paper)
        let patient = Text(r.patientId ?? "").font(Theme.Fonts.mono(11))
        return serial + Text("   ·   ") + patient + Text("  ·  \(r.date ?? "")")
    }
}

private struct RecordRowStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .surface(configuration.isPressed ? Theme.Colors.cardAlt : Theme.Colors.card)
            .contentShape(Rectangle())
    }
}

// MARK: - Pieces

private struct MissingSerials: View {
    let missing: [Int]
    let day: String

    var body: some View {
        let shown = missing.prefix(20).map(String.init).joined(separator: ",  ")
        let extra = missing.count - 20
        VStack(alignment: .leading, spacing: 2) {
            Text("Missing serials · \(day)" + (missing.isEmpty ? "" : " (\(missing.count))"))
                .font(Theme.Fonts.sans(10)).tracking(1).textCase(.uppercase)
                .foregroundStyle(Theme.Colors.paperMute)
            Text(missing.isEmpty ? "None — all serials accounted for ✓"
                 : shown + (extra > 0 ? "  +\(extra) more" : ""))
                .font(Theme.Fonts.sans(13, .semibold).monospacedDigit())
                .foregroundStyle(missing.isEmpty ? Theme.Colors.paperMute : Theme.Colors.bad)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, Theme.Spacing.md)
        .padding(.vertical, 8)
        .surface(radius: Theme.Radius.sm, border: missing.isEmpty ? Theme.Colors.border : Theme.Colors.bad,
                 lineWidth: 1)
        .accessibilityElement(children: .combine)
    }
}

/// One capsule of the date stepper.
private struct StepperPill<Label: View>: View {
    var on = false
    let action: () -> Void
    @ViewBuilder let label: Label

    var body: some View {
        Button(action: action) {
            label
                .font(Theme.Fonts.sans(13, on ? .semibold : .regular))
                .foregroundStyle(on ? Theme.Colors.accent2 : Theme.Colors.paper2)
                .lineLimit(1)
                .frame(height: 34)
                .background(on ? Theme.Colors.accentSoft : Theme.Colors.cardAlt, in: Capsule())
                .overlay(Capsule().strokeBorder(on ? .clear : Theme.Colors.border2, lineWidth: 1))
                .contentShape(Rectangle().inset(by: -4))
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(on ? .isSelected : [])
    }
}
