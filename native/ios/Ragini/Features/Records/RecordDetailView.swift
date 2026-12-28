import SwiftUI

/// One booking: patient, tests, money, contact, bill, report, versions, and the
/// password-protected edit and delete.
struct RecordDetailView: View {
    let id: Int

    @Environment(AppModel.self) private var model
    @Environment(Router.self) private var router
    @State private var detail = Loader<RecordDetail>()
    @State private var history = Loader<[RecordDetail]>()
    @State private var pdf = RecordPDFViewer()

    var body: some View {
        Screen(onRefresh: reload) {
            if let error = detail.error {
                Callout("Could not load record: \(error)")
                Button("Try again") { Task { await reload() } }.buttonStyle(.ragini(.ghost))
            }
            if let d = detail.value {
                PatientCard(d: d)
                TestsCard(tests: d.tests ?? [])
                FinancialCard(d: d)
                ContactCard(id: id, d: d, reload: reload)
                BillCard(id: id, pdf: pdf)
                ReportCard(id: id, d: d, pdf: pdf) {
                    await reload()
                    return detail.value
                }
                HistoryCard(history: history)
                ManageCard(id: id, d: d, reload: reload) { router.back() }
            } else if detail.error == nil {
                LoadStateView(detail) { await reload() }
            }
        }
        .task { await reload() }
        .recordPDFPreview(pdf)
    }

    private func reload() async {
        async let a: Void = detail.load { try await model.api.records.detail(id) }
        async let b: Void = history.load { try await model.api.records.history(id) }
        _ = await (a, b)
    }
}

private func money(_ value: Double?) -> String { "₹" + indianNumber(value ?? 0) }

// MARK: - Patient

private struct PatientCard: View {
    let d: RecordDetail

    var body: some View {
        let balance = d.balance ?? 0
        Card(spacing: Theme.Spacing.md) {
            HStack(spacing: Theme.Spacing.md) {
                Avatar(name: d.patientName, size: 48)
                VStack(alignment: .leading, spacing: 4) {
                    Text(d.patientName.nonEmpty ?? "—")
                        .font(Theme.Fonts.serif(20)).tracking(-0.4)
                        .foregroundStyle(Theme.Colors.paper)
                        .lineLimit(2)
                        .accessibilityAddTraits(.isHeader)
                    (Text(d.patientId.nonEmpty ?? "—").font(Theme.Fonts.mono(11))
                        + Text("  ·  \(d.date ?? "—")  ·  Sl# \(d.serialNo ?? "—")"))
                        .textStyle(.mute)
                        .lineLimit(1)
                        .minimumScaleFactor(0.8)
                }
            }
            RecordsWrapLayout {
                Badge(balance == 0 ? "Paid" : "Due \(money(balance))", tone: balance == 0 ? .good : .bad, dot: true)
                if d.reportSent {
                    Badge("Report Sent", tone: .info, dot: true)
                } else if d.reportReady {
                    Badge("Report Ready", tone: .accent, dot: true)
                } else {
                    Badge("Report Pending", dot: true)
                }
                if d.whatsappFlag { Badge("via WhatsApp", tone: .ghost) }
            }
            Hairline(color: Theme.Colors.border2)
            HStack(alignment: .top, spacing: Theme.Spacing.lg) {
                fact("Age · Sex", "\(d.age.nonEmpty ?? "—") · \(d.sex.nonEmpty ?? "—")")
                fact("Ref. doctor", d.refDoctor.nonEmpty ?? "—")
            }
        }
    }

    private func fact(_ label: String, _ value: String) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(label).textStyle(.label)
            Text(value).font(Theme.Fonts.sans(13)).foregroundStyle(Theme.Colors.paper).lineLimit(2)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .accessibilityElement(children: .combine)
    }
}

// MARK: - Tests

private struct TestsCard: View {
    let tests: [TestLine]

    var body: some View {
        if !tests.isEmpty {
            Card(spacing: Theme.Spacing.md) {
                Text("Tests · \(tests.count)").textStyle(.label)
                ForEach(Array(tests.enumerated()), id: \.offset) { _, test in
                    HStack(alignment: .firstTextBaseline, spacing: Theme.Spacing.md) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(test.name ?? "").textStyle(.body)
                            if let items = test.subItems, !items.isEmpty {
                                Text(items.joined(separator: "  ·  ")).textStyle(.mute)
                            }
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        Text(money(test.charge)).monospacedDigit().textStyle(.body)
                    }
                    .accessibilityElement(children: .combine)
                }
            }
        }
    }
}

// MARK: - Money

private struct FinancialCard: View {
    let d: RecordDetail

    var body: some View {
        let charged = d.totalCharged ?? 0
        let discount = d.discount ?? 0
        let balance = d.balance ?? 0
        Card {
            Text("Financial summary").textStyle(.label).padding(.bottom, Theme.Spacing.md)
            KVRow("Total charged", money(charged))
            if discount > 0 {
                KVRow("Discount", "− \(money(discount))", tone: .warn)
                KVRow("Payable", money(charged - discount))
            }
            KVRow("Received", money(d.totalReceived))
            KVRow("Balance", money(balance), total: true, tone: balance > 0 ? .bad : .good)
        }
    }
}

