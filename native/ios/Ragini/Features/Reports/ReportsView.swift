import SwiftUI

/// Reports the server could not attach to a record by itself. Owners and staff
/// can do the same things here.
struct ReportsView: View {
    private enum Queue: CaseIterable {
        case pending, mismatch, stuck

        var label: String {
            switch self {
            case .pending: return "Pending"
            case .mismatch: return "Mismatch"
            case .stuck: return "Stuck"
            }
        }

        var countTone: Tone { self == .pending ? .info : .bad }

        var emptyText: String {
            switch self {
            case .pending: return "No pending reports — every incoming report has matched a record."
            case .mismatch: return "No mismatched reports."
            case .stuck: return "No stuck reports — nothing is waiting on you."
            }
        }
    }

    @Environment(AppModel.self) private var model
    @State private var queue = Queue.pending
    @State private var pending = Loader<[PendingReport]>("reports/pending")
    @State private var mismatch = Loader<[PendingReport]>("reports/mismatch")
    @State private var stuck = Loader<[PendingReport]>("reports/stuck")
    @State private var retryAll = ServerAction()
    /// Reports with a request under way.
    @State private var retrying: Set<Int> = []
    @State private var discarding: Set<Int> = []
    @State private var assignTarget: PendingReport?
    @State private var discardTarget: PendingReport?
    @State private var failure: Failure?
    @Namespace private var underline

    private struct Failure {
        let title: String
        let message: String
    }

    var body: some View {
        VStack(spacing: 0) {
            header.entrance(0)
            tabs.entrance(1)
            // Only the list scrolls; the header and tabs stay.
            Screen(onRefresh: { await load(queue) }) { list }
                .id(queue)
                .transition(.opacity)
                .entrance(2)
        }
        .background(Theme.Colors.bg.ignoresSafeArea())
        .polling(every: 30) { await loadAll() }
        .sheet(item: $assignTarget) { target in
            AssignReportSheet(target: target) {
                if assignTarget?.id == target.id { assignTarget = nil }
                Task { await loadAll() }
            }
        }
        .alert("Discard report?", isPresented: isPresent($discardTarget), presenting: discardTarget) { report in
            Button("Cancel", role: .cancel) {}
            Button("Discard", role: .destructive) { Task { await discard(report) } }
        } message: { report in
            Text("Discard the report for \(report.patientName.reportText)?\n\nThe PDF file will be deleted.")
        }
        .background {
            Color.clear.alert(failure?.title ?? "", isPresented: isPresent($failure), presenting: failure) { _ in
                Button("OK", role: .cancel) {}
            } message: { Text($0.message) }
        }
        .errorAlert("Retry failed", retryAll)
    }

    // MARK: Pieces

