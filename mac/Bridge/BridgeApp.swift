import SwiftUI

@main
struct BridgeApp: App {
    @State private var model: BridgeModel
    @State private var loginItem: LoginItem
    private let windows: AppWindows

    init() {
        let windows = AppWindows()
        #if DEBUG
        if let folder = Shots.folder {
            _model = State(initialValue: BridgeModel())
            _loginItem = State(initialValue: LoginItem())
            self.windows = windows
            Task { await Shots.take(into: folder) }
            return
        }
        #endif
        let model = BridgeModel.live()
        model.whenReady = { [weak model] connection in
            guard let model else { return }
            if connection == .notPaired { windows.welcomeTheFirstTime(model: model) }
            // Once there is a phone, the welcome has nothing left to say.
            else { UserDefaults.standard.set(true, forKey: Preference.welcomed) }
        }
        _model = State(initialValue: model)
        _loginItem = State(initialValue: LoginItem.live())
        self.windows = windows
    }

    var body: some Scene {
        MenuBarExtra {
            MenuView(model: model) { windows.showSettings($0, model: model, loginItem: loginItem) }
        } label: {
            MenuBarLabel(snapshot: model.snapshot)
        }
        .menuBarExtraStyle(.window)
    }
}
