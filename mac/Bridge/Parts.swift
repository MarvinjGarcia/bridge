import AppKit
import SwiftUI

/// One of the large keys of the menu. It is a shade of what is behind it, darker while the pointer
/// is over it, and it gives way a little when pressed.
struct KeyStyle: ButtonStyle {
    enum Tone {
        case plain
        /// For the key that stops something that is making noise.
        case danger
    }

    var tone = Tone.plain
    var corner: CGFloat = 12

    func makeBody(configuration: Configuration) -> some View {
        Face(configuration: configuration, tone: tone, corner: corner)
    }

    private struct Face: View {
        let configuration: Configuration
        let tone: Tone
        let corner: CGFloat
        @State private var hovering = false
        @Environment(\.isEnabled) private var isEnabled

        private var fill: Color {
            switch tone {
            case .plain: configuration.isPressed ? Palette.keyPressed : hovering ? Palette.keyHover : Palette.key
            // A shade of red, not a red block: it is the largest thing in the menu.
            case .danger: Palette.danger.opacity(configuration.isPressed ? 0.3 : hovering ? 0.24 : 0.17)
            }
        }

        var body: some View {
            configuration.label
                .foregroundStyle(tone == .danger ? Palette.danger : Color.primary)
                .background(fill, in: .rect(cornerRadius: corner, style: .continuous))
                .contentShape(.rect(cornerRadius: corner, style: .continuous))
                .scaleEffect(configuration.isPressed ? 0.98 : 1)
                .opacity(isEnabled ? 1 : 0.5)
                .onHover { hovering = $0 }
                .animation(.bridgeQuick, value: configuration.isPressed)
                .animation(.bridgeQuick, value: hovering)
        }
    }
}

/// A small key with only a drawing, like the ones of the music.
struct IconKeyStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        Face(configuration: configuration)
    }

    private struct Face: View {
        let configuration: Configuration
        @State private var hovering = false
        @Environment(\.isEnabled) private var isEnabled

        var body: some View {
            configuration.label
                .frame(width: 26, height: 26)
                .background(
                    configuration.isPressed ? Palette.keyPressed : hovering ? Palette.key : .clear,
                    in: .rect(cornerRadius: 7)
                )
                .contentShape(.rect(cornerRadius: 7))
                .opacity(isEnabled ? 1 : 0.35)
                .onHover { hovering = $0 }
                .animation(.bridgeQuick, value: hovering)
        }
    }
}

/// Words that can be pressed, at the foot of the menu.
struct QuietStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        Face(configuration: configuration)
    }

    private struct Face: View {
        let configuration: Configuration
        @State private var hovering = false

        var body: some View {
            configuration.label
                .font(.callout)
                .foregroundStyle(hovering || configuration.isPressed ? .primary : .secondary)
                .padding(.horizontal, 6)
                .padding(.vertical, 4)
                .background(configuration.isPressed ? Palette.key : .clear, in: .rect(cornerRadius: 6))
                .contentShape(.rect(cornerRadius: 6))
                .onHover { hovering = $0 }
                .animation(.bridgeQuick, value: hovering)
        }
    }
}

/// Something the user has to know or to do, said once and in its place.
struct Notice: View {
    let symbol: String
    var color = Palette.warning
    let text: Text
    var detail: String?

    var body: some View {
        HStack(alignment: .top, spacing: 10) {
            Image(systemName: symbol)
                .foregroundStyle(color)
                .frame(width: 18)
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 2) {
                text
                if let detail {
                    Text(verbatim: detail).foregroundStyle(.secondary)
                }
            }
            .font(.callout)
            .fixedSize(horizontal: false, vertical: true)
        }
        .card(padding: 10)
    }
}

/// Finds the window a view is in.
struct WindowReader: NSViewRepresentable {
    let found: (NSWindow?) -> Void

    func makeNSView(context: Context) -> NSView { Probe(found: found) }
    func updateNSView(_ view: NSView, context: Context) {}

    private final class Probe: NSView {
        let found: (NSWindow?) -> Void

        init(found: @escaping (NSWindow?) -> Void) {
            self.found = found
            super.init(frame: .zero)
        }

        @available(*, unavailable)
        required init?(coder: NSCoder) { fatalError("Not used") }

        override func viewDidMoveToWindow() {
            super.viewDidMoveToWindow()
            let window = window
            // Later, because this can arrive while SwiftUI is still putting the views in place.
            Task { found(window) }
        }
    }
}

/// How the battery of the phone is, in a number and a drawing.
struct BatteryView: View {
    let level: Int
    let charging: Bool

    private var symbol: String {
        if charging { return "battery.100percent.bolt" }
        return switch level {
        case ..<13: "battery.0percent"
        case ..<38: "battery.25percent"
        case ..<63: "battery.50percent"
        case ..<88: "battery.75percent"
        default: "battery.100percent"
        }
    }

    var body: some View {
        HStack(spacing: 5) {
            Text(verbatim: "\(level)%").monospacedDigit().fontWeight(.medium)
            Image(systemName: symbol)
                .foregroundStyle(charging ? Palette.accent : level <= 15 ? Palette.danger : Color.primary)
        }
        .font(.system(size: 14))
        .accessibilityElement()
        .accessibilityLabel(charging ? "Battery, charging" : "Battery")
        .accessibilityValue(Text(verbatim: "\(level)%"))
    }
}
