import Foundation

/// A notification of one of the apps the user chose on the phone, as the Mac shows it.
public struct PhoneNotification: Equatable, Sendable {
    /// In characters. What is longer does not fit in a notification anyway.
    static let appLimit = 64
    static let titleLimit = 200
    static let textLimit = 2_000
    /// In characters, for what is answered from here.
    public static let replyLimit = 4_000

    /// The name the phone gave it. The same name again replaces what was shown.
    public var id: String
    /// The app that posted it, as its user knows it.
    public var app: String
    /// Who writes, or what it is about.
    public var title: String?
    public var text: String?
    /// Whether the phone can answer it with a text.
    public var canReply: Bool
    /// The name of the icon of its app, which travels apart and only once. See `AppIcon`.
    public var iconName: String?
    /// The icon as a PNG, once the one with that name has arrived.
    public var icon: Data?
    /// A mark of the conversation it belongs to. An answer takes it back, so that the phone can
    /// tell whether the notification is still about the same thing.
    public var chat: String?

    public init(
        id: String, app: String, title: String? = nil, text: String? = nil,
        canReply: Bool = false, iconName: String? = nil, icon: Data? = nil, chat: String? = nil
    ) {
        self.id = id
        self.app = app
        self.title = title
        self.text = text
        self.canReply = canReply
        self.iconName = iconName
        self.icon = icon
        self.chat = chat
    }

    /// The texts come from the other device, so they are cut and cleaned before showing them.
    /// A notification that says nothing is of no use to anyone.
    var tidied: PhoneNotification? {
        guard Self.isName(id) else { return nil }
        var notification = self
        notification.app = Self.line(app, limit: Self.appLimit) ?? "Android"
        notification.title = Self.line(title, limit: Self.titleLimit)
        notification.text = Self.tidy(text, limit: Self.textLimit, keeping: .newlines)
        notification.iconName = iconName.flatMap { Self.isName($0) ? $0 : nil }
        notification.chat = chat.flatMap { Self.isName($0) ? $0 : nil }
        // The picture is put by the server, from the icon that came with that name.
        notification.icon = nil
        return notification.title == nil && notification.text == nil ? nil : notification
    }

    /// The names end up in the identifiers of the notifications of macOS, so they are plain.
    static func isName(_ id: String) -> Bool {
        (1...64).contains(id.utf8.count) && id.utf8.allSatisfy { byte in
            switch byte {
            case UInt8(ascii: "0")...UInt8(ascii: "9"), UInt8(ascii: "a")...UInt8(ascii: "z"),
                 UInt8(ascii: "A")...UInt8(ascii: "Z"), UInt8(ascii: "-"), UInt8(ascii: "_"): true
            default: false
            }
        }
    }

    /// What is answered from here, ready to travel. Nil if there is nothing to say.
    static func reply(_ text: String) -> String? {
        tidy(text, limit: replyLimit, keeping: .newlines)
    }

    /// A text that has to fit in one line.
    private static func line(_ text: String?, limit: Int) -> String? {
        tidy(text?.replacing(#/\s+/#, with: " "), limit: limit, keeping: [])
    }

    private static func tidy(_ text: String?, limit: Int, keeping: CharacterSet) -> String? {
        guard let text else { return nil }
        let clean = String(text.unicodeScalars.filter { !CharacterSet.controlCharacters.contains($0) || keeping.contains($0) })
            .trimmingCharacters(in: .whitespacesAndNewlines)
        return clean.isEmpty ? nil : String(clean.prefix(limit))
    }
}

/// The icon of an app of the phone: a small PNG and the name the phone gave it, which changes when
/// the picture does.
struct AppIcon: Equatable, Sendable {
    /// In bytes. An icon of the size a notification shows takes a fifth of this.
    static let limit = 65_536
    private static let png: [UInt8] = [0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A]

    let id: String
    let png: Data

    /// Nothing that is not a PNG gets to the part that shows it.
    init?(id: String, png: Data) {
        guard PhoneNotification.isName(id), png.count <= Self.limit, png.starts(with: Self.png) else { return nil }
        self.id = id
        self.png = png
    }
}

/// The icons of one session. A phone has many apps, but few of them notify.
struct AppIcons {
    static let limit = 48
    private var icons: [String: Data] = [:]
    private var order: [String] = []

    subscript(id: String) -> Data? { icons[id] }

    /// When there is no room, the oldest one leaves.
    mutating func keep(_ icon: AppIcon) {
        if icons.updateValue(icon.png, forKey: icon.id) != nil { return }
        order.append(icon.id)
        if order.count > Self.limit { icons[order.removeFirst()] = nil }
    }
}

/// Which notifications of the phone the Mac has to take away.
public enum Withdrawal: Equatable, Sendable {
    /// The ones with these names.
    case these([String])
    /// All of them, except the ones with these names, which are still on the phone.
    case allBut([String])

    /// More names than this at once is not a list of notifications.
    static let limit = 500
}
