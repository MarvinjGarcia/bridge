import AppKit
import SwiftUI

/// The symbol of the brand for the menu bar, in one ink that macOS colors. Whole when the phone is
/// there. Without it the bridge is open and the phone's side fades. While a file travels, two
/// arrows say so.
enum MenuBarIcon {
    static func image(whole: Bool, moving: Bool) -> NSImage {
        switch (whole, moving) {
        case (true, false): closed
        case (true, true): busy
        default: open
        }
    }

    private static let closed = draw(whole: true, moving: false)
    private static let busy = draw(whole: true, moving: true)
    private static let open = draw(whole: false, moving: false)

    /// The symbol is drawn from 15 to 382 of its 400, and 620 wide.
    private static let unit: CGFloat = 14 / 367
    private static let symbolWidth = (620 * unit).rounded(.up)
    private static let height: CGFloat = 16

    private static func draw(whole: Bool, moving: Bool) -> NSImage {
        let arrows = moving ? NSImage(systemSymbolName: "arrow.up.arrow.down", accessibilityDescription: nil)?
            .withSymbolConfiguration(NSImage.SymbolConfiguration(pointSize: 9, weight: .bold)) : nil
        let room = arrows.map { $0.size.width + 3 } ?? 0
        let image = NSImage(size: NSSize(width: symbolWidth + room, height: height), flipped: true) { _ in
            guard let context = NSGraphicsContext.current?.cgContext else { return false }
            context.saveGState()
            context.translateBy(x: 0, y: (height - 367 * unit) / 2 - 15 * unit)
            context.scaleBy(x: unit, y: unit)
            context.setFillColor(.black)
            context.addPath(Mark.laptop.cgPath)
            context.fillPath()
            if whole {
                context.addPath(Mark.deck.cgPath)
                context.addPath(Mark.phone.cgPath)
                context.fillPath()
            } else {
                let gap: CGFloat = 76
                context.saveGState()
                context.clip(to: CGRect(x: 0, y: 0, width: Mark.split - gap / 2, height: Mark.height))
                context.addPath(Mark.deck.cgPath)
                context.fillPath()
                context.restoreGState()
                context.setAlpha(0.45)
                context.addPath(Mark.phone.cgPath)
                context.fillPath()
                context.clip(to: CGRect(x: Mark.split + gap / 2, y: 0, width: Mark.width, height: Mark.height))
                context.addPath(Mark.deck.cgPath)
                context.fillPath()
            }
            context.restoreGState()
            if let arrows {
                let size = arrows.size
                arrows.draw(
                    in: NSRect(x: symbolWidth + 3, y: (height - size.height) / 2, width: size.width, height: size.height),
                    from: .zero, operation: .sourceOver, fraction: 1, respectFlipped: true, hints: nil
                )
            }
            return true
        }
        image.isTemplate = true
        return image
    }
}
