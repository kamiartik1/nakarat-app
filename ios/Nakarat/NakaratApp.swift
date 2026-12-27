import SwiftUI

@main
struct NakaratApp: App {
    @StateObject private var model = AppModel()
    @Environment(\.scenePhase) private var scenePhase

    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(model)
                .onOpenURL { url in
                    model.handleOpenURL(url)
                }
                .onChangeCompat(of: scenePhase) { phase in
                    model.scenePhaseChanged(phase)
                }
        }
    }
}
