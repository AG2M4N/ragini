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
                EmptyView() // a moment, on the launch screen's black
            case .login:
                LoginView().transition(.opacity.combined(with: .scale(scale: 0.98)))
            case .main:
                MainView().transition(.opacity.combined(with: .scale(scale: 0.98)))
            }
        }
        .animation(Motion.gentle, value: model.stage)
    }
}
