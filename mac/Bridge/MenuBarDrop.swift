import AppKit
import BridgeKit

/// Lets the user drop files, or the address of a web page, on the icon of the menu bar. SwiftUI
/// does not offer it, so this puts an invisible view on the button that `MenuBarExtra` creates.
@MainActor
final class MenuBarDrop {
    private let catcher = Catcher()

    init(canDrop: @escaping () -> Bool, drop: @escaping ([URL]) -> Void, open: @escaping (WebLink) -> Void) {
        catcher.canDrop = canDrop
        catcher.drop = drop
        catcher.open = open
        catcher.autoresizingMask = [.width, .height]
        catcher.registerForDraggedTypes([.fileURL, .URL, .string])
    }

    /// The button does not exist until the app has finished launching.
    func attach() {
        for window in NSApplication.shared.windows {
            guard let button = window.contentView?.firstDescendant(NSStatusBarButton.self) else { continue }
            guard catcher.superview !== button else { return }
            catcher.frame = button.bounds
            button.addSubview(catcher)
            return
        }
    }

    /// What a drag brings that the phone can take.
    enum Load: Equatable {
        case files([URL])
        case page(WebLink)

        /// Files first: a file also has an address. Nothing if there is a folder, because sending
        /// only a part of it would go unnoticed. A text counts only if it is an address and nothing
        /// else, which is what dragging one from the bar of a browser gives.
        init?(_ board: NSPasteboard) {
            let dragged = board.readObjects(forClasses: [NSURL.self], options: nil) as? [URL] ?? []
            let files = dragged.filter(\.isFileURL)
            if !files.isEmpty {
                guard !files.contains(where: \.hasDirectoryPath) else { return nil }
                self = .files(files)
            } else if let page = dragged.lazy.compactMap({ WebLink($0.absoluteString) }).first
                        ?? board.string(forType: .string).flatMap(WebLink.init) {
                self = .page(page)
            } else {
                return nil
            }
        }
    }

    private final class Catcher: NSView {
        var canDrop: () -> Bool = { false }
        var drop: ([URL]) -> Void = { _ in }
        var open: (WebLink) -> Void = { _ in }

        /// Clicks go through to the button.
        override func hitTest(_ point: NSPoint) -> NSView? { nil }

        override func draggingEntered(_ sender: any NSDraggingInfo) -> NSDragOperation {
            guard canDrop(), Load(sender.draggingPasteboard) != nil else { return [] }
            // Whatever the app that drags allows: a browser may offer a link and not a copy.
            let allowed = sender.draggingSourceOperationMask
            return allowed.contains(.copy) ? .copy : allowed.contains(.link) ? .link : .generic
        }

        override func performDragOperation(_ sender: any NSDraggingInfo) -> Bool {
            guard canDrop() else { return false }
            switch Load(sender.draggingPasteboard) {
            case .files(let files): drop(files)
            case .page(let page): open(page)
            case nil: return false
            }
            return true
        }
    }
}

private extension NSView {
    func firstDescendant<T: NSView>(_ type: T.Type) -> T? {
        if let match = self as? T { return match }
        for view in subviews {
            if let match = view.firstDescendant(type) { return match }
        }
        return nil
    }
}
