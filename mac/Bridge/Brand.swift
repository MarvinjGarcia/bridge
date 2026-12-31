import AppKit
import SwiftUI

/// The colors of the app. Almost all of them are the Mac's: what is behind is the material of the
/// menu or of the window, the words are the colors of the system, and the pieces are a shade of
/// whatever is behind them. So the app looks like the Mac it is on, in any version and with any
/// wallpaper. The brand adds two things: the two colors of the symbol and the green of what is on.
enum Palette {
    /// A piece that stands out a little from what is behind, whatever that is.
    static let card = Color.primary.opacity(0.055)
    /// What can be pressed.
    static let key = Color.primary.opacity(0.07)
    static let keyHover = Color.primary.opacity(0.11)
    static let keyPressed = Color.primary.opacity(0.16)

    /// The Mac's side of the symbol, and the phone's.
    static let markInk = pair(0x1B1E1C, 0xC9CFCD)
    static let markAccent = pair(0x24543D, 0x91A995)
    /// The name, as the logo writes it.
    static let wordInk = pair(0x1B1E1C, 0xECEFED)

    /// Small marks in the green of the brand.
    static let accent = markAccent
    /// The green of the switches and of the button that matters. White words are read on it in
    /// light and in dark. It is the same as `AccentColor` in the catalog.
    static let control = pair(0x24543D, 0x2F6E50)

    static let danger = Color(nsColor: .systemRed)
    static let warning = Color(nsColor: .systemOrange)

    private static func pair(_ light: UInt32, _ dark: UInt32) -> Color {
        Color(nsColor: NSColor(name: nil) { appearance in
            let isDark = appearance.bestMatch(from: [.aqua, .darkAqua]) == .darkAqua
            return NSColor(hex: isDark ? dark : light)
        })
    }
}

private extension NSColor {
    convenience init(hex: UInt32) {
        self.init(
            srgbRed: CGFloat((hex >> 16) & 0xFF) / 255,
            green: CGFloat((hex >> 8) & 0xFF) / 255,
            blue: CGFloat(hex & 0xFF) / 255,
            alpha: 1
        )
    }
}

/// The same curves everywhere, so the whole app moves in one way. They are the ones of the phone.
enum Motion {
    /// Starts with decision and lands softly. For what moves across the picture.
    static let emphasized = UnitCurve.bezier(startControlPoint: UnitPoint(x: 0.2, y: 0), endControlPoint: UnitPoint(x: 0, y: 1))
    /// For what arrives.
    static let arrive = UnitCurve.bezier(startControlPoint: UnitPoint(x: 0.05, y: 0.7), endControlPoint: UnitPoint(x: 0.1, y: 1))
    /// Slow at both ends.
    static let smooth = UnitCurve.bezier(startControlPoint: UnitPoint(x: 0.4, y: 0), endControlPoint: UnitPoint(x: 0.2, y: 1))

    static let quick = 0.18
    static let calm = 0.36
    static let slow = 0.56

    /// How far along something is that goes from `from` to `to`, between zero and one.
    static func part(_ time: Double, _ from: Double, _ to: Double) -> Double {
        min(max((time - from) / (to - from), 0), 1)
    }

    static func mix(_ from: Double, _ to: Double, _ amount: Double) -> Double {
        from + (to - from) * amount
    }
}

extension Animation {
    static let bridgeQuick = Animation.timingCurve(0.2, 0, 0, 1, duration: Motion.quick)
    static let bridgeCalm = Animation.timingCurve(0.2, 0, 0, 1, duration: Motion.calm)
}

/// A piece of the menu or of a window: the music, a file on its way, a group of choices.
struct Card: ViewModifier {
    var padding: CGFloat = 12

    func body(content: Content) -> some View {
        content
            .padding(padding)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(Palette.card, in: .rect(cornerRadius: 12, style: .continuous))
    }
}

extension View {
    func card(padding: CGFloat = 12) -> some View { modifier(Card(padding: padding)) }
}
