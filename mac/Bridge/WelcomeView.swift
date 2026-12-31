import BridgeKit
import SwiftUI

/// What is seen the first time the app opens, when it knows no phone yet. The symbol makes itself,
/// as when the app of the phone opens, and then it says how to begin. Without this the app would
/// start as one more icon in the menu bar, and nobody would know that it did.
struct WelcomeView: View {
    let model: BridgeModel
    let close: () -> Void

    var body: some View {
        let snapshot = model.snapshot
        VStack(spacing: 0) {
            if let name = snapshot.phoneName {
                Paired(name: name, connected: snapshot.connection == .connected, close: close)
            } else if let offer = snapshot.offer {
                PairingCodeView(offer: offer, cancel: model.cancelPairing)
                    .padding(.top, 18)
            } else {
                Joining(symbolWidth: 170, showsName: true)
                    .frame(maxWidth: .infinity)
                    .frame(height: 190)
                    .accessibilityElement()
                    .accessibilityLabel(Text(verbatim: AppName.current))
                    .accessibilityAddTraits(.isHeader)
                Text("Your phone and your Mac, connected.")
                    .font(.system(size: 14))
                    .foregroundStyle(.secondary)
                Text("Open the app on your Android phone and scan the code that appears here.")
                    .multilineTextAlignment(.center)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.top, 22)
                Button(action: model.pair) {
                    Text("Show pairing code").frame(maxWidth: .infinity)
                }
                .buttonStyle(.borderedProminent)
                .controlSize(.large)
                .keyboardShortcut(.defaultAction)
                .padding(.top, 18)
                Text("Local connection · No account")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                    .padding(.top, 12)
            }
        }
        .padding(.top, 14)
        .padding([.horizontal, .bottom], 26)
        .frame(width: 360)
        .tint(Palette.control)
    }
}

/// The bridge closes, and the app says where it will be from now on.
private struct Paired: View {
    let name: String
    let connected: Bool
    let close: () -> Void
    @State private var joined = false

    var body: some View {
        LivingBridge(
            connected: joined && connected, searching: true, stream: nil, ringing: false, watched: true,
            symbolWidth: 170, top: 46
        )
        .frame(maxWidth: .infinity)
        .frame(height: 190)
        .task {
            // A moment open first, so that it is seen to close.
            try? await Task.sleep(for: .milliseconds(450))
            joined = true
        }
        Text("Paired with \(name)")
            .font(.system(size: 15, weight: .semibold))
            .multilineTextAlignment(.center)
        Text("\(AppName.current) lives in the menu bar, at the top of the screen. From there you ring the phone and send it files.")
            .foregroundStyle(.secondary)
            .multilineTextAlignment(.center)
            .fixedSize(horizontal: false, vertical: true)
            .padding(.top, 6)
        Button(action: close) {
            Text("Got it").frame(maxWidth: .infinity)
        }
        .buttonStyle(.borderedProminent)
        .controlSize(.large)
        .keyboardShortcut(.defaultAction)
        .padding(.top, 20)
    }
}
