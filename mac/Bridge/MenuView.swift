import BridgeKit
import SwiftUI

struct MenuBarLabel: View {
    let snapshot: BridgeSnapshot

    private var symbol: String {
        snapshot.transfers.contains(where: \.isActive) ? "arrow.up.arrow.down" : "smartphone"
    }

    var body: some View {
        if let battery = snapshot.battery {
            Image(systemName: symbol)
            Text(verbatim: "\(battery.level)%")
        } else {
            Image(systemName: symbol)
                .opacity(snapshot.connection == .connected ? 1 : 0.5)
                .accessibilityLabel(AppName.current)
        }
    }
}

struct MenuView: View {
    let model: BridgeModel
    let loginItem: LoginItem
    @State private var confirmingUnpair = false

    private var snapshot: BridgeSnapshot { model.snapshot }

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            if let problem = snapshot.problem {
                ProblemView(problem: problem)
            }
            switch snapshot.connection {
            case .starting:
                ProgressView().controlSize(.small).frame(maxWidth: .infinity)
            case .notPaired:
                if let offer = snapshot.offer {
                    PairingCodeView(offer: offer, cancel: model.cancelPairing)
                } else {
                    NotPairedView(pair: model.pair)
                }
            case .offline, .connected:
                PhoneView(
                    snapshot: snapshot, ring: model.ring, stop: model.stopRinging, send: model.chooseFiles,
                    press: model.press
                )
            }
            ForEach(snapshot.transfers) { transfer in
                TransferView(
                    transfer: transfer,
                    cancel: { model.cancel(transfer) },
                    dismiss: { model.dismiss(transfer) },
                    reveal: { Finder.reveal(transfer.saved) }
                )
            }
            if snapshot.phoneName != nil {
                ClipboardToggle(isOn: Bindable(model).sharesClipboard, isAllowed: model.canReadClipboard)
                if model.notificationsDenied {
                    Label {
                        Text("Notifications are off, so you will not see codes or received files. Turn them on in System Settings → Notifications → \(AppName.current).")
                            .fixedSize(horizontal: false, vertical: true)
                    } icon: {
                        Image(systemName: "bell.slash.fill").foregroundStyle(.orange)
                    }
                    .font(.callout)
                }
            }
            Divider()
            footer
        }
        .padding(16)
        .frame(width: 280)
        .onChange(of: snapshot.connection) { confirmingUnpair = false }
        .onReceive(NotificationCenter.default.publisher(for: NSWindow.didBecomeKeyNotification)) { _ in
            model.menuOpened()
            loginItem.refresh()
        }
    }

    @ViewBuilder private var footer: some View {
        if confirmingUnpair {
            Text("Unpair \(snapshot.phoneName ?? "")? You will have to scan a new code to connect again.")
                .font(.callout)
                .fixedSize(horizontal: false, vertical: true)
            HStack {
                Spacer()
                Button("Cancel") { confirmingUnpair = false }
                Button("Unpair", role: .destructive) {
                    confirmingUnpair = false
                    model.unpair()
                }
            }
        } else {
            Toggle("Open at login", isOn: Binding { loginItem.isOn } set: { loginItem.set($0) })
                .font(.callout)
            HStack {
                if snapshot.phoneName != nil {
                    Button("Unpair…") { confirmingUnpair = true }
                }
                Spacer()
                Button("Quit \(AppName.current)") { NSApplication.shared.terminate(nil) }
                    .keyboardShortcut("q")
            }
            .buttonStyle(.plain)
            .foregroundStyle(.secondary)
            .font(.callout)
        }
    }
}

private struct ClipboardToggle: View {
    @Binding var isOn: Bool
    let isAllowed: Bool

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Toggle("Paste on the phone what I copy here", isOn: $isOn)
                .help("Only text. What a password manager copies is not sent.")
            if isOn && !isAllowed {
                Text("macOS does not let the app read what you copy. Allow it in System Settings → Privacy & Security.")
                    .foregroundStyle(.secondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
        .font(.callout)
    }
}

private struct NotPairedView: View {
    let pair: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text("No phone paired").font(.headline)
            Text("Open the app on your Android phone and scan the code that appears here.")
                .font(.callout)
                .foregroundStyle(.secondary)
                .fixedSize(horizontal: false, vertical: true)
        }
        Button(action: pair) {
            Text("Show pairing code").frame(maxWidth: .infinity)
        }
        .buttonStyle(.borderedProminent)
        .controlSize(.large)
    }
}

private struct PhoneView: View {
    let snapshot: BridgeSnapshot
    let ring: () -> Void
    let stop: () -> Void
    let send: () -> Void
    let press: (MusicKey) -> Void

    private var connected: Bool { snapshot.connection == .connected }