// MARK: - Contact

private struct ContactCard: View {
    let id: Int
    let d: RecordDetail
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
                        .font(Theme.Fonts.sans(12))
                        .foregroundStyle(Theme.Colors.accent2)
                        .buttonStyle(.plain)
                        .padding(10)
                        .contentShape(Rectangle())
                        .padding(-10)
                        .accessibilityLabel("Edit contact")
                }
            }
            .padding(.bottom, Theme.Spacing.md)

            if editing {
                form
            } else {
                KVRow("Phone", d.phoneNumber.nonEmpty ?? "—")
                KVRow("WhatsApp", d.whatsappFlag ? "Yes" : "No")
                KVRow("Report time", d.expectedReportTime.nonEmpty ?? "—")
            }
        }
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
                    .buttonStyle(.ragini(.ghost, wide: false))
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

            Button("Print on thermal printer") { Task { await printBill() } }
                .buttonStyle(.ragini(.primary, busy: print.isRunning))
                .disabled(print.isRunning)
            Button("View / share bill") {
                clearNotes()
                Task { await pdf.open(.bill, record: id, from: model.api.records) }
            }
            .buttonStyle(.ragini(.ghost, busy: pdf.loading == .bill))
            .disabled(pdf.loading != nil)

            ActionNote(success: printed, error: print.error ?? pdf.error(for: .bill))
        }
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
            Text(text)
                .font(Theme.Fonts.sans(12))
                .foregroundStyle(error == nil ? Theme.Colors.good : Theme.Colors.bad)
                .padding(.top, Theme.Spacing.xs)
        }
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
    @State private var printers = Loader<[String]>()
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
            if d.reportReady {
                status
                if !d.reportSent { sendButton }
                Button("View / share branded report") {
                    Task { await pdf.open(.report, record: id, from: model.api.records) }
                }
                .buttonStyle(.ragini(.ghost, busy: pdf.loading == .report))
                .disabled(pdf.loading != nil)
                ActionNote(success: nil, error: pdf.error(for: .report))
                printing
            } else {
                Text("Report not yet uploaded. Will appear here as soon as the lab generates it.")
                    .textStyle(.dim)
            }
        }
        .task { await loadPrinters() }
        .modalSheet(isPresented: $confirmingDues, title: "Patient has outstanding dues") { duesSheet }
    }

    private var status: some View {
        VStack(spacing: 0) {
            KVRow("Status") {
                d.reportSent ? Badge("Sent", tone: .info, dot: true) : Badge("Ready", tone: .accent, dot: true)
            }
            KVRow("Uploaded", d.reportUploadedAt ?? "—")
            if d.reportSent { KVRow("Sent at", d.reportSentAt ?? "—") }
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
    private var printing: some View {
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
        Button("Print report (no branding)") { Task { await printReport() } }
            .buttonStyle(.ragini(.ghost, busy: print.isRunning))
            .disabled(print.isRunning)
        Text("Prints the un-branded report on the clinic printer (letterhead paper).")
            .textStyle(.mute)
        ActionNote(success: printed, error: print.error)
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

// MARK: - History

private struct HistoryCard: View {
    let history: Loader<[RecordDetail]>

    var body: some View {
        Card(spacing: Theme.Spacing.md) {
            if let versions = history.value {
                if versions.isEmpty {
                    Text("No prior versions — this record has never been updated.").textStyle(.dim)
                } else {
                    Text("Version history").textStyle(.label)
                    ForEach(versions.sorted { ($0.version ?? 0) > ($1.version ?? 0) }, id: \.version, content: row)
                }
            } else if let error = history.error {
                Text("Could not load history: \(error)").textStyle(.dim)
            } else {
                Text("Loading history…").textStyle(.dim)
            }
        }
    }

    private func row(_ v: RecordDetail) -> some View {
        HStack(alignment: .top, spacing: Theme.Spacing.md) {
            Circle()
                .strokeBorder(Theme.Colors.accent, lineWidth: 2)
                .frame(width: 9, height: 9)
                .padding(.top, 4)
            VStack(alignment: .leading, spacing: 2) {
                Text("v\(v.version ?? 0) · superseded \(v.recordedAt ?? "—")").textStyle(.mute)
                (Text("charged \(money(v.totalCharged)) · balance ")
                    + Text(money(v.balance))
                    .foregroundStyle((v.balance ?? 0) > 0 ? Theme.Colors.bad : Theme.Colors.good))
                    .font(Theme.Fonts.sans(13))
                    .foregroundStyle(Theme.Colors.paper)
                if let status = v.paidStatus.nonEmpty { Text(status).textStyle(.mute) }
            }
        }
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
            ForEach($tests) { $test in testRow($test) }
            Button("+ Add test") { tests.append(TestRow()) }.buttonStyle(.ragini(.ghost))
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
                    tests.removeAll { $0.id == test.wrappedValue.id }
                } label: {
                    Image(systemName: "xmark")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(Theme.Colors.bad)
                        .frame(width: 36, height: 40)
                        .background(Theme.Colors.badSoft, in: RoundedRectangle(cornerRadius: Theme.Radius.sm))
                }
                .buttonStyle(.plain)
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
