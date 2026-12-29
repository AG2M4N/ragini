import SwiftUI
import UIKit

/// Whether the user asked for what is being loaded (pulled down, "Try again"),
/// as opposed to a refresh in the background.
enum Refresh {
    @TaskLocal static var askedByUser = false
}

/// What a screen reads from the server: the last good value, whether a request
/// is running, and why the last one failed. Keeps the old value on screen while
/// reloading or after a failure.
///
/// With a key it starts out with the value that was last loaded under that key,
/// so the screen is complete from its first frame.
///
///     @State private var stats = Loader<Stats>("stats")
///     …
///     .loads { await load() }
///     func load() async { await stats.load { try await model.api.stats.get() } }
@MainActor @Observable
final class Loader<Value> {
    private(set) var value: Value?
    private(set) var error: String?
    private(set) var isLoading = false
    /// When `value` came from the server.
    private(set) var fetchedAt: Date?
    /// False while `value` is one kept from before this screen was opened.
    private(set) var isFresh = false
    /// The user asked for the load that failed.
    private var errorWanted = false
    @ObservationIgnored private var latest = 0
    @ObservationIgnored private var key: String?

    nonisolated init(_ key: String? = nil) {
        guard let key else { return }
        // Views, and with them their loaders, are only made on the main thread.
        MainActor.assumeIsolated { show(key) }
    }

    /// The error, when it is worth showing: a failed refresh in the background
    /// leaves the screen as it was.
    var visibleError: String? { value == nil || errorWanted ? error : nil }

    func load(_ fetch: () async throws -> Value) async {
        latest += 1
        let mine = latest
        let key = key
        let epoch = Snapshots.shared.epoch
        isLoading = true
        do {
            let v = try await fetch()
            if let key { Snapshots.shared.store(v, for: key, epoch: epoch) }
            guard mine == latest else { return } // a newer load took over
            value = v
            fetchedAt = Date()
            isFresh = true
            error = nil
        } catch {
            guard mine == latest else { return }
            if !(error is CancellationError) {
                self.error = error.localizedDescription
                errorWanted = Refresh.askedByUser
            }
        }
        isLoading = false
    }

    /// Loads something else from now on (another day, another filter), starting
    /// with what is known about it.
    func show(_ key: String) {
        guard key != self.key else { return }
        reset()
        self.key = key
        if let saved: Snapshots.Saved<Value> = Snapshots.shared.value(key) {
            value = saved.value
            fetchedAt = saved.at
        }
    }

    /// Changes the value locally, e.g. to append a page or drop a deleted row.
    func update(_ change: (inout Value) -> Void) {
        guard var v = value else { return }
        change(&v)
        value = v
    }

    func reset() {
        latest += 1
        value = nil
        error = nil
        fetchedAt = nil
        isFresh = false
        isLoading = false
    }
}

/// Something the user does that talks to the server: runs once at a time and
/// keeps the error for display (`.errorAlert`, or a `Callout`).
///
///     @State private var save = ServerAction()
///     Button("Save") { Task { if await save.run({ try await … }) { dismiss() } } }
///         .buttonStyle(.ragini(.primary, busy: save.isRunning)).disabled(save.isRunning)
@MainActor @Observable
final class ServerAction {
    private(set) var isRunning = false
    var error: String?

    nonisolated init() {}

    /// Returns true when `work` succeeded.
    @discardableResult
    func run(_ work: () async throws -> Void) async -> Bool {
        guard !isRunning else { return false }
        isRunning = true
        error = nil
        defer { isRunning = false }
        do {
            try await work()
            UINotificationFeedbackGenerator().notificationOccurred(.success)
            return true
        } catch {
            if !(error is CancellationError) {
                self.error = error.localizedDescription
                UINotificationFeedbackGenerator().notificationOccurred(.error)
            }
            return false
        }
    }
}

extension View {
    /// Shows a `ServerAction`'s error as an alert.
    func errorAlert(_ title: String, _ action: ServerAction) -> some View {
        alert(title, isPresented: Binding(get: { action.error != nil },
                                          set: { if !$0 { action.error = nil } })) {
            Button("OK", role: .cancel) {}
        } message: {
            Text(action.error ?? "")
        }
    }

    /// Runs `work` when the view appears, and again when a lost connection is back.
    func loads(_ work: @escaping () async -> Void) -> some View {
        modifier(Loads(id: 0, seconds: { nil }, work: work))
    }

    /// Same, and then every `seconds` while the view is on screen.
    func polling(every seconds: Double, _ work: @escaping () async -> Void) -> some View {
        modifier(Loads(id: 0, seconds: { seconds }, work: work))
    }

    /// Same, starting over whenever `id` changes: what is loaded depends on it.
    func polling<ID: Equatable>(_ id: ID, every seconds: @escaping () -> Double,
                                _ work: @escaping () async -> Void) -> some View {
        modifier(Loads(id: id, seconds: seconds, work: work))
    }
}

private struct Loads<ID: Equatable>: ViewModifier {
    @Environment(AppModel.self) private var model
    let id: ID
    let seconds: () -> Double?
    let work: () async -> Void
    /// Goes up to start over with the same `id`.
    @State private var round = 0
    @State private var running = 0

    private struct Key: Equatable {
        let id: ID
        let round: Int
    }

    func body(content: Content) -> some View {
        content
            .task(id: Key(id: id, round: round)) {
                await run()
                while !Task.isCancelled, let seconds = seconds() {
                    try? await Task.sleep(for: .seconds(seconds))
                    if !Task.isCancelled { await run() }
                }
            }
            .onChange(of: model.connection.isReady) { _, ready in
                // Without a connection, requests wait for one and are then sent
                // by themselves. That leaves two cases: a request on its way
                // over the connection that was lost is abandoned for one that
                // waits; and what was not being loaded is brought up to date.
                if ready != (running > 0) { round += 1 }
            }
    }

    private func run() async {
        running += 1
        await work()
        running -= 1
    }
}