    private var header: some View {
        HStack(spacing: Theme.Spacing.sm) {
            VStack(alignment: .leading, spacing: 0) {
                Text("Reports").textStyle(.h1).accessibilityAddTraits(.isHeader)
                Text("Awaiting a matching record or manual review").textStyle(.dim)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            Button(retryAll.isRunning ? "Retrying…" : "↻ Retry") {
                Task {
                    await retryAll.run { try await model.api.reports.retryPending() }
                    await loadAll()
                }
            }
            .buttonStyle(ReportButtonStyle(kind: .ghost))
            .disabled(retryAll.isRunning)
            .accessibilityLabel(retryAll.isRunning ? "Retrying…" : "Retry all pending reports")
        }
        .padding(.horizontal, Theme.Spacing.lg)
        .padding(.top, Theme.Spacing.md)
        .padding(.bottom, Theme.Spacing.sm)
    }

    private var tabs: some View {
        HStack(spacing: 0) {
            ForEach(Queue.allCases, id: \.self) { tab($0) }
            Spacer(minLength: 0)
        }
        .padding(.horizontal, Theme.Spacing.lg)
        .overlay(alignment: .bottom) { Theme.Colors.border.frame(height: 1) }
        .padding(.bottom, Theme.Spacing.sm)
    }

    private func tab(_ q: Queue) -> some View {
        let active = q == queue
        let count = loader(q).value?.count ?? 0
        return Button { withAnimation(Motion.standard) { queue = q } } label: {
            HStack(spacing: 6) {
                Text(q.label)
                    .font(Theme.Fonts.sans(13, .medium))
                    .foregroundStyle(active ? Theme.Colors.paper : Theme.Colors.paperDim)
                    .lineLimit(1)
                if count > 0 {
                    Badge(String(count), tone: active ? q.countTone : .neutral)
                        .rolls(count)
                        .transition(.scale.combined(with: .opacity))
                }
            }
            .animation(Motion.standard, value: count)
            .padding(.horizontal, Theme.Spacing.md)
            .frame(minHeight: 40)
            .overlay(alignment: .bottom) {
                // One line that slides to the chosen tab.
                if active {
                    Theme.Colors.accent.frame(height: 2).matchedGeometryEffect(id: "line", in: underline)
                }
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.press)
        .sensoryFeedback(.selection, trigger: active) { _, now in now }
        .accessibilityAddTraits(active ? .isSelected : [])
    }

    @ViewBuilder
    private var list: some View {
        let current = loader(queue)
        LoadStateView(current, retry: { await load(queue) }) { ReportSkeleton() }
        if let reports = current.value {
            if reports.isEmpty {
                // After a failed reload "nothing is waiting" may not be true.
                if current.error == nil { EmptyNote(queue.emptyText).transition(.opacity) }
            } else {
                LazyVStack(spacing: Theme.Spacing.sm) {
                    ForEach(reports) { report in
                        ReportRow(report: report,
                                  retrying: retrying.contains(report.id),
                                  discarding: discarding.contains(report.id),
                                  onRetry: { Task { await retry(report) } },
                                  onAssign: { assignTarget = report },
                                  onDiscard: { discardTarget = report })
                            .transition(.opacity.combined(with: .scale(scale: 0.96)))
                    }
                }
                .animation(Motion.standard, value: reports.map(\.id))
                .padding(.top, Theme.Spacing.sm)
            }
        }
    }

    // MARK: Loading

    private func loader(_ q: Queue) -> Loader<[PendingReport]> {
        switch q {
        case .pending: return pending
        case .mismatch: return mismatch
        case .stuck: return stuck
        }
    }

    private func load(_ q: Queue) async {
        let reports = model.api.reports
        await loader(q).load {
            switch q {
            case .pending: return try await reports.pending()
            case .mismatch: return try await reports.mismatch()
            case .stuck: return try await reports.stuck()
            }
        }
    }

    private func loadAll() async {
        async let a: Void = load(.pending)
        async let b: Void = load(.mismatch)
        async let c: Void = load(.stuck)
        _ = await (a, b, c)
    }

    // MARK: Actions

    // Several reports can be worked on at once. The queues are reloaded after a
    // failure too: the server may have moved the report to another one.

    private func retry(_ report: PendingReport) async {
        guard retrying.insert(report.id).inserted else { return }
        do {
            try await model.api.reports.retryOne(report.id)
        } catch {
            show(error, title: "Retry failed")
        }
        retrying.remove(report.id)
        await loadAll()
    }

    private func discard(_ report: PendingReport) async {
        guard discarding.insert(report.id).inserted else { return }
        do {
            try await model.api.reports.discard(report.id)
        } catch {
            show(error, title: "Discard failed")
        }
        await loadAll()
        discarding.remove(report.id)
    }

    private func show(_ error: Error, title: String) {
        guard !(error is CancellationError) else { return }
        failure = Failure(title: title, message: error.localizedDescription)
    }

    private func isPresent<T>(_ item: Binding<T?>) -> Binding<Bool> {
        Binding(get: { item.wrappedValue != nil }, set: { if !$0 { item.wrappedValue = nil } })
    }
}

private struct ReportSkeleton: View {
    var body: some View {
        VStack(spacing: Theme.Spacing.sm) {
            ForEach(0..<3, id: \.self) { _ in
                VStack(alignment: .leading, spacing: 10) {
                    SkeletonBar(width: 170, height: 14)
                    SkeletonBar(width: 210, height: 9)
                    HStack(spacing: Theme.Spacing.sm) {
                        ForEach(0..<3, id: \.self) { _ in
                            SkeletonBar(width: 76, height: 34, radius: Theme.Radius.sm)
                        }
                    }
                    .padding(.top, 4)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(Theme.Spacing.md)
                .surface()
            }
        }
        .padding(.top, Theme.Spacing.sm)
        .loadingShimmer()
    }
}

private struct ReportRow: View {
    let report: PendingReport
    let retrying: Bool
    let discarding: Bool
    let onRetry: () -> Void
    let onAssign: () -> Void
    let onDiscard: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(report.patientName.reportText)
                .font(Theme.Fonts.sans(14, .semibold)).foregroundStyle(Theme.Colors.paper)
            (Text(report.patientId).font(Theme.Fonts.mono(11))
                + Text("  ·  \(report.age.reportText) · \(report.gender.reportText)").font(Theme.Fonts.sans(11)))
                .foregroundStyle(Theme.Colors.paperDim)
            Text(timeline)
                .font(Theme.Fonts.sans(11)).foregroundStyle(Theme.Colors.paperDim)
            HStack(spacing: Theme.Spacing.sm) {
                Button(retrying ? "Retrying…" : "↻ Retry", action: onRetry)
                    .buttonStyle(ReportButtonStyle(kind: .ghost))
                    .disabled(retrying || discarding)
                Button("Assign…", action: onAssign)
                    .buttonStyle(ReportButtonStyle(kind: .primary))
                    .disabled(discarding)
                Button("Discard", action: onDiscard)
                    .buttonStyle(ReportButtonStyle(kind: .danger))
                    .disabled(discarding)
            }
            .padding(.top, Theme.Spacing.sm)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(Theme.Spacing.md)
        .surface()
        .opacity(discarding ? 0.5 : 1)
        .animation(Motion.standard, value: discarding)
    }

    private var timeline: String {
        var parts = ["received \(relativeTime(report.firstReceived))"]
        if let last = report.lastAttempt, !last.isEmpty { parts.append("last try \(relativeTime(last))") }
        parts.append("attempts: \(report.attempts ?? 0)")
        return parts.joined(separator: "  ·  ")
    }
}

/// The compact buttons of the report lists; the shared style is form-sized.
struct ReportButtonStyle: ButtonStyle {
    enum Kind { case primary, ghost, danger }

    let kind: Kind
    @Environment(\.isEnabled) private var isEnabled

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(Theme.Fonts.sans(12, kind == .ghost ? .medium : .semibold))
            .foregroundStyle(foreground)
            .lineLimit(1)
            .padding(.horizontal, Theme.Spacing.md)
            .frame(minHeight: 34)
            .background(background, in: RoundedRectangle(cornerRadius: Theme.Radius.sm, style: .continuous))
            .contentShape(Rectangle().inset(by: -4))
            .opacity(isEnabled ? 1 : 0.5)
            .animation(Motion.standard, value: isEnabled)
            .modifier(PressEffect(pressed: configuration.isPressed))
    }

    private var foreground: Color {
        switch kind {
        case .primary: return Theme.Colors.onAccent
        case .ghost: return Theme.Colors.paper
        case .danger: return Theme.Colors.bad
        }
    }

    private var background: Color {
        switch kind {
        case .primary: return Theme.Colors.accent
        case .ghost: return Theme.Colors.cardAlt
        case .danger: return Theme.Colors.badSoft
        }
    }
}
