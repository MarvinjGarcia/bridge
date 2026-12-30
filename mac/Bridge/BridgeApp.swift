import SwiftUI

@main
struct BridgeApp: App {
    @State private var model = BridgeModel.live()

    var body: some Scene {
        MenuBarExtra {
            MenuView(model: model)
        } label: {
            MenuBarLabel(snapshot: model.snapshot)
        }
        .menuBarExtraStyle(.window)
    }
}
