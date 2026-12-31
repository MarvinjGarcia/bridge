import BridgeKit
import SwiftUI

/// What is chosen once and then left alone, away from the menu: how the app behaves, which phone
/// it knows and who made it.
struct SettingsView: View {
    let model: BridgeModel
    let loginItem: LoginItem
    @Bindable var route: SettingsRoute

    var body: some View {
        VStack(spacing: 18) {
            Picker("", selection: $route.tab) {
                Text("General").tag(SettingsTab.general)
                Text("Phone").tag(SettingsTab.phone)
                Text("About").tag(SettingsTab.about)
            }
            .pickerStyle(.segmented)
            .labelsHidden()
            .fixedSize()
            switch route.tab {
            case .general: GeneralPane(model: model, loginItem: loginItem)
            case .phone: PhonePane(model: model)
            case .about: AboutPane(shown: route.shown)
            }
        }
        .padding(.top, 12)
        .padding([.horizontal, .bottom], 20)
        .frame(width: 440)
        .tint(Palette.control)
    }
}

private struct GeneralPane: View {
    let model: BridgeModel
    let loginItem: LoginItem
    @AppStorage(Preference.batteryInMenuBar) private var showsBattery = true

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            VStack(spacing: 0) {
                Choice(
                    title: "Open at login",
                    note: "\(AppName.current) works only while it is open.",
                    isOn: Binding { loginItem.isOn } set: { loginItem.set($0) }
                )
                Line()
                Choice(
                    title: "Paste on the phone what I copy here",
                    note: "Only text. What a password manager copies is not sent.",
                    isOn: Bindable(model).sharesClipboard
                )
                if model.sharesClipboard && !model.canReadClipboard {
                    Text("macOS does not let the app read what you copy. Allow it in System Settings → Privacy & Security.")
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                        .fixedSize(horizontal: false, vertical: true)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding([.horizontal, .bottom], 14)
                }
                Line()
                Choice(
                    title: "Battery in the menu bar",
                    note: "Shows the battery of the phone next to the icon.",
                    isOn: $showsBattery
                )
            }
            .background(Palette.card, in: .rect(cornerRadius: 12, style: .continuous))
            VStack(alignment: .leading, spacing: 4) {
                Text("The files that arrive are saved in Downloads.")
                Text("A link dropped on the icon in the menu bar opens on the phone.")
            }
            .font(.callout)
            .foregroundStyle(.secondary)
            .fixedSize(horizontal: false, vertical: true)
            .padding(.horizontal, 14)
        }
    }
}

/// Something that is on or off, with a line that says what it means.
private struct Choice: View {
    let title: LocalizedStringKey
    let note: LocalizedStringKey
    @Binding var isOn: Bool

