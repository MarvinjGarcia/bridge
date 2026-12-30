import Foundation

/// Where the files of the phone end up. While a file is arriving it is in `drafts`, so `folder`
/// has only complete files.
struct Inbox: Sendable {
    /// What must be left free after a transfer.
    private static let margin: Int64 = 100_000_000
    /// The file system allows 255 bytes. The rest is for the number of a repeated name.
    private static let longestName = 240

    let folder: URL
    let drafts: URL

    /// Removes what was left halfway when the app closed.
    func clean() {
        try? FileManager.default.removeItem(at: drafts)
    }

    func hasRoom(for bytes: Int64) -> Bool {
        try? FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        let key = URLResourceKey.volumeAvailableCapacityForImportantUsageKey
        guard let free = try? folder.resourceValues(forKeys: [key]).volumeAvailableCapacityForImportantUsage else {
            return true
        }
        return free - Self.margin >= bytes
    }

    func newDraft() throws -> (file: URL, handle: FileHandle) {
        let files = FileManager.default
        try files.createDirectory(at: drafts, withIntermediateDirectories: true, attributes: [.posixPermissions: 0o700])
        let file = drafts.appending(path: UUID().uuidString)
        guard files.createFile(atPath: file.path, contents: nil) else { throw CocoaError(.fileWriteUnknown) }
        return (file, try FileHandle(forWritingTo: file))
    }

    /// Moves a complete file to its place. It never replaces another one.
    func keep(_ draft: URL, as name: String) throws -> URL {
        let files = FileManager.default
        try files.createDirectory(at: folder, withIntermediateDirectories: true)
        let name = Self.safeName(name) as NSString
        for number in 1...10_000 {
            var candidate = name as String
            if number > 1 {
                candidate = "\(name.deletingPathExtension) \(number)"
                if !name.pathExtension.isEmpty { candidate += ".\(name.pathExtension)" }
            }
            let place = folder.appending(path: candidate, directoryHint: .notDirectory)
            do {
                try files.moveItem(at: draft, to: place)
                return place
            } catch CocoaError.fileWriteFileExists {
                continue
            }
        }
        throw CocoaError(.fileWriteFileExists)
    }

    /// The name comes from the other device. Without this it could point to another folder, or hide.
    static func safeName(_ name: String) -> String {
        let banned = CharacterSet.controlCharacters.union(.newlines).union(CharacterSet(charactersIn: "/:\\"))
        var clean = String(String.UnicodeScalarView(name.unicodeScalars.map { banned.contains($0) ? "_" : $0 }))
        clean = clean.trimmingCharacters(in: .whitespaces)
        clean = String(clean.drop { $0 == "." })
        guard !clean.isEmpty else { return "File" }

        var suffix = (clean as NSString).pathExtension
        suffix = suffix.isEmpty || suffix.utf8.count > 20 ? "" : ".\(suffix)"
        var stem = String(clean.dropLast(suffix.count))
        while stem.utf8.count + suffix.utf8.count > longestName { stem.removeLast() }
        return stem + suffix
    }
}
