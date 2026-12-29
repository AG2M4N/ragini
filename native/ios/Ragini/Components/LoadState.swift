import SwiftUI

/// Stand-in for the first load of a screen: a spinner, or the error with a
/// "Try again" button. Shows nothing once there is something to display.
///
///     LoadStateView(loader) { await load() }
struct LoadStateView<Skeleton: View>: View {
    private let skeleton: Skeleton
    private let error: String?
    private let hasValue: Bool
    private let retry: () async -> Void

    init<Value>(_ loader: Loader<Value>, retry: @escaping () async -> Void, @ViewBuilder skeleton: () -> Skeleton) {
        self.skeleton = skeleton()
        error = loader.visibleError
        hasValue = loader.value != nil
        self.retry = retry
    }

    var body: some View {
        if let error {
            VStack(spacing: Theme.Spacing.sm) {
                Callout(error)
                Button("Try again") { Task { await Refresh.$askedByUser.withValue(true) { await retry() } } }
                    .buttonStyle(.ragini(.ghost, wide: false))
            }
            .frame(maxWidth: .infinity)
            .transition(.expand)
        } else if !hasValue {
            skeleton.transition(.opacity)
        }
    }
}

extension LoadStateView where Skeleton == SkeletonRows {
    init<Value>(_ loader: Loader<Value>, retry: @escaping () async -> Void) {
        self.init(loader, retry: retry) { SkeletonRows() }
    }
}

/// Text for an empty list.
struct EmptyNote: View {
    let text: String
    init(_ text: String) { self.text = text }

    var body: some View {
        Text(text)
            .textStyle(.dim)
            .multilineTextAlignment(.center)
            .frame(maxWidth: .infinity)
            .padding(Theme.Spacing.xl)
    }
}

/// Body of a screen that has not been ported yet.
struct NotPortedYet: View {
    var body: some View {
        Card { Text("This screen has not been ported yet.").textStyle(.dim) }
    }
}