    var body: some View {
        Toggle(isOn: $isOn) {
            VStack(alignment: .leading, spacing: 2) {
                Text(title)
                Text(note)
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .toggleStyle(.switch)
        .controlSize(.small)
        .padding(.horizontal, 14)
        .padding(.vertical, 11)
    }
}

private struct Line: View {
    var body: some View {
        Divider().padding(.leading, 14)
    }
}

private struct PhonePane: View {
    let model: BridgeModel
    @State private var confirming = false

    var body: some View {
        let snapshot = model.snapshot
        let connected = snapshot.connection == .connected
        VStack(alignment: .leading, spacing: 10) {
            if let name = snapshot.phoneName {
                HStack(spacing: 12) {
                    Image(systemName: "smartphone")
                        .font(.system(size: 17, weight: .medium))
                        .foregroundStyle(connected ? Color.white : Color.secondary)
                        .frame(width: 40, height: 40)
                        .background(connected ? Palette.control : Palette.key, in: .circle)
                        .accessibilityHidden(true)
                    VStack(alignment: .leading, spacing: 1) {
                        Text(verbatim: name).font(.headline).lineLimit(1)
                        Text(connected ? "Connected" : "Not connected")
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                    }
                    Spacer(minLength: 0)
                    if let battery = snapshot.battery {
                        BatteryView(level: battery.level, charging: battery.charging)
                    }
                }
                .card(padding: 14)
                Text("The codes, the music and the notifications are turned on in the app of the phone.")
                    .font(.callout)
                    .foregroundStyle(.secondary)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.horizontal, 14)
                HStack {
                    Spacer()
                    Button("Unpair…", role: .destructive) { confirming = true }
                }
                .padding(.top, 6)
                .alert(Text("Unpair \(name)?"), isPresented: $confirming) {
                    Button("Unpair", role: .destructive) { model.unpair() }
                    Button("Cancel", role: .cancel) {}
                } message: {
                    Text("You will have to scan a new code to connect again.")
                }
            } else if let offer = snapshot.offer {
                PairingCodeView(offer: offer, cancel: model.cancelPairing).card(padding: 16)
            } else {
                VStack(spacing: 14) {
                    VStack(spacing: 4) {
                        Text("No phone paired").font(.headline)
                        Text("Open the app on your Android phone and scan the code that appears here.")
                            .font(.callout)
                            .foregroundStyle(.secondary)
                            .multilineTextAlignment(.center)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                    Button("Show pairing code", action: model.pair)
                        .buttonStyle(.borderedProminent)
                        .controlSize(.large)
                }
                .frame(maxWidth: .infinity)
                .card(padding: 20)
            }
        }
    }
}

/// Who made the app and what it does with the data. The symbol makes itself each time this opens,
/// and again for whoever touches it.
private struct AboutPane: View {
    let shown: Int
    @State private var touches = 0

    private var version: String {
        Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? ""
    }

    private var build: String {
        Bundle.main.object(forInfoDictionaryKey: "CFBundleVersion") as? String ?? ""
    }

    var body: some View {
        VStack(spacing: 0) {
            Joining(symbolWidth: 150, showsName: true, take: shown * 1000 + touches)
                .frame(maxWidth: .infinity)
                .frame(height: 168)
                .contentShape(.rect)
                .onTapGesture { touches += 1 }
                .accessibilityElement()
                .accessibilityLabel(Text(verbatim: AppName.current))
                .accessibilityAddTraits(.isHeader)
            Text("Your phone and your Mac, connected.")
                .foregroundStyle(.secondary)
            Text("Version \(version) (\(build))")
                .font(.subheadline)
                .padding(.horizontal, 10)
                .padding(.vertical, 4)
                .background(Palette.key, in: .capsule)
                .padding(.top, 10)
            VStack(spacing: 0) {
                Fact(symbol: "wifi", text: "Everything travels straight from your phone to your Mac over your Wi-Fi network, encrypted.")
                Line()
                Fact(symbol: "icloud.slash", text: "No account, no servers, no ads and no tracking.")
                Line()
                Fact(symbol: "number", text: "From your notifications only what you turn on leaves: the codes, and what the apps you choose say.")
                Line()
                Fact(symbol: "music.note", text: "From your music, only the title and the artist.")
                Line()
                Fact(symbol: "chevron.left.forwardslash.chevron.right", text: "\(AppName.current) is free software, under the MIT License.")
            }
            .background(Palette.card, in: .rect(cornerRadius: 12, style: .continuous))
            .padding(.top, 18)
            VStack(spacing: 8) {
                Text("Developed by")
                    .font(.callout)
                    .foregroundStyle(.secondary)
                // The signature of the author, as his manual asks: its own ink, never recolored and
                // with air around. He wanted it smaller here than on the phone, under the symbol of
                // the app and not beside it. Any smaller and "SOFTWARE" would not be read.
                Image("Signature")
                    .resizable()
                    .scaledToFit()
                    .frame(width: 130)
                    .accessibilityLabel(Text(verbatim: "marvs software"))
            }
            .accessibilityElement(children: .combine)
            .padding(.top, 26)
            .padding(.bottom, 6)
        }
    }
}

private struct Fact: View {
    let symbol: String
    let text: LocalizedStringKey

    var body: some View {
        HStack(alignment: .top, spacing: 12) {
            Image(systemName: symbol)
                .foregroundStyle(Palette.accent)
                .frame(width: 20)
                .accessibilityHidden(true)
            Text(text)
                .fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: .infinity, alignment: .leading)
        }
        .font(.callout)
        .padding(.horizontal, 14)
        .padding(.vertical, 10)
    }
}
