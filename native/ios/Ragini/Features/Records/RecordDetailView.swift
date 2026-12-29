import SwiftUI

/// One booking: patient, tests, money, contact, bill, report, versions, and the
/// password-protected edit and delete.
struct RecordDetailView: View {
    let id: Int

    @Environment(AppModel.self) private var model
    @Environment(Router.self) private var router
    @State private var detail: Loader<RecordDetail>
    @State private var history: Loader<[RecordDetail]>
    @State private var pdf = RecordPDFViewer()
    /// The row this page was opened from, shown until the record arrives.
    private let row: RecordSummary?

    init(id: Int) {
        self.id = id
        row = Snapshots.shared.summary(id)
        _detail = State(initialValue: Loader("record/\(id)"))
        _history = State(initialValue: Loader("history/\(id)"))
    }

    var body: some View {
        Screen(onRefresh: reload) {
            if let error = problem {
                VStack(spacing: Theme.Spacing.md) {
                    Callout("Could not load record: \(error)")
                    Button("Try again") { Task { await Refresh.$askedByUser.withValue(true) { await reload() } } }
                        .buttonStyle(.ragini(.ghost))
                }
                .transition(.expand)
            }
            // One view for the row and the record, so that the page does not
            // blink when the rest arrives.
            if let d = detail.value ?? row.map(RecordDetail.init(row:)) {
                PatientHero(d: d, partial: detail.value == nil).padding(.top, Theme.Spacing.sm).entrance(0)
            }
            if let d = detail.value {
                Group {
                    FinancialCard(d: d).entrance(1)
                    TestsCard(tests: d.tests ?? []).entrance(2)
                    // An old copy must not be edited: that could undo what
                    // someone else has changed since.
                    ContactCard(id: id, d: d, canEdit: detail.isFresh, reload: reload).entrance(3)
                    ReportCard(id: id, d: d, pdf: pdf) {
                        await reload()
                        return detail.value
                    }
                    .entrance(4)
                    BillCard(id: id, pdf: pdf).entrance(5)
                    HistoryCard(history: history).entrance(6)
                    ManageCard(id: id, d: d, reload: reload) { router.back() }
                        .disabled(!detail.isFresh)
                        .entrance(7)
                }
            } else if detail.error == nil {
                RecordSkeleton(withHero: row == nil).transition(.opacity)
            }
        }
        .animation(Motion.gentle, value: detail.value)
        .animation(Motion.standard, value: problem)
        .loads { await reload() }
        .recordPDFPreview(pdf)
    }

    /// A copy from earlier must not pass for the record when that can no longer
    /// be loaded, for instance because it was deleted.
    private var problem: String? { detail.visibleError ?? (detail.isFresh ? nil : detail.error) }

    private func reload() async {
        async let a: Void = detail.load { try await model.api.records.detail(id) }
        async let b: Void = history.load { try await model.api.records.history(id) }
        _ = await (a, b)
    }
}

/// The cards below the hero that are still on their way.
private struct RecordSkeleton: View {
    let withHero: Bool

    var body: some View {
        VStack(spacing: Theme.Spacing.md) {
            if withHero {
                let grey = Theme.Colors.paper.opacity(0.14)
                ColorBlock(color: Theme.Colors.indigo, spacing: 16) {
                    SkeletonBar(width: 70, height: 22, radius: 11, color: grey)
                    SkeletonBar(width: 210, height: 26, color: grey)
                    HStack(spacing: Theme.Spacing.sm) {
                        ForEach(0..<3, id: \.self) { _ in
                            SkeletonBar(height: 50, radius: Theme.Radius.md, color: grey)
                        }
                    }
                    SkeletonBar(width: 130, height: 22, radius: 11, color: grey)
                }
                .padding(.top, Theme.Spacing.sm)
            }
            SkeletonCard(lines: 4)
            SkeletonCard(lines: 2)
            SkeletonCard(lines: 3)
            SkeletonCard(lines: 3)
        }
        .loadingShimmer()
    }
}

private func money(_ value: Double?) -> String { "₹" + indianNumber(value ?? 0) }

/// `KVRow` with a brighter label, easier to read on these cards.
private struct FactRow<Value: View>: View {
    let key: String
    let value: Value

    init(_ key: String, @ViewBuilder value: () -> Value) {
        self.key = key
        self.value = value()
    }

    var body: some View {
        HStack(alignment: .firstTextBaseline, spacing: Theme.Spacing.md) {
            Text(key).font(Theme.Fonts.sans(13)).foregroundStyle(Theme.Colors.paperDim)
            Spacer(minLength: 0)
            value
        }
        .padding(.vertical, 6)
        .accessibilityElement(children: .combine)
    }
}

extension FactRow where Value == KVText {
    init(_ key: String, _ value: String, tone: Tone = .neutral) {
        self.init(key) { KVText(value: value, total: false, tone: tone) }
    }
}

// MARK: - Patient

private struct PatientHero: View {
    let d: RecordDetail
    /// Only what a row of the list says is known so far.
    let partial: Bool