    var body: some View {
        HStack(spacing: 12) {
            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: snapshot.phoneName ?? "").font(.headline).lineLimit(1)
                Text(connected ? "Connected" : "Not connected")
                    .font(.callout)
                    .foregroundStyle(.secondary)
            }
            Spacer()
            if let battery = snapshot.battery {
                BatteryView(battery: battery)
            }
        }
        if connected, let music = snapshot.music {
            MusicView(music: music, press: press)
        }
        if connected {
            VStack(alignment: .leading, spacing: 6) {
                ringButton
                if snapshot.ring == .noAnswer {
                    Text("The phone did not answer. Try again.")
                        .font(.callout)
                        .foregroundStyle(.red)
                }
                Button(action: send) {
                    Label("Send files…", systemImage: "arrow.up.doc").frame(maxWidth: .infinity)
                }
                .controlSize(.large)
                .help("You can also drop them on the icon in the menu bar.")
            }
        } else {
            Text("It connects by itself when both devices are on the same Wi-Fi network.")
                .font(.callout)
                .foregroundStyle(.secondary)
                .fixedSize(horizontal: false, vertical: true)
        }
    }

    @ViewBuilder private var ringButton: some View {
        switch snapshot.ring {
        case .ringing:
            Button(action: stop) {
                Label("Stop ringing", systemImage: "stop.fill").frame(maxWidth: .infinity)
            }
            .buttonStyle(.borderedProminent)
            .tint(.red)
            .controlSize(.large)
        case .idle, .requested, .noAnswer:
            Button(action: ring) {
                Label("Ring phone", systemImage: "bell.and.waves.left.and.right").frame(maxWidth: .infinity)
            }
            .controlSize(.large)
            .disabled(snapshot.ring == .requested)
        }
    }
}

/// What is playing on the phone, with the keys to control it.
private struct MusicView: View {
    let music: Music
    let press: (MusicKey) -> Void

    var body: some View {
        HStack(spacing: 2) {
            VStack(alignment: .leading, spacing: 1) {
                if let title = music.title {
                    Text(verbatim: title).fontWeight(.medium).lineLimit(1).help(Text(verbatim: title))
                } else {
                    Text("Playing on the phone").fontWeight(.medium).lineLimit(1)
                }
                if let artist = music.artist {
                    Text(verbatim: artist).foregroundStyle(.secondary).lineLimit(1)
                }
            }
            .font(.callout)
            .accessibilityElement(children: .combine)
            Spacer(minLength: 6)
            key(.previous, symbol: "backward.fill", label: "Previous").disabled(!music.canSkipPrevious)
            if music.playing {
                key(.pause, symbol: "pause.fill", label: "Pause")
            } else {
                key(.play, symbol: "play.fill", label: "Play")
            }
            key(.next, symbol: "forward.fill", label: "Next").disabled(!music.canSkipNext)
        }
        .padding(.leading, 10)
        .padding(.trailing, 4)
        .padding(.vertical, 6)
        .background(.quaternary.opacity(0.5), in: RoundedRectangle(cornerRadius: 8))
    }

    private func key(_ key: MusicKey, symbol: String, label: LocalizedStringKey) -> some View {
        Button {
            press(key)
        } label: {
            Image(systemName: symbol).frame(width: 26, height: 26).contentShape(Rectangle())
        }
        .buttonStyle(.borderless)
        .help(label)
        .accessibilityLabel(label)
    }
}

private struct BatteryView: View {
    let battery: BridgeSnapshot.Battery

    private var symbol: String {
        if battery.charging { return "battery.100percent.bolt" }
        return switch battery.level {
        case ..<13: "battery.0percent"
        case ..<38: "battery.25percent"
        case ..<63: "battery.50percent"
        case ..<88: "battery.75percent"
        default: "battery.100percent"
        }
    }

    var body: some View {
        HStack(spacing: 6) {
            Text(verbatim: "\(battery.level)%").monospacedDigit()
            Image(systemName: symbol)
                .foregroundStyle(battery.charging ? .green : battery.level <= 15 ? .red : .primary)
        }
        .font(.title3)
        .accessibilityElement()
        .accessibilityLabel(battery.charging ? "Battery, charging" : "Battery")
        .accessibilityValue(Text(verbatim: "\(battery.level)%"))
    }
}

private struct ProblemView: View {
    let problem: BridgeSnapshot.Problem

    var body: some View {
        Label {
            VStack(alignment: .leading, spacing: 2) {
                Text(message)
                if let detail {
                    Text(verbatim: detail).foregroundStyle(.secondary)
                }
            }
            .font(.callout)
            .fixedSize(horizontal: false, vertical: true)
        } icon: {
            Image(systemName: "exclamationmark.triangle.fill").foregroundStyle(.orange)
        }
    }

    private var message: LocalizedStringKey {
        switch problem {
        case .localNetworkDenied:
            "Allow access to the local network in System Settings → Privacy & Security → Local Network."
        case .cannotListen: "This Mac cannot accept connections."
        case .cannotReadStore: "The pairing data is damaged."
        case .cannotSave: "The pairing could not be saved."
        }
    }

    private var detail: String? {
        switch problem {
        case .localNetworkDenied: nil
        case .cannotListen(let reason), .cannotReadStore(let reason), .cannotSave(let reason): reason
        }
    }
}
