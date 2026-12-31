import SwiftUI

extension GraphicsContext {
    /// Draws the symbol in its box of 640 by 400. With a `gap` the bridge is open in the middle and
    /// the phone's side fades, which is how the app says that the phone is not there.
    func drawSymbol(ink: Color, accent: Color, gap: CGFloat = 0, phone: Double = 1) {
        fill(Mark.laptop, with: .color(ink))
        var far = self
        far.opacity = phone
        far.fill(Mark.phone, with: .color(accent))
        var near = self
        near.clip(to: Path(CGRect(x: 0, y: 0, width: Mark.split - gap / 2, height: Mark.height)))
        if gap > 0 {
            far.clip(to: Path(CGRect(x: Mark.split + gap / 2, y: 0, width: Mark.width, height: Mark.height)))
        }
        // Closed, the Mac's half goes over the other one, so the ground never shows between the two.
        far.fill(Mark.deck, with: .color(accent))
        near.fill(Mark.deck, with: .color(ink))
    }
}

/// The symbol alone, still. Give it a width.
struct Symbol: View {
    var body: some View {
        Canvas { context, size in
            var context = context
            let unit = size.width / Mark.width
            context.scaleBy(x: unit, y: unit)
            context.drawSymbol(ink: Palette.markInk, accent: Palette.markAccent)
        }
        .aspectRatio(Mark.width / Mark.height, contentMode: .fit)
        .accessibilityHidden(true)
    }
}

/// Only the word "bridge", as the logo writes it. Give it a height.
struct Wordmark: View {
    var body: some View {
        Canvas { context, size in
            var context = context
            let unit = size.height / Mark.wordHeight
            context.scaleBy(x: unit, y: unit)
            context.fill(Mark.word, with: .color(Palette.wordInk))
        }
        .aspectRatio(Mark.wordWidth / Mark.wordHeight, contentMode: .fit)
        .accessibilityLabel(Text(verbatim: AppName.current))
        .accessibilityAddTraits(.isHeader)
    }
}

/// Which way something travels over the bridge.
enum Traffic {
    case toPhone
    case toMac
}

/// The symbol, alive. While the Mac looks for the phone, the bridge is open and its halves reach
/// for each other. When they connect it closes, and a wave leaves the place where they meet. While
/// a file travels, pieces cross it in its direction, and while the phone rings, the phone shows it.
///
/// It fills the room it is given and draws the symbol `symbolWidth` wide, `top` below its upper
/// edge, so that the wave can spread behind what is around.
struct LivingBridge: View {
    let connected: Bool
    let searching: Bool
    let stream: Traffic?
    let ringing: Bool
    /// Somebody is looking. Without that nothing is drawn again.
    let watched: Bool
    let symbolWidth: CGFloat
    let top: CGFloat

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var turn: Turn
    @State private var settled = true
    @State private var streamSince = Date.now

    /// How the bridge was when the phone last came or went.
    private struct Turn {
        var at = Date.distantPast
        var gap: CGFloat
        var phone: Double
        /// It was seen to happen, so it deserves its wave.
        var seen = false
    }

    init(
        connected: Bool, searching: Bool, stream: Traffic?, ringing: Bool, watched: Bool,
        symbolWidth: CGFloat, top: CGFloat
    ) {
        self.connected = connected
        self.searching = searching
        self.stream = stream
        self.ringing = ringing
        self.watched = watched
        self.symbolWidth = symbolWidth
        self.top = top
        _turn = State(initialValue: Turn(gap: connected ? 0 : Self.open, phone: connected ? 1 : Self.dim))
    }

    /// How far apart the two halves are while the phone is not there, and how near they come.
    private static let open: CGFloat = 136
    private static let near: CGFloat = 96
    private static let dim = 0.36
    private static let closing = 0.62
    private static let wave = 0.9
    private static let reach = 1.25
    /// A piece of a file takes this long to cross, and the next one leaves this much later.
    private static let crossing = 1.15
    private static let every = 0.54

    private var still: Bool {
        reduceMotion || !watched || (settled && (connected || !searching) && stream == nil && !ringing)
    }