    var body: some View {
        let balance = d.balance ?? 0
        let white = Theme.Colors.paper
        ColorBlock(color: Theme.Colors.indigo) {
            HStack {
                BlockPill("Sl# \(d.serialNo.nonEmpty ?? "—")", fill: Theme.Colors.accent)
                Spacer()
                Text(d.date.nonEmpty ?? "—")
                    .font(Theme.Fonts.sans(13, .medium).monospacedDigit())
                    .foregroundStyle(white.opacity(0.8))
            }
            Text(d.patientName.nonEmpty ?? "—")
                .font(Theme.Fonts.serif(26)).tracking(-0.4)
                .foregroundStyle(white)
                .fixedSize(horizontal: false, vertical: true)
                .accessibilityAddTraits(.isHeader)
                .padding(.top, 14)
            Text(d.patientId.nonEmpty ?? "—")
                .font(Theme.Fonts.mono(12))
                .foregroundStyle(white.opacity(0.7))
                .padding(.top, 4)
            HStack(spacing: Theme.Spacing.sm) {
                tile("Age", d.age)
                tile("Sex", d.sex)
                tile("Ref. doctor", d.refDoctor)
            }
            .fixedSize(horizontal: false, vertical: true)
            .padding(.top, Theme.Spacing.lg)
            RecordsWrapLayout(spacing: Theme.Spacing.sm) {
                if balance > 0 {
                    BlockPill("Due \(money(balance))", fill: Theme.Colors.rose)
                } else {
                    BlockPill("Paid", fill: Theme.Colors.mint)
                }
                if d.reportSent {
                    BlockPill("Report sent", fill: Theme.Colors.mint)
                } else if d.reportReady {
                    BlockPill("Report ready", fill: Theme.Colors.accent)
                } else {
                    BlockPill("Report pending", fill: white.opacity(0.2), color: white)
                }
            }
            .padding(.top, 14)
        }
    }

    /// Smaller for a long word, which would otherwise break in the middle.
    private static func tileSize(_ value: String?) -> CGFloat {
        let longest = (value ?? "").split(separator: " ").map(\.count).max() ?? 0
        return longest <= 10 ? 14 : longest <= 12 ? 12 : longest <= 14 ? 10 : 9
    }

    private func tile(_ label: String, _ value: String?) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            BlockCaption(label, size: 9, color: Theme.Colors.paper.opacity(0.6))
            if partial {
                SkeletonBar(width: 44, height: 13, color: Theme.Colors.paper.opacity(0.16))
                    .padding(.vertical, 2)
                    .loadingShimmer()
                    .transition(.opacity)
            } else {
                Text(value.nonEmpty ?? "—")
                    .font(Theme.Fonts.sans(Self.tileSize(value), .medium))
                    .foregroundStyle(Theme.Colors.paper)
                    .fixedSize(horizontal: false, vertical: true)
                    .transition(.opacity)
            }
        }
        .padding(10)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .background(Theme.Colors.paper.opacity(0.1),
                    in: RoundedRectangle(cornerRadius: Theme.Radius.md, style: .continuous))
        .accessibilityElement(children: .combine)
    }
}

// MARK: - Money

private struct FinancialCard: View {
    let d: RecordDetail

    var body: some View {
        let charged = d.totalCharged ?? 0
        let discount = d.discount ?? 0
        let payable = charged - discount
        let received = d.totalReceived ?? 0
        let balance = d.balance ?? 0
        Card {
            Text("Financial summary").textStyle(.label).padding(.bottom, 14)
            HStack(alignment: .firstTextBaseline) {
                Text("\(money(received)) received")
                    .font(Theme.Fonts.sans(13, .semibold)).foregroundStyle(Theme.Colors.paper)
                Spacer()
                Text("of \(money(payable))")
                    .font(Theme.Fonts.sans(13)).foregroundStyle(Theme.Colors.paperDim)
            }
            .monospacedDigit()
            ProgressBar(fraction: payable > 0 ? received / payable : 1)
                .padding(.top, Theme.Spacing.sm)
                .padding(.bottom, Theme.Spacing.md)
            FactRow("Total charged", money(charged))
            if discount > 0 {
                FactRow("Discount", "− \(money(discount))", tone: .warn)
                FactRow("Payable", money(payable))
            }
            FactRow("Received", money(received))
            Hairline(color: Theme.Colors.border2).padding(.vertical, Theme.Spacing.sm)
            HStack(alignment: .firstTextBaseline) {
                Text("Balance").font(Theme.Fonts.sans(14, .semibold)).foregroundStyle(Theme.Colors.paper)
                Spacer()
                Text(balance > 0 ? money(balance) : "₹0 · settled")
                    .font(Theme.Fonts.serif(26))
                    .foregroundStyle(balance > 0 ? Theme.Colors.bad : Theme.Colors.good)
                    .lineLimit(1)
                    .minimumScaleFactor(0.6)
                    .rolls(balance)
            }
            .accessibilityElement(children: .combine)
        }
    }
}

