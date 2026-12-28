import SwiftUI

@main
struct RaginiApp: App {
    @State private var model = AppModel()
    @Environment(\.scenePhase) private var scenePhase

    var body: some Scene {
        WindowGroup {
            RootView()
                .environment(model)
                .preferredColorScheme(.dark)
                .tint(Theme.Colors.accent)
                .dynamicTypeSize(...DynamicTypeSize.xxLarge)
                .task { await model.start() }
        }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active { model.connection.returnedToForeground() }
        }
    }
}

struct RootView: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        ZStack {
            Theme.Colors.bg.ignoresSafeArea()
            switch model.stage {
            case .loading:
                ProgressView().tint(Theme.Colors.accent)
            case .connecting:
                ConnectionView()
            case .login:
                LoginView()
            case .main:
                MainView()
                // Covers rather than replaces the screens, so the user returns
                // to where they were when the connection comes back.
                if !model.connection.isReady { ConnectionView() }
            }
        }
    }
}
