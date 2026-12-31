// Puts the captures of both apps together into the pictures of the README.
//
//     swift tools/readme-pictures.swift <folder with the captures> docs/images
//
// It reads, for "light" and for "dark":
//
//     readme-menu-<tone>.png      the menu of the Mac: Bridge.app/Contents/MacOS/Bridge -shots <name> -readme YES
//     home-<tone>.png             the phone, 1080 wide, from `adb exec-out screencap -p`: the first screen,
//     files-<tone>.png            and the pages of the files, the music and the notifications
//     music-<tone>.png
//     notifications-<tone>.png
//
// and writes hero-<tone>.png and phone-<tone>.png, with nothing behind them, so that they sit on
// the page of GitHub in either of its two looks. The phone around each capture is drawn here and
// is no phone in particular.

import AppKit
import ImageIO
import UniformTypeIdentifiers

let arguments = Array(CommandLine.arguments.dropFirst())
guard arguments.count == 2 else {
    FileHandle.standardError.write(Data("usage: readme-pictures.swift <captures> <output>\n".utf8))
    exit(64)
}
let source = arguments[0]
let target = arguments[1]

func load(_ name: String) -> CGImage {
    let path = "\(source)/\(name).png"
    guard let image = NSImage(contentsOfFile: path)?.cgImage(forProposedRect: nil, context: nil, hints: nil) else {
        FileHandle.standardError.write(Data("missing \(path)\n".utf8))
        exit(66)
    }
    return image
}

func grey(_ white: CGFloat, _ alpha: CGFloat = 1) -> CGColor { CGColor(gray: white, alpha: alpha) }

func colour(_ hex: UInt32) -> CGColor {
    CGColor(
        red: CGFloat((hex >> 16) & 0xFF) / 255, green: CGFloat((hex >> 8) & 0xFF) / 255,
        blue: CGFloat(hex & 0xFF) / 255, alpha: 1
    )
}

func rounded(_ rect: CGRect, _ radius: CGFloat) -> CGPath {
    CGPath(roundedRect: rect, cornerWidth: radius, cornerHeight: radius, transform: nil)
}

/// A canvas that counts from the top, like the captures do.
final class Canvas {
    let context: CGContext
    let height: CGFloat

    init(width: Int, height: Int) {
        context = CGContext(
            data: nil, width: width, height: height, bitsPerComponent: 8, bytesPerRow: 0,
            space: CGColorSpace(name: CGColorSpace.sRGB)!, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
        )!
        context.interpolationQuality = .high
        self.height = CGFloat(height)
    }

    private func turned(_ rect: CGRect) -> CGRect {
        CGRect(x: rect.minX, y: height - rect.maxY, width: rect.width, height: rect.height)
    }

    func shadow(under rect: CGRect, radius: CGFloat, blur: CGFloat, down: CGFloat, alpha: CGFloat) {
        context.saveGState()
        context.setShadow(offset: CGSize(width: 0, height: -down), blur: blur, color: grey(0, alpha))
        context.setFillColor(grey(0))
        context.addPath(rounded(turned(rect), radius))
        context.fillPath()
        context.restoreGState()
    }

    func fill(_ rect: CGRect, radius: CGFloat, _ colour: CGColor) {
        context.setFillColor(colour)
        context.addPath(rounded(turned(rect), radius))
        context.fillPath()
    }

    func line(around rect: CGRect, radius: CGFloat, width: CGFloat, _ colour: CGColor) {
        context.setStrokeColor(colour)
        context.setLineWidth(width)
        context.addPath(rounded(turned(rect).insetBy(dx: width / 2, dy: width / 2), radius - width / 2))
        context.strokePath()
    }

    func draw(_ image: CGImage, in rect: CGRect, radius: CGFloat) {
        context.saveGState()
        context.addPath(rounded(turned(rect), radius))
        context.clip()
        context.draw(image, in: turned(rect))
        context.restoreGState()
    }

