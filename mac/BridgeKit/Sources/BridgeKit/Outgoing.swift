import Foundation

/// A file on its way to the phone.
struct Outgoing: Equatable, Sendable {
    let url: URL
    let size: Int64
    /// When it came inside a folder, the path of its folder from the one that was sent, with "/"
    /// between names.
    let folder: String?
    /// What to send when there is no file: an image of the clipboard, which never touches the disk.
    var content: Data?

    init(url: URL, size: Int64, folder: String?, content: Data? = nil) {
        self.url = url
        self.size = size
        self.folder = folder
        self.content = content
    }

    /// An image that is only in memory.
    init(picture: Data) {
        self.init(url: URL(filePath: "/" + Picture.name(of: picture)), size: Int64(picture.count), folder: nil, content: picture)
    }

    /// The files of a list in which there may be folders: each folder gives the files inside it, at
    /// any depth. Hidden files and links stay out. Nil if there are more files than the limit.
    static func inside(_ items: [URL], atMost limit: Int) -> [Outgoing]? {
        let keys: Set<URLResourceKey> = [.isDirectoryKey, .isRegularFileKey, .fileSizeKey]
        var files: [Outgoing] = []
        for item in items {
            let values = try? item.resourceValues(forKeys: keys)
            guard values?.isDirectory == true else {
                files.append(Outgoing(url: item, size: Int64(values?.fileSize ?? 0), folder: nil))
                continue
            }
            let walker = FileManager.default.enumerator(
                at: item, includingPropertiesForKeys: Array(keys), options: [.skipsHiddenFiles]
            )
            while let file = walker?.nextObject() as? URL {
                guard let values = try? file.resourceValues(forKeys: keys), values.isRegularFile == true else { continue }
                // The paths it gives may start differently from the one it got, so the folders are
                // counted from the end: as many as levels down the file is.
                let below = file.deletingLastPathComponent().pathComponents.suffix((walker?.level ?? 1) - 1)
                let folder = ([item.lastPathComponent] + below)
                    // macOS may keep accents as separate characters, which looks wrong on other systems.
                    .map(\.precomposedStringWithCanonicalMapping).joined(separator: "/")
                files.append(Outgoing(url: file, size: Int64(values.fileSize ?? 0), folder: folder))
                if files.count > limit { return nil }
            }
        }
        return files.count > limit ? nil : files
    }
}