private struct ProgressBar: View {
    let fraction: Double

    var body: some View {
        let part = min(max(fraction, 0), 1)
        Capsule().fill(Theme.Colors.ink3)
            .overlay(alignment: .leading) {
                Grow { grow in
                    GeometryReader { g in
                        // Never narrower than it is tall, so its ends stay round.
                        if part > 0 {
                            Capsule().fill(Theme.Colors.mint)
                                .frame(width: max(g.size.height, g.size.width * part * grow))
                                .animation(Motion.chart, value: part)
                        }
                    }
                }
            }
            .frame(height: 10)
            .accessibilityHidden(true)
    }
}

// MARK: - Tests

private struct TestsCard: View {
    let tests: [TestLine]

    var body: some View {
        if !tests.isEmpty {
            Card(spacing: 14) {
                Text("Tests · \(tests.count)").textStyle(.label)
                ForEach(Array(tests.enumerated()), id: \.offset) { i, test in row(i + 1, test) }
                if tests.count > 1 {
                    Hairline(color: Theme.Colors.border2)
                    HStack {
                        Text("Total")
                        Spacer()
                        Text(money(tests.reduce(0) { $0 + $1.charge })).monospacedDigit()
                    }
                    .font(Theme.Fonts.sans(15, .bold))
                    .foregroundStyle(Theme.Colors.paper)
                    .accessibilityElement(children: .combine)
                }
            }
        }
    }

    private func row(_ number: Int, _ test: TestLine) -> some View {
        HStack(alignment: .top, spacing: Theme.Spacing.md) {
            Text("\(number)")
                .font(Theme.Fonts.sans(12, .semibold).monospacedDigit())
                .foregroundStyle(Theme.Colors.paper2)
                .frame(width: 24, height: 24)
                .background(Theme.Colors.ink3, in: Circle())
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: Theme.Spacing.sm) {
                HStack(alignment: .firstTextBaseline, spacing: Theme.Spacing.md) {
                    Text(test.name ?? "").frame(maxWidth: .infinity, alignment: .leading)
                    Text(money(test.charge)).monospacedDigit().fixedSize()
                }
                .font(Theme.Fonts.sans(15))
                .foregroundStyle(Theme.Colors.paper)
                // Level with the number in its circle.
                .frame(minHeight: 24)
                if let items = test.subItems, !items.isEmpty {
                    RecordsWrapLayout {
                        ForEach(Array(items.enumerated()), id: \.offset) { _, item in
                            Text(item)
                                .font(Theme.Fonts.sans(11)).foregroundStyle(Theme.Colors.paperDim)
                                .padding(.horizontal, 8)
                                .padding(.vertical, 4)
                                .background(Theme.Colors.cardAlt,
                                            in: RoundedRectangle(cornerRadius: Theme.Radius.sm, style: .continuous))
                        }
                    }
                }
            }
        }
        .accessibilityElement(children: .combine)
    }
}

// MARK: - Contact

private struct ContactCard: View {
    let id: Int
    let d: RecordDetail
    let canEdit: Bool
    let reload: () async -> Void

    @Environment(AppModel.self) private var model
    @State private var editing = false
    @State private var phone = ""
    @State private var time = ""
    @State private var whatsapp = true
    @State private var save = ServerAction()

    var body: some View {
        Card {
            HStack {
                Text("Contact").textStyle(.label)
                Spacer()
                if !editing {
                    Button("Edit", action: edit)
                        .font(Theme.Fonts.sans(13, .semibold))
                        .foregroundStyle(Theme.Colors.accent)
                        .buttonStyle(.press)
                        .padding(10)
                        .contentShape(Rectangle())
                        .padding(-10)
                        .opacity(canEdit ? 1 : 0.4)
                        .disabled(!canEdit)
                        .transition(.opacity)
                        .accessibilityLabel("Edit contact")
                }
            }
            .padding(.bottom, Theme.Spacing.md)

            if editing {
                form.transition(.expand)
            } else {
                VStack(spacing: Theme.Spacing.md) {
                    row("phone", "Phone") { value(d.phoneNumber) }
                    row("message", "WhatsApp") {
                        Text(d.whatsappFlag ? "Yes" : "No")
                            .font(Theme.Fonts.sans(12, .semibold))
                            .foregroundStyle(d.whatsappFlag ? Theme.Colors.good : Theme.Colors.paperDim)
                            .padding(.horizontal, 11)
                            .padding(.vertical, 4)
                            .background(d.whatsappFlag ? Theme.Colors.goodSoft : Theme.Colors.cardAlt, in: Capsule())
                    }
                    row("clock", "Report time") { value(d.expectedReportTime) }
                }
                .transition(.opacity)
            }
        }
        .animation(Motion.standard, value: editing)
        .animation(Motion.standard, value: save.error)
    }

