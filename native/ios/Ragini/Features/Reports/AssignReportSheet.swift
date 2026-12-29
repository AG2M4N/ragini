import SwiftUI

/// Finds a record and attaches a waiting report to it by hand. The search
/// starts with the patient ID from the report's file name.
struct AssignReportSheet: View {
    let target: PendingReport
    let onAssigned: () -> Void
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    @State private var search: String
    @State private var results = Loader<[RecordSummary]>()
    @State private var assign = ServerAction()

    init(target: PendingReport, onAssigned: @escaping () -> Void) {
        self.target = target
        self.onAssigned = onAssigned
        _search = State(initialValue: target.patientId)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Text("Assign report to a record")
                .textStyle(.h2)
                .accessibilityAddTraits(.isHeader)
                .padding(Theme.Spacing.lg)
                .padding(.top, Theme.Spacing.sm)
            Hairline()
            VStack(alignment: .leading, spacing: Theme.Spacing.md) {
                source
                TextInput(text: $search, placeholder: "Search name, patient ID, or serial…")
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .submitLabel(.search)
                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 4) { matches }
                }
                .scrollDismissesKeyboard(.interactively)
                if let error = assign.error { Callout(error) }
                Button("Cancel") { dismiss() }
                    .buttonStyle(ReportButtonStyle(kind: .ghost))
                    .frame(maxWidth: .infinity, alignment: .trailing)
            }
            .padding(Theme.Spacing.lg)
        }
        .animation(Motion.standard, value: results.value?.map(\.id))
        .animation(Motion.standard, value: assign.error)
        .task(id: search) { await runSearch() }
        .presentationDetents([.large])
        .presentationDragIndicator(.visible)
        .presentationBackground(Theme.Colors.card)
        .presentationCornerRadius(Theme.Radius.lg)
        .preferredColorScheme(.dark)
    }

    private var source: some View {
        (Text("From filename: ")
            + Text(target.patientId).font(Theme.Fonts.mono(12)).foregroundStyle(Theme.Colors.paper)
            + Text("  ·  \(target.patientName.reportText)  ·  \(target.age.reportText) · \(target.gender.reportText)"))
            .textStyle(.dim)
    }

    @ViewBuilder
    private var matches: some View {
        if results.error != nil {
            LoadStateView(results) { await fetch() }
        } else if let records = results.value, !records.isEmpty {
            ForEach(records) { row($0).transition(.opacity) }
        } else {
            Text(results.value == nil && !search.isEmpty ? "Searching…" : "No matches.")
                .textStyle(.dim)
                .padding(Theme.Spacing.md)
        }
    }

    private func row(_ record: RecordSummary) -> some View {
        HStack(spacing: Theme.Spacing.md) {
            VStack(alignment: .leading, spacing: 2) {
                Text(record.patientName.reportText).textStyle(.body)
                (Text(record.patientId ?? "").font(Theme.Fonts.mono(11))
                    + Text("  ·  \(record.date ?? "") · Sl# \(record.serialNo ?? "")").font(Theme.Fonts.sans(11)))
                    .foregroundStyle(Theme.Colors.paperDim)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            Button("Assign") {
                Task {
                    let done = await assign.run {
                        try await model.api.reports.assign(target.id, toRecord: record.id)
                    }
                    if done { onAssigned() }
                }
            }
            .buttonStyle(ReportButtonStyle(kind: .primary))
            .disabled(assign.isRunning)
            .accessibilityLabel("Assign to \(record.patientName.reportText), \(record.date ?? "")")
        }
        .padding(.vertical, Theme.Spacing.sm)
        .padding(.horizontal, Theme.Spacing.md)
        .background(Theme.Colors.cardAlt, in: RoundedRectangle(cornerRadius: Theme.Radius.sm, style: .continuous))
    }

    private func runSearch() async {
        // The first search, for the report's own patient ID, starts at once.
        if results.value != nil || search != target.patientId {
            try? await Task.sleep(for: .milliseconds(250))
            guard !Task.isCancelled else { return }
        }
        await fetch()
    }

    /// Earlier results stay on screen meanwhile, and when the field is emptied.
    private func fetch() async {
        guard !search.isEmpty else { return }
        await results.load {
            try await model.api.records.list(RecordsQuery(search: search, limit: 20)).records
        }
    }
}

extension Optional where Wrapped == String {
    /// The text, or "—" when there is none.
    var reportText: String {
        guard let self, !self.isEmpty else { return "—" }
        return self
    }
}
