import SwiftUI

/// The symbol making itself, as when the app of the phone opens: a laptop and a phone, apart. They
/// come together, the corners that face each other open and the bridge rises between them, which
/// leaves the symbol. Then, if asked, the name appears under it.
///
/// It fills the room it is given and ends with the symbol `symbolWidth` wide in the middle. Change
/// `take` to see it again. With the motion of macOS reduced, the symbol is simply there.
struct Joining: View {
    var symbolWidth: CGFloat
    var showsName = false
    var take = 0
    /// A fixed moment of it, in thousandths of a second, for a picture.
    var moment: Double?

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var start = Date.now
    @State private var built = false

    var body: some View {
        let still = built || reduceMotion || moment != nil
        TimelineView(.animation(paused: still)) { clock in
            // While it moves, each picture is of the moment the clock gives: the drawing has to use
            // it, or it is not made again and only the first picture and the last one are seen.
            // Once it stops, the clock keeps its last moment, so what is drawn is how things are now.
            let now = still ? Date.now : clock.date
            Canvas { context, size in
                let passed = moment ?? now.timeIntervalSince(start) * 1000 - Beat.still
                draw(in: context, size: size, time: reduceMotion ? Beat.built : min(max(passed, 0), Beat.built))
            }
        }
        .accessibilityHidden(true)
        .task(id: take) {
            start = .now
            built = false
            try? await Task.sleep(for: .milliseconds(Int(Beat.still + Beat.built) + 120))
            built = true
        }
    }

    private func draw(in context: GraphicsContext, size: CGSize, time: Double) {
        let ink = Palette.markInk
        let accent = Palette.markAccent
        // While the two come together the picture comes closer.
        let unit = symbolWidth / Mark.width / Self.closer
            * Motion.mix(1, Self.closer, ease(Motion.part(time, 0, Beat.risen)))
        let middle = CGPoint(x: size.width / 2, y: size.height / 2 - (showsName ? symbolWidth * 0.12 : 0))

        var symbol = context
        symbol.translateBy(x: middle.x - Self.middle.x * unit, y: middle.y - Self.middle.y * unit)
        symbol.scaleBy(x: unit, y: unit)
        // Where the two sides meet, a wave goes out and fades.
        if time > Beat.touch, time < Beat.built {
            let wave = 1 - pow(1 - Motion.part(time, Beat.touch, Beat.built), 2)
            var ring = symbol
            ring.opacity = (1 - wave) * 0.6
            let radius = 30 + wave * 190
            let circle = Path(ellipseIn: CGRect(x: Mark.apex.x - radius, y: Mark.apex.y - radius, width: radius * 2, height: radius * 2))
            ring.stroke(circle, with: .color(accent), lineWidth: 4 + (1 - wave) * 8)
        }
        if time < Beat.risen {
            drawJoining(in: symbol, time: time, ink: ink, accent: accent)
        } else {
            symbol.drawSymbol(ink: ink, accent: accent)
        }

        guard showsName, time > Beat.word else { return }
        let shown = ease(Motion.part(time, Beat.word, Beat.built))
        let height = symbolWidth * 0.187
        let word = height / Mark.wordHeight
        var name = context
        name.opacity = shown
        name.translateBy(
            x: middle.x - Mark.wordWidth * word / 2,
            y: middle.y + symbolWidth * 0.385 + (1 - shown) * 8
        )
        name.scaleBy(x: word, y: word)
        name.fill(Mark.word, with: .color(Palette.wordInk))
    }

    /// The symbol while it is being made, in its box of 640 by 400. It is drawn with whole pieces of
    /// one thickness that shorten or grow, never by bending one outline into another, so every
    /// picture in between is clean. The last one is exactly the symbol of the brand.
    private func drawJoining(in context: GraphicsContext, time: Double, ink: Color, accent: Color) {
        let apart = Self.apart * (1 - Self.glide.value(at: Motion.part(time, 0, Beat.together)))
        let open = ease(Motion.part(time, Beat.laptopFrom, Beat.laptopTo))
        let letGo = ease(Motion.part(time, Beat.phoneFrom, Beat.phoneTo))
        let reach = 476 - (476 - Mark.split) * ease(Motion.part(time, Beat.reachFrom, Beat.reachTo))
        let deck = time > Beat.rise ? Self.arch(Self.spring.value(at: Motion.part(time, Beat.rise, Beat.risen))) : nil

        var mac = context
        mac.translateBy(x: -apart, y: 0)
        // What stays of the laptop as it is: its left side, its top and the start of its bottom.
        var kept = mac
        kept.clip(to: Path(CGRect(x: -Self.apart, y: 0, width: 360 + Self.apart, height: Mark.height)))
        kept.fill(Mark.laptop, with: .color(ink))
        // Its right side goes up like a curtain, and the corner above it ends square.
        let wallEnd = 332 - 223 * open
        let square = Motion.part(open, 0.5, 1)
        let round = 17 * (1 - square)
        var corner = Path()
        corner.move(to: CGPoint(x: 340, y: 75))
        corner.addLine(to: CGPoint(x: Motion.mix(375, 426, square), y: 75))
        corner.addCurve(
            to: CGPoint(x: 426, y: 109 + round),
            control1: CGPoint(x: Motion.mix(403.17, 426, square), y: 75),
            control2: CGPoint(x: 426, y: Motion.mix(97.83, 92, square))
        )
        corner.addLine(to: CGPoint(x: 426, y: wallEnd))
        corner.addLine(to: CGPoint(x: 392, y: wallEnd))
        corner.addLine(to: CGPoint(x: 392, y: 109 + round))
        corner.addCurve(
            to: CGPoint(x: 392 - round, y: 109),
            control1: CGPoint(x: 392, y: 109 + round * 0.4477),
            control2: CGPoint(x: 392 - round * 0.4477, y: 109)
        )
        corner.addLine(to: CGPoint(x: 340, y: 109))
        corner.closeSubpath()
        mac.fill(corner, with: .color(ink))
        // And its bottom shortens to where the bridge will pass.
        let bottomEnd = 426 - 217 * open
        if bottomEnd > 209 {
            mac.fill(Path(CGRect(x: 150, y: 298, width: bottomEnd - 150, height: 34)), with: .color(ink))
        }
        if deck == nil {
            mac.fill(Path(roundedRect: CGRect(x: 0, y: 346, width: 442, height: 36), cornerRadius: 18), with: .color(ink))
        }

        var far = context
        far.translateBy(x: apart, y: 0)
        if let deck {
            // The phone's half first and the Mac's over it, so the ground never shows between them.
            var right = far
            right.clip(to: Path(CGRect(x: reach - 2, y: 0, width: Mark.width, height: Mark.height)))
            right.fill(deck, with: .color(accent))
            var left = mac
            left.clip(to: Path(CGRect(x: -Self.apart, y: 0, width: reach + Self.apart, height: Mark.height)))
            left.fill(deck, with: .color(ink))
        } else {
            // The phone's side of the bridge goes over the base of the laptop, up to the middle.
            far.fill(Path(CGRect(x: reach, y: 346, width: 480 - reach, height: 36)), with: .color(accent))
        }
        far.fill(Mark.phone, with: .color(accent))
        // The corner it lets go of: the wall parts from it, and what is left sinks into the bottom.
        if letGo < 1 {
            far.stroke(Self.wall.trimmedPath(from: letGo, to: 1), with: .color(accent), lineWidth: 36)
        }
    }