    private func row(_ symbol: String, _ label: String, @ViewBuilder value: () -> some View) -> some View {
        HStack(spacing: Theme.Spacing.md) {
            Image(systemName: symbol)
                .font(.system(size: 14, weight: .semibold))
                .foregroundStyle(Theme.Colors.accent)
                .frame(width: 32, height: 32)
                .background(Theme.Colors.cardAlt,
                            in: RoundedRectangle(cornerRadius: Theme.Radius.sm, style: .continuous))
                .accessibilityHidden(true)
            Text(label).font(Theme.Fonts.sans(13)).foregroundStyle(Theme.Colors.paperDim)
            Spacer(minLength: 0)
            value()
        }
        .accessibilityElement(children: .combine)
    }

    private func value(_ text: String?) -> some View {
        Text(text.nonEmpty ?? "—")
            .font(Theme.Fonts.sans(14, .medium).monospacedDigit())
            .foregroundStyle(Theme.Colors.paper)
            .multilineTextAlignment(.trailing)
    }

    private var form: some View {
        VStack(alignment: .leading, spacing: Theme.Spacing.md) {
            Field("Phone number") {
                TextInput(text: $phone, placeholder: "+91 9876543210").keyboardType(.phonePad)
            }
            Field("Expected report time") {
                TextInput(text: $time, placeholder: "e.g. 5:00 PM today")
            }
            Toggle("Send report via WhatsApp", isOn: $whatsapp)
                .textStyle(.body)
                .tint(Theme.Colors.accent)
            if let error = save.error { Callout(error) }
            HStack(spacing: Theme.Spacing.sm) {
                Button("Save") { Task { await submit() } }
                    .buttonStyle(.ragini(.primary, busy: save.isRunning))
                Button("Cancel") { editing = false }
                    .buttonStyle(.ragini(.ghost))
            }
            .disabled(save.isRunning)
        }
    }

    private func edit() {
        phone = d.phoneNumber ?? ""
        time = d.expectedReportTime ?? ""
        whatsapp = d.whatsappFlag
        save.error = nil
        editing = true
    }

    private func submit() async {
        /// Leaves out a field that was and stays empty; "" clears it.
        func change(_ text: String, from old: String?) -> String? {
            let text = text.trimmingCharacters(in: .whitespacesAndNewlines)
            return text.isEmpty && old.nonEmpty == nil ? nil : text
        }
        let body = ContactUpdate(phoneNumber: change(phone, from: d.phoneNumber), whatsappFlag: whatsapp,
                                 expectedReportTime: change(time, from: d.expectedReportTime))
        let saved = await save.run {
            try await model.api.records.updateContact(id, body)
            await reload()
        }
        if saved { editing = false }
    }
}

// MARK: - Bill

private struct BillCard: View {
    let id: Int
    let pdf: RecordPDFViewer

    @Environment(AppModel.self) private var model
    @State private var print = ServerAction()
    @State private var printed: String?

    var body: some View {
        Card(spacing: Theme.Spacing.sm) {
            HStack {
                Text("Booking bill").textStyle(.label)
                Spacer()
                Text("Thermal receipt").textStyle(.mute)
            }
            .padding(.bottom, Theme.Spacing.xs)

            ButtonPair {
                Button { Task { await printBill() } } label: { PairedLabel("Print on thermal printer") }
                    .buttonStyle(.ragini(.primary, busy: print.isRunning))
                    .disabled(print.isRunning)
                Button {
                    clearNotes()
                    Task { await pdf.open(.bill, record: id, from: model.api.records) }
                } label: {
                    PairedLabel("View / share bill")
                }
                .buttonStyle(.ragini(.ghost, busy: pdf.loading == .bill))
                .disabled(pdf.loading != nil)
            }

            ActionNote(success: printed, error: print.error ?? pdf.error(for: .bill))
        }
        .animation(Motion.standard, value: printed)
        .animation(Motion.standard, value: print.error ?? pdf.error(for: .bill))
    }

    private func clearNotes() {
        printed = nil
        print.error = nil
        pdf.clearError(for: .bill)
    }

    private func printBill() async {
        clearNotes()
        await print.run {
            let printer = try await model.api.records.printBill(id).printer
            let address = printer.replacing(#/^https?:\/\//#, with: "")
            printed = "Sent to the thermal printer (\(address))."
        }
    }
}

/// How an action on a card went.
private struct ActionNote: View {
    let success: String?
    let error: String?

    var body: some View {
        if let text = error ?? success {
            HStack(alignment: .firstTextBaseline, spacing: 6) {
                if error == nil { SuccessTick() }
                Text(text).font(Theme.Fonts.sans(12))
            }
            .foregroundStyle(error == nil ? Theme.Colors.good : Theme.Colors.bad)
            .padding(.top, Theme.Spacing.xs)
            .transition(.expand)
        }
    }
}

/// A tick that springs into place when something has worked.
private struct SuccessTick: View {
    @State private var shown = false
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        Image(systemName: "checkmark.circle.fill")
            .font(.system(size: 13, weight: .semibold))
            .scaleEffect(shown || reduceMotion ? 1 : 0.2)
            .onAppear {
                withAnimation(.spring(response: 0.4, dampingFraction: 0.55).delay(0.08)) { shown = true }
            }
            .accessibilityHidden(true)
    }
}