    var body: some View {
        TimelineView(.animation(paused: still)) { clock in
            // While it moves, each picture is of the moment the clock gives: the drawing has to use
            // it, or it is not made again. Once it stops, the clock keeps its last moment, so what
            // is drawn is how things are now and a still picture is never an old one.
            let now = still ? Date.now : clock.date
            Canvas { context, size in
                var context = context
                let unit = symbolWidth / Mark.width
                context.translateBy(x: (size.width - symbolWidth) / 2, y: top)
                context.scaleBy(x: unit, y: unit)
                draw(in: context, at: now)
            }
        }
        .accessibilityHidden(true)
        .onChange(of: connected) { old, _ in
            let now = Date.now
            turn = Turn(at: now, gap: gap(at: now, connected: old), phone: phone(at: now, connected: old), seen: watched)
        }
        .onChange(of: stream) { streamSince = .now }
        .task(id: connected) {
            settled = false
            try? await Task.sleep(for: .seconds(Self.closing + Self.wave + 0.2))
            settled = true
        }
    }

    private func draw(in context: GraphicsContext, at now: Date) {
        let gap = gap(at: now, connected: connected)
        let time = now.timeIntervalSince(turn.at)

        if connected, turn.seen, !reduceMotion, time > Self.closing, time < Self.closing + Self.wave {
            let wave = Motion.arrive.value(at: Motion.part(time, Self.closing, Self.closing + Self.wave))
            var ring = context
            ring.opacity = (1 - wave) * 0.6
            let radius = 28 + wave * 250
            let circle = Path(ellipseIn: CGRect(x: Mark.apex.x - radius, y: Mark.apex.y - radius, width: radius * 2, height: radius * 2))
            ring.stroke(circle, with: .color(Palette.markAccent), lineWidth: 3 + (1 - wave) * 7)
        }

        if ringing, !reduceMotion {
            let beat = (now.timeIntervalSinceReferenceDate / 1.1).truncatingRemainder(dividingBy: 1)
            let value = Motion.arrive.value(at: beat)
            var halo = context
            halo.opacity = (1 - value) * 0.42
            halo.stroke(Mark.phone, with: .color(Palette.markAccent), style: StrokeStyle(lineWidth: 10 + value * 44, lineJoin: .round))
        }

        context.drawSymbol(ink: Palette.markInk, accent: Palette.markAccent, gap: gap, phone: phone(at: now, connected: connected))

        guard let stream, connected, gap == 0, !reduceMotion else { return }
        let since = now.timeIntervalSince(streamSince)
        var index = Int(since / Self.every)
        while index >= 0 {
            let age = since - Double(index) * Self.every
            if age > Self.crossing { break }
            let progress = Motion.emphasized.value(at: age / Self.crossing)
            let at = (stream == .toMac ? 1 - progress : progress) * Road.length
            let piece = Mark.road.trimmedPath(from: max(0, at - 17) / Road.length, to: min(Road.length, at + 17) / Road.length)
            // Each piece is a gap in the bridge that travels along it. It is cut out, not painted,
            // because what is behind the symbol is the material of the menu and has no color.
            var cut = context
            cut.blendMode = .destinationOut
            cut.opacity = min(1, progress / 0.1, (1 - progress) / 0.1)
            cut.stroke(piece, with: .color(.black), style: StrokeStyle(lineWidth: 13, lineCap: .round))
            index -= 1
        }
    }

    private func gap(at now: Date, connected: Bool) -> CGFloat {
        if reduceMotion { return connected ? 0 : Self.open }
        let time = now.timeIntervalSince(turn.at)
        if connected {
            return turn.gap * (1 - Motion.emphasized.value(at: Motion.part(time, 0, Self.closing)))
        }
        guard searching, time > Motion.calm else {
            return Motion.mix(turn.gap, Self.open, Motion.emphasized.value(at: Motion.part(time, 0, Motion.calm)))
        }
        // The halves come near and part again, without ever touching.
        let phase = ((time - Motion.calm) / Self.reach).truncatingRemainder(dividingBy: 2)
        return Motion.mix(Self.open, Self.near, Motion.smooth.value(at: phase < 1 ? phase : 2 - phase))
    }

    private func phone(at now: Date, connected: Bool) -> Double {
        if reduceMotion { return connected ? 1 : Self.dim }
        let amount = Motion.part(now.timeIntervalSince(turn.at), 0, Motion.calm)
        return Motion.mix(turn.phone, connected ? 1 : Self.dim, amount)
    }
}

/// The middle of the deck, measured once.
private enum Road {
    static let length: CGFloat = {
        var length: CGFloat = 0
        var last = Mark.road.trimmedPath(from: 0, to: 0.0001).currentPoint ?? .zero
        for step in 1...240 {
            guard let point = Mark.road.trimmedPath(from: 0, to: CGFloat(step) / 240).currentPoint else { continue }
            length += hypot(point.x - last.x, point.y - last.y)
            last = point
        }
        return length
    }()
}
