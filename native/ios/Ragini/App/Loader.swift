import SwiftUI

/// What a screen reads from the server: the last good value, whether a request
/// is running, and why the last one failed. Keeps the old value on screen while
/// reloading or after a failure.
///
///     @State private var stats = Loader<Stats>()
///     …
///     .task { await load() }
///     func load() async { await stats.load { try await model.api.stats.get() } }
@MainActor @Observable
final class Loader<Value> {
    private(set) var value: Value?
    private(set) var error: String?
    private(set) var isLoading = false
    @ObservationIgnored private var latest = 0

    nonisolated init() {}

    func load(_ fetch: () async throws -> Value) async {
        latest += 1
        let mine = latest
        isLoading = true
        do {
            let v = try await fetch()
            guard mine == latest else { return } // a newer load took over
            value = v
            error = nil
        } catch {
            guard mine == latest else { return }
            if !(error is CancellationError) { self.error = error.localizedDescription }
        }
        isLoading = false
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
            return true
        } catch {
            if !(error is CancellationError) { self.error = error.localizedDescription }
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

    /// Runs `work` when the view appears and then every `seconds` while it is
    /// on screen.
    func polling(every seconds: Double, _ work: @escaping () async -> Void) -> some View {
        task {
            while !Task.isCancelled {
                await work()
                try? await Task.sleep(for: .seconds(seconds))
            }
        }
    }
}