// MARK: - Report

private struct ReportCard: View {
    let id: Int
    let d: RecordDetail
    let pdf: RecordPDFViewer
    /// Reloads the record and returns it.
    let reload: () async -> RecordDetail?

    @Environment(AppModel.self) private var model
    /// The printer used last on this phone.
    @AppStorage("ragini.reportPrinter") private var savedPrinter = ""
    @State private var printers = Loader<[String]>("printers")
    @State private var choosingPrinter = false
    @State private var print = ServerAction()
    @State private var printed: String?
    @State private var send = ServerAction()
    @State private var confirmingDues = false

    private var balance: Double { d.balance ?? 0 }
    private var hasPhone: Bool { d.phoneNumber.nonEmpty != nil }

    private var printer: String? {
        let labels = printers.value ?? []
        return labels.contains(savedPrinter) ? savedPrinter : labels.first
    }

    var body: some View {
        Card(spacing: Theme.Spacing.sm) {
            Text("Report").textStyle(.label).padding(.bottom, Theme.Spacing.xs)
            ReportTracker(d: d).padding(.bottom, Theme.Spacing.sm)
            if d.reportReady {
                status
                if !d.reportSent { sendButton }
                printerChoice
                ButtonPair {
                    Button {
                        Task { await pdf.open(.report, record: id, from: model.api.records) }
                    } label: {
                        PairedLabel("View / share branded report")
                    }
                    .buttonStyle(.ragini(.ghost, busy: pdf.loading == .report))
                    .disabled(pdf.loading != nil)
                    Button { Task { await printReport() } } label: { PairedLabel("Print report (no branding)") }
                        .buttonStyle(.ragini(.ghost, busy: print.isRunning))
                        .disabled(print.isRunning)
                }
                Text("Prints the un-branded report on the clinic printer (letterhead paper).")
                    .textStyle(.mute)
                ActionNote(success: nil, error: pdf.error(for: .report))
                ActionNote(success: printed, error: print.error)
            } else {
                Text("Report not yet uploaded. Will appear here as soon as the lab generates it.")
                    .textStyle(.dim)
            }
        }
        .animation(Motion.standard, value: d.reportReady)
        .animation(Motion.standard, value: d.reportSent)
        .animation(Motion.standard, value: printers.value)
        .animation(Motion.standard, value: printed)
        .animation(Motion.standard, value: [print.error, send.error, pdf.error(for: .report)])
        .loads { await loadPrinters() }
        .modalSheet(isPresented: $confirmingDues, title: "Patient has outstanding dues") { duesSheet }
    }

    private var status: some View {
        VStack(spacing: 0) {
            FactRow("Status") {
                d.reportSent ? Badge("Sent", tone: .info, dot: true) : Badge("Ready", tone: .accent, dot: true)
            }
            FactRow("Uploaded", d.reportUploadedAt ?? "—")
            if d.reportSent { FactRow("Sent at", d.reportSentAt ?? "—") }
        }
    }

    // MARK: Sending

    @ViewBuilder
    private var sendButton: some View {
        Button(hasPhone ? "Send via WhatsApp" : "Add contact to send") {
            send.error = nil
            if balance > 0 {
                confirmingDues = true
            } else {
                Task { await sendReport(despiteDues: false) }
            }
        }
        .buttonStyle(.ragini(.primary, busy: send.isRunning))
        .disabled(!hasPhone || send.isRunning)
        ActionNote(success: nil, error: send.error)
    }

    @ViewBuilder
    private var duesSheet: some View {
        Callout("⚠ Confirm before sending", tone: .warn)
        Text(d.patientName ?? "").font(Theme.Fonts.serif(16)).foregroundStyle(Theme.Colors.paper)
        (Text("Outstanding balance of ")
            + Text(money(balance)).fontWeight(.semibold).foregroundStyle(Theme.Colors.bad)
            + Text(". The report will be sent via WhatsApp to ")
            + Text(d.phoneNumber ?? "").font(Theme.Fonts.mono(12)).foregroundStyle(Theme.Colors.paper2)
            + Text("."))
            .textStyle(.dim)
        if let error = send.error { Callout(error) }
        HStack(spacing: Theme.Spacing.sm) {
            Button("Cancel") { confirmingDues = false }
                .buttonStyle(.ragini(.ghost))
            Button("Send anyway") { Task { await sendReport(despiteDues: true) } }
                .buttonStyle(.ragini(.primary, busy: send.isRunning))
                .disabled(send.isRunning)
        }
    }

    private func sendReport(despiteDues: Bool) async {
        var duesFound = false
        let sent = await send.run {
            do {
                try await model.api.records.sendReport(id, confirmWithDues: despiteDues)
                _ = await reload()
            } catch let error as APIError where error.status == 409 {
                // The record changed since it was loaded: it has dues now (ask,
                // showing the new balance), or the report was already sent.
                let now = await reload()
                duesFound = !despiteDues && now?.reportSent == false && (now?.balance ?? 0) > 0
                if !duesFound { throw error }
            }
        }
        if sent { confirmingDues = duesFound }
    }