    /// The deck of the bridge, flat with `rise` at zero and as in the symbol at one. Only the
    /// heights change, so it rises in one piece.
    private static func arch(_ rise: Double) -> Path {
        func top(_ y: Double) -> Double { 346 - rise * (346 - y) }
        func under(_ y: Double) -> Double { 382 - rise * (382 - y) }
        var path = Path()
        path.move(to: CGPoint(x: 18, y: 346))
        path.addLine(to: CGPoint(x: 210, y: 346))
        path.addCurve(to: CGPoint(x: 280, y: top(300)), control1: CGPoint(x: 237, y: top(346)), control2: CGPoint(x: 253, y: top(316)))
        path.addCurve(to: CGPoint(x: 414, y: top(300)), control1: CGPoint(x: 323, y: top(274)), control2: CGPoint(x: 373, y: top(275)))
        path.addCurve(to: CGPoint(x: 479, y: 346), control1: CGPoint(x: 442, y: top(317)), control2: CGPoint(x: 454, y: top(346)))
        path.addLine(to: CGPoint(x: 574, y: 346))
        path.addLine(to: CGPoint(x: 574, y: 382))
        path.addLine(to: CGPoint(x: 456, y: 382))
        path.addCurve(to: CGPoint(x: 352, y: under(318)), control1: CGPoint(x: 436, y: under(343)), control2: CGPoint(x: 397, y: under(318)))
        path.addCurve(to: CGPoint(x: 248, y: 382), control1: CGPoint(x: 307, y: under(318)), control2: CGPoint(x: 268, y: under(343)))
        path.addLine(to: CGPoint(x: 18, y: 382))
        path.addCurve(to: CGPoint(x: 0, y: 364), control1: CGPoint(x: 8.059, y: 382), control2: CGPoint(x: 0, y: 373.941))
        path.addCurve(to: CGPoint(x: 18, y: 346), control1: CGPoint(x: 0, y: 354.059), control2: CGPoint(x: 8.059, y: 346))
        path.closeSubpath()
        return path
    }

    private func ease(_ amount: Double) -> Double { Motion.smooth.value(at: amount) }

    /// While the two come together the picture comes closer, and the symbol ends this much bigger.
    private static let closer = 1.14
    /// The middle of what is drawn of the symbol, in its own units.
    private static let middle = CGPoint(x: 310, y: 198.5)
    /// How far from its place each device starts, in the units of the symbol.
    private static let apart: CGFloat = 100
    /// They leave slowly and arrive more slowly still.
    private static let glide = UnitCurve.bezier(startControlPoint: UnitPoint(x: 0.35, y: 0), endControlPoint: UnitPoint(x: 0.1, y: 1))
    /// Goes a little past and comes back, like something with weight.
    private static let spring = UnitCurve.bezier(startControlPoint: UnitPoint(x: 0.3, y: 1.45), endControlPoint: UnitPoint(x: 0.56, y: 1))
    /// The middle of the phone's wall from above its end, around its corner and into its bottom.
    private static let wall = Path(drawing: "M 428 270 V 333 C 428 350.12 441.88 364 459 364 H 480")

    /// When each thing happens, in thousandths of a second since the two devices start to move.
    /// They are the times of the phone, so both apps open in the same way.
    private enum Beat {
        /// The two stay apart a moment before anything moves.
        static let still = 260.0
        /// The two devices are in their place.
        static let together = 460.0
        /// The laptop lets go of its right side and of the end of its bottom.
        static let laptopFrom = 170.0
        static let laptopTo = 460.0
        /// The phone lets go of the corner that faces the laptop.
        static let phoneFrom = 250.0
        static let phoneTo = 520.0
        /// The phone's side of the bridge reaches along the ground for the middle.
        static let reachFrom = 300.0
        static let reachTo = 640.0
        /// The bridge rises.
        static let rise = 480.0
        static let risen = 940.0
        /// The two sides have met at the top.
        static let touch = 665.0
        static let word = 880.0
        static let built = 1280.0
    }
}