    func save(_ name: String) {
        let url = URL(fileURLWithPath: "\(target)/\(name).png")
        guard let image = context.makeImage(),
              let file = CGImageDestinationCreateWithURL(url as CFURL, UTType.png.identifier as CFString, 1, nil) else { exit(73) }
        CGImageDestinationAddImage(file, image, nil)
        CGImageDestinationFinalize(file)
        print(url.path, image.width, "x", image.height)
    }
}

/// A capture of the phone inside a plain phone. Returns the space it took.
func phone(_ capture: CGImage, on canvas: Canvas, at corner: CGPoint, width: CGFloat, dark: Bool) -> CGRect {
    let screen = CGSize(width: width, height: (width * CGFloat(capture.height) / CGFloat(capture.width)).rounded())
    let edge = (width * 0.026).rounded()
    let body = CGRect(x: corner.x, y: corner.y, width: screen.width + edge * 2, height: screen.height + edge * 2)
    let radius = width * 0.118
    canvas.shadow(under: body, radius: radius, blur: 44, down: 18, alpha: dark ? 0.5 : 0.22)
    canvas.fill(body, radius: radius, dark ? colour(0x2A2D2B) : colour(0x1B1E1C))
    if dark { canvas.line(around: body, radius: radius, width: 2, grey(1, 0.12)) }
    canvas.draw(capture, in: body.insetBy(dx: edge, dy: edge), radius: radius - edge)
    return body
}

try? FileManager.default.createDirectory(atPath: target, withIntermediateDirectories: true)

for dark in [false, true] {
    let tone = dark ? "dark" : "light"
    let margin: CGFloat = 76

    // The menu of the Mac next to the first screen of the phone.
    let menu = load("readme-menu-\(tone)")
    let home = load("home-\(tone)")
    let phoneWidth: CGFloat = 540
    let phoneHeight = (phoneWidth * CGFloat(home.height) / CGFloat(home.width)).rounded() + (phoneWidth * 0.026).rounded() * 2
    let gap: CGFloat = 104
    let menuSize = CGSize(width: menu.width, height: menu.height)
    var canvas = Canvas(
        width: Int(margin * 2 + menuSize.width + gap + phoneWidth + (phoneWidth * 0.026).rounded() * 2),
        height: Int(margin * 2 + phoneHeight)
    )
    let panel = CGRect(x: margin, y: margin + ((phoneHeight - menuSize.height) / 2).rounded(), width: menuSize.width, height: menuSize.height)
    canvas.shadow(under: panel, radius: 30, blur: 48, down: 20, alpha: dark ? 0.55 : 0.24)
    canvas.draw(menu, in: panel, radius: 30)
    canvas.line(around: panel, radius: 30, width: 2, dark ? grey(1, 0.14) : grey(0, 0.10))
    _ = phone(home, on: canvas, at: CGPoint(x: panel.maxX + gap, y: margin), width: phoneWidth, dark: dark)
    canvas.save("hero-\(tone)")

    // Three pages of the phone in a row.
    let pages = ["files", "music", "notifications"].map { load("\($0)-\(tone)") }
    let each: CGFloat = 432
    let between: CGFloat = 68
    let bodyWidth = each + (each * 0.026).rounded() * 2
    let bodyHeight = (each * CGFloat(pages[0].height) / CGFloat(pages[0].width)).rounded() + (each * 0.026).rounded() * 2
    canvas = Canvas(
        width: Int(margin * 2 + bodyWidth * CGFloat(pages.count) + between * CGFloat(pages.count - 1)),
        height: Int(margin * 2 + bodyHeight)
    )
    for (place, page) in pages.enumerated() {
        _ = phone(page, on: canvas, at: CGPoint(x: margin + (bodyWidth + between) * CGFloat(place), y: margin), width: each, dark: dark)
    }
    canvas.save("phone-\(tone)")
}