    // MARK: Printing

    @ViewBuilder
    private var printerChoice: some View {
        if let printer, (printers.value ?? []).count > 1 {
            Button { choosingPrinter = true } label: {
                HStack {
                    Text("Printer: \(printer)").lineLimit(1)
                    Spacer()
                    Text("Change ▾").foregroundStyle(Theme.Colors.paperMute)
                }
            }
            .buttonStyle(.ragini(.ghost))
            .confirmationDialog("Report printer", isPresented: $choosingPrinter, titleVisibility: .visible) {
                ForEach(printers.value ?? [], id: \.self) { label in
                    Button(label) { savedPrinter = label }
                }
                Button("Cancel", role: .cancel) {}
            } message: {
                Text("Choose where to print (no branding):")
            }
        }
    }

    private func loadPrinters() async {
        await printers.load { try await model.api.records.reportPrinters() }
    }

    private func printReport() async {
        printed = nil
        await print.run {
            if printers.value == nil { await loadPrinters() }
            guard let printer else {
                throw APIError(status: 0, message: printers.error ?? "No report printer configured on the server.")
            }
            let used = try await model.api.records.printReport(id, printer: printer).printer
            savedPrinter = printer
            printed = "Sent to \(used) — printing without branding."
        }
    }
}

/// "Booked → Report ready → Sent", with how long ago each step was.
private struct ReportTracker: View {
    let d: RecordDetail

    var body: some View {
        let ready = d.reportReady || d.reportSent
        Grow { grow in
            HStack(alignment: .top, spacing: 0) {
                step(0, "Booked", d.createdAt, done: true, lineBefore: nil, lineAfter: ready, grow)
                step(1, "Report ready", d.reportUploadedAt, done: ready, lineBefore: ready, lineAfter: d.reportSent, grow)
                step(2, "Sent", d.reportSentAt, done: d.reportSent, lineBefore: d.reportSent, lineAfter: nil, grow)
            }
        }
    }

    /// The lines run from the edges of the step to its circle, so those of
    /// neighbouring steps meet; nil leaves the outer ends empty. Everything
    /// that is done fills in from left to right, one part after the other.
    private func step(_ index: Int, _ title: String, _ at: String?, done: Bool, lineBefore: Bool?, lineAfter: Bool?,
                      _ grow: Double) -> some View {
        func turn(_ part: Int) -> Animation {
            Motion.standard.delay(Double(index * 3 + part) * 0.09)
        }
        return VStack(spacing: 3) {
            HStack(spacing: 0) {
                line(lineBefore, grow).animation(turn(0), value: grow)
                Circle()
                    .fill(done ? Theme.Colors.mint : .clear)
                    .overlay {
                        if done {
                            Image(systemName: "checkmark")
                                .font(.system(size: 11, weight: .bold)).foregroundStyle(Theme.Colors.onAccent)
                        }
                    }
                    .scaleEffect(done ? max(0.01, grow) : 1)
                    .background { Circle().strokeBorder(Theme.Colors.border2, lineWidth: 2) }
                    .frame(width: 22, height: 22)
                    .animation(turn(1), value: grow)
                line(lineAfter, grow).animation(turn(2), value: grow)
            }
            .padding(.bottom, 4)
            Text(title)
                .font(Theme.Fonts.sans(12, done ? .semibold : .regular))
                .foregroundStyle(done ? Theme.Colors.paper : Theme.Colors.paperDim)
            if done, let at = at.nonEmpty { Text(relativeTime(at)).textStyle(.mute) }
        }
        .multilineTextAlignment(.center)
        .frame(maxWidth: .infinity)
        .accessibilityElement(children: .combine)
        .accessibilityValue(done ? "Done" : "Not yet")
    }

    private func line(_ done: Bool?, _ grow: Double) -> some View {
        Rectangle()
            .fill(done == nil ? .clear : Theme.Colors.border2)
            .overlay {
                if done == true { Rectangle().fill(Theme.Colors.mint).scaleEffect(x: max(0.001, grow), anchor: .leading) }
            }
            .frame(height: 2)
    }
}

// MARK: - History

private struct HistoryCard: View {
    let history: Loader<[RecordDetail]>

    var body: some View {
        Card {
            if let versions = history.value {
                if versions.isEmpty {
                    Text("No prior versions — this record has never been updated.").textStyle(.dim)
                } else {
                    let newestFirst = versions.sorted { ($0.version ?? 0) > ($1.version ?? 0) }
                    Text("Version history").textStyle(.label).padding(.bottom, 14)
                    ForEach(newestFirst, id: \.version) { v in
                        row(v, isLast: v.version == newestFirst.last?.version)
                    }
                }
            } else if let error = history.error {
                Text("Could not load history: \(error)").textStyle(.dim)
            } else {
                VStack(alignment: .leading, spacing: 12) {
                    SkeletonBar(width: 110, height: 9)
                    SkeletonBar(width: 200)
                }
                .loadingShimmer()
                .transition(.opacity)
            }
        }
        .animation(Motion.gentle, value: history.value)
    }

