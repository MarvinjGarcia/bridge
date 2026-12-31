import BridgeKit
import Foundation

// The Mac side without a window, to test the Android app from a terminal.
//
//     swift run bridge-dev <folder> [port] [name]
//
// The name is the one the phone shows for this Mac; without it, "bridge-dev".
//
// It prints a line for every change and reads: pair, ring, stop, check, unpair, send <file>, cancel,
// copy <text>, secret <text>, play, pause, next, previous, knock, sleep, wake, reply <id> <text>,
// reply-old <id> <text> (as someone who answers what the notification said before it changed), quit.
// What arrives is saved in <folder>/downloads. It prints what arrives, so it is for test devices only.

let arguments = CommandLine.arguments.dropFirst()
guard let folder = arguments.first, let port = UInt16(arguments.dropFirst().first ?? "0") else {
    FileHandle.standardError.write(Data("usage: bridge-dev <folder> [port] [name]\n".utf8))
    exit(64)
}

/// The marks of the conversations of the notifications, in the order they came, by their name.
final class Chats: @unchecked Sendable {
    private let lock = NSLock()
    private var marks: [String: [String?]] = [:]

    func saw(_ chat: String?, in id: String) {
        lock.withLock { if marks[id]?.last != .some(chat) { marks[id, default: []].append(chat) } }
    }

    func last(of id: String) -> String? { lock.withLock { marks[id]?.last ?? nil } }

    func previous(of id: String) -> String? { lock.withLock { marks[id]?.dropLast().last ?? nil } }
}

let chats = Chats()
setlinebuf(stdout)
let server = BridgeServer(
    name: arguments.dropFirst(2).first ?? "bridge-dev",
    store: BridgeStore(folder: URL(filePath: folder)),
    downloads: URL(filePath: folder).appending(path: "downloads"),
    port: port,
    desk: Desk(
        copy: { print("clip sensitive=\($0.sensitive) \($0.text)") },
        copyImage: {
            print("image \($0.count) \($0.starts(with: [0xFF]) ? "jpeg" : "png")")
            return true
        },
        showCode: { print("code \($0)") },
        // From a terminal there is no Bluetooth. BRIDGE_PROBLEM is what it answers.
        announce: {
            print("announce \($0?.uuidString ?? "nothing")")
            return ProcessInfo.processInfo.environment["BRIDGE_PROBLEM"]
        },
        // BRIDGE_LOCKED is a Mac with nobody in front of it.
        open: {
            let locked = ProcessInfo.processInfo.environment["BRIDGE_LOCKED"] != nil
            print("\(locked ? "kept" : "open") \($0.absoluteString)")
            return locked ? .kept : .opened
        },
        notify: {
            chats.saw($0.chat, in: $0.id)
            let icon = $0.icon.map { " icon=\($0.count)" } ?? ""
            let chat = $0.chat.map { " chat=\($0)" } ?? ""
            print("notification \($0.id) app=\"\($0.app)\" reply=\($0.canReply)\(icon)\(chat) \"\($0.title ?? "")\" — \"\($0.text ?? "")\"")
        },
        withdraw: {
            switch $0 {
            case .these(let ids): print("gone \(ids.joined(separator: " "))")
            case .allBut(let ids): print("left \(ids.count) \(ids.joined(separator: " "))")
            }
        }
    )
)

// Reading a command blocks the main thread, so the changes are printed from another one.
Task.detached {
    var music: Music?
    for await snapshot in server.snapshots {
        var line = "state connection=\(snapshot.connection) ring=\(snapshot.ring)"
        if let name = snapshot.phoneName { line += " phone=\"\(name)\"" }
        if let battery = snapshot.battery { line += " battery=\(battery.level) charging=\(battery.charging)" }
        if let problem = snapshot.problem { line += " problem=\(problem)" }
        print(line)
        for transfer in snapshot.transfers {
            let size = transfer.bytes.map(String.init) ?? "?"
            print("transfer \(transfer.direction) \(transfer.state) \(transfer.moved)/\(size) \(transfer.name)")
        }
        if let offer = snapshot.offer { print("offer \(offer.url.absoluteString)") }
        if snapshot.music != music {
            music = snapshot.music
            if let music {
                var keys = "playing=\(music.playing) next=\(music.canSkipNext) previous=\(music.canSkipPrevious)"
                if let cover = music.cover { keys += " cover=\(cover.count)" }
                print("music \(keys) \"\(music.title ?? "")\" — \"\(music.artist ?? "")\"")
            } else {
                print("music nothing")
            }
        }
    }
}

await server.start()
while let command = readLine() {
    switch command {
    case "pair":
        // Right after starting there is no port yet.
        while await server.offerPairing() == nil { try? await Task.sleep(for: .milliseconds(50)) }
    case "ring": Task.detached { await server.ring() }
    case "stop": await server.stopRinging()
    case "check": Task.detached { await server.checkConnection(quickly: true) }
    case "knock": await server.knock()
    case "sleep": await server.sleep()
    case "wake": await server.woke()
    case "unpair": await server.unpair()
    case "cancel": await server.cancelEverything()
    case "quit": exit(0)
    case let send where send.hasPrefix("send "):
        let files = send.dropFirst(5).split(separator: "|").map { URL(filePath: String($0)) }
        Task.detached { await server.send(files) }
    case let copy where copy.hasPrefix("copy "): await server.share(Clip(text: String(copy.dropFirst(5))))
    case let copy where copy.hasPrefix("secret "):
        await server.share(Clip(text: String(copy.dropFirst(7)), sensitive: true))
    case let image where image.hasPrefix("image "):
        if let image = try? Data(contentsOf: URL(filePath: String(image.dropFirst(6)))) {
            Task.detached { await server.share(image: image) }
        } else {
            print("no such image")
        }
    case let reply where reply.hasPrefix("reply ") || reply.hasPrefix("reply-old "):
        let words = reply.split(separator: " ", maxSplits: 2).map(String.init)
        if words.count == 3 {
            let chat = words[0] == "reply" ? chats.last(of: words[1]) : chats.previous(of: words[1])
            Task.detached {
                let given = await server.reply(to: words[1], with: words[2], chat: chat)
                print("reply \(words[1]) \(given ? "given" : "failed")")
            }
        } else {
            print("reply needs a name and a text")
        }
    case let page where page.hasPrefix("open "):
        if let page = WebLink(String(page.dropFirst(5))) { await server.open(page) } else { print("not a web page") }
    case let key where MusicKey(rawValue: key) != nil: await server.press(MusicKey(rawValue: key)!)
    default: print("unknown command: \(command)")
    }
}
