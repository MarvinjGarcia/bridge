import SwiftUI

@main
struct BridgeApp: App {
    @State private var model = BridgeModel.live()
    @State private var loginItem = LoginItem.live()

    var body: some Scene {
        MenuBarExtra {
            MenuView(model: model, loginItem: loginItem)
        } label: {
            MenuBarLabel(snapshot: model.snapshot)
        }
        .menuBarExtraStyle(.window)
    }
}