    private func row(_ v: RecordDetail, isLast: Bool) -> some View {
        HStack(alignment: .top, spacing: Theme.Spacing.md) {
            VStack(spacing: 0) {
                Circle().fill(Theme.Colors.accent).frame(width: 10, height: 10).padding(.vertical, 3)
                if !isLast {
                    Rectangle().fill(Theme.Colors.border2).frame(width: 2).frame(maxHeight: .infinity)
                }
            }
            VStack(alignment: .leading, spacing: 3) {
                Text("v\(v.version ?? 0) · superseded \(v.recordedAt ?? "—")").textStyle(.dim)
                (Text("charged \(money(v.totalCharged)) · balance ")
                    + Text(money(v.balance))
                    .foregroundStyle((v.balance ?? 0) > 0 ? Theme.Colors.bad : Theme.Colors.good))
                    .font(Theme.Fonts.sans(14))
                    .foregroundStyle(Theme.Colors.paper)
                if let status = v.paidStatus.nonEmpty { Text(status).textStyle(.mute) }
            }
            .padding(.bottom, isLast ? 0 : 18)
        }
        .fixedSize(horizontal: false, vertical: true)
        .accessibilityElement(children: .combine)
    }
}

// MARK: - Edit / delete

/// Shown to staff too: what protects these is an owner's password, which the
/// server checks.
private struct ManageCard: View {
    let id: Int
    let d: RecordDetail
    let reload: () async -> Void
    let onDeleted: () -> Void

    @State private var editing = false
    @State private var deleting = false

    var body: some View {
        Card {
            Text("Manage record").textStyle(.label)
            Text("Editing or deleting requires the owner’s password.")
                .textStyle(.mute)
                .padding(.top, 4)
                .padding(.bottom, Theme.Spacing.md)
            HStack(spacing: Theme.Spacing.sm) {
                Button("Edit details") { editing = true }.buttonStyle(.ragini(.ghost))
                Button("Delete") { deleting = true }.buttonStyle(.ragini(.danger))
            }
        }
        .modalSheet(isPresented: $editing, title: "Edit record",
                    subtitle: "Total = sum of test costs; balance recomputes automatically.") {
            EditRecordForm(id: id, d: d, close: { editing = false }) {
                editing = false
                Task { await reload() }
            }
        }
        .modalSheet(isPresented: $deleting, title: "Delete record",
                    subtitle: "This permanently removes the record.") {
            DeleteRecordForm(id: id, d: d, close: { deleting = false }) {
                deleting = false
                onDeleted()
            }
        }
    }
}

private struct EditRecordForm: View {
    let id: Int
    let close: () -> Void
    let onSaved: () -> Void

    private struct TestRow: Identifiable {
        let id = UUID()
        var name = ""
        var charge = "0"
        var subItems = ""
    }

    @Environment(AppModel.self) private var model
    @State private var name: String
    @State private var age: String
    @State private var sex: String
    @State private var doctor: String
    @State private var date: String
    @State private var serial: String
    @State private var discount: String
    @State private var received: String
    @State private var tests: [TestRow]
    @State private var password = ""
    @State private var save = ServerAction()

    init(id: Int, d: RecordDetail, close: @escaping () -> Void, onSaved: @escaping () -> Void) {
        self.id = id
        self.close = close
        self.onSaved = onSaved
        _name = State(initialValue: d.patientName ?? "")
        _age = State(initialValue: d.age ?? "")
        _sex = State(initialValue: d.sex ?? "")
        _doctor = State(initialValue: d.refDoctor ?? "")
        _date = State(initialValue: d.date ?? "")
        _serial = State(initialValue: d.serialNo ?? "")
        _discount = State(initialValue: Self.plain(d.discount ?? 0))
        _received = State(initialValue: Self.plain(d.totalReceived ?? 0))
        _tests = State(initialValue: (d.tests ?? []).map {
            TestRow(name: $0.name ?? "", charge: Self.plain($0.charge),
                    subItems: ($0.subItems ?? []).joined(separator: ", "))
        })
    }

    private var charged: Double { tests.reduce(0) { $0 + Self.number($1.charge) } }
    private var balance: Double { max(0, charged - Self.number(discount) - Self.number(received)) }

    var body: some View {
        Group {
            Field("Patient name") { TextInput(text: $name) }
            Field("Ref. doctor") { TextInput(text: $doctor) }
            pair {
                Field("Age") { TextInput(text: $age) }
                Field("Sex") { TextInput(text: $sex) }
            }
            pair {
                Field("Date") { TextInput(text: $date, placeholder: "DD/MM/YYYY") }
                Field("Serial no") { TextInput(text: $serial) }
            }
            Text("Tests & charges").textStyle(.label)
            ForEach($tests) { $test in testRow($test).transition(.expand) }
            Button("+ Add test") { withAnimation(Motion.standard) { tests.append(TestRow()) } }.buttonStyle(.ragini(.ghost))
            pair {
                Field("Discount") { TextInput(text: $discount).keyboardType(.decimalPad) }
                Field("Received") { TextInput(text: $received).keyboardType(.decimalPad) }
            }
            (Text("Total \(money(charged))   ·   Balance ")
                + Text(money(balance)).foregroundStyle(balance > 0 ? Theme.Colors.bad : Theme.Colors.good))
                .font(Theme.Fonts.sans(13).monospacedDigit())
                .foregroundStyle(Theme.Colors.paperDim)
        }
        .textInputAutocapitalization(.never)
        .autocorrectionDisabled()

        Hairline(color: Theme.Colors.border2)
        OwnerPasswordForm(password: $password, placeholder: "Required to save", action: "Save", kind: .primary,
                          request: save, close: close) {
            if await save.run({ _ = try await model.api.records.edit(id, edited) }) { onSaved() }
        }
    }

    private func pair(@ViewBuilder _ fields: () -> some View) -> some View {
        HStack(alignment: .top, spacing: Theme.Spacing.sm) { fields() }
    }

    private func testRow(_ test: Binding<TestRow>) -> some View {
        VStack(spacing: 6) {
            HStack(spacing: Theme.Spacing.sm) {
                TextInput(text: test.name, placeholder: "Test name")
                TextInput(text: test.charge, placeholder: "₹")
                    .keyboardType(.decimalPad)
                    .frame(width: 84)
                    .accessibilityLabel("Charge")
                Button {
                    let id = test.wrappedValue.id
                    withAnimation(Motion.standard) { tests.removeAll { $0.id == id } }
                } label: {
                    Image(systemName: "xmark")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(Theme.Colors.bad)
                        .frame(width: 36, height: 40)
                        .background(Theme.Colors.badSoft, in: RoundedRectangle(cornerRadius: Theme.Radius.sm))
                }
                .buttonStyle(.press)
                .accessibilityLabel("Remove test")
            }
            TextInput(text: test.subItems, placeholder: "sub-items (comma separated, optional)")
        }
        .padding(Theme.Spacing.sm)
        .surface(.clear, radius: Theme.Radius.sm, border: Theme.Colors.border2)
    }

    private var edited: RecordEdit {
        func trimmed(_ s: String) -> String { s.trimmingCharacters(in: .whitespacesAndNewlines) }
        return RecordEdit(
            ownerPassword: password, patientName: name, age: age, sex: sex, refDoctor: doctor,
            date: date, serialNo: serial, discount: Self.number(discount), totalReceived: Self.number(received),
            tests: tests.filter { !trimmed($0.name).isEmpty }.map {
                .init(name: trimmed($0.name), charge: Self.number($0.charge),
                      subItems: $0.subItems.split(separator: ",").map { trimmed(String($0)) }.filter { !$0.isEmpty })
            })
    }

    /// What is typed in an amount field; 0 when it is not a number.
    private static func number(_ text: String) -> Double {
        let value = Double(text.replacingOccurrences(of: ",", with: "").trimmingCharacters(in: .whitespaces)) ?? 0
        return value.isFinite ? value : 0
    }

    /// 1200 → "1200", 12.5 → "12.5"
    private static func plain(_ value: Double) -> String {
        Int(exactly: value).map(String.init) ?? String(value)
    }
}

private struct DeleteRecordForm: View {
    let id: Int
    let d: RecordDetail
    let close: () -> Void
    let onDeleted: () -> Void

    @Environment(AppModel.self) private var model
    @State private var password = ""
    @State private var delete = ServerAction()

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(d.patientName.nonEmpty ?? "—").textStyle(.body)
            Text("\(d.patientId ?? "—") · \(d.date ?? "—") · \(money(d.totalCharged))").textStyle(.mute)
        }
        Text("Removes the record, its history and stored report files. (Backups still retain it.)")
            .textStyle(.mute)
        Hairline(color: Theme.Colors.border2)
        OwnerPasswordForm(password: $password, placeholder: "Required to delete", action: "Delete", kind: .danger,
                          request: delete, close: close) {
            if await delete.run({ try await model.api.records.delete(id, ownerPassword: password) }) { onDeleted() }
        }
    }
}

/// The end of both sheets: owner password, error, Cancel and the action.
private struct OwnerPasswordForm: View {
    @Binding var password: String
    let placeholder: String
    let action: String
    let kind: RaginiButtonStyle.Kind
    let request: ServerAction
    let close: () -> Void
    let submit: () async -> Void

    var body: some View {
        Field("Owner password") { PasswordInput(text: $password, placeholder: placeholder) }
        if let error = request.error { Callout(error) }
        HStack(spacing: Theme.Spacing.sm) {
            Button("Cancel", action: close)
                .buttonStyle(.ragini(.ghost))
                .disabled(request.isRunning)
            Button(action) { Task { await submit() } }
                .buttonStyle(.ragini(kind, busy: request.isRunning))
                .disabled(password.isEmpty || request.isRunning)
        }
        .interactiveDismissDisabled(request.isRunning)
    }
}
