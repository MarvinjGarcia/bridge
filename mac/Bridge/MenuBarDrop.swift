import AppKit

/// Lets the user drop files on the icon of the menu bar. SwiftUI does not offer it, so this puts an
/// invisible view on the button that `MenuBarExtra` creates.
@MainActor
final class MenuBarDrop {
    private let catcher = Catcher()

    init(canDrop: @escaping () -> Bool, drop: @escaping ([URL]) -> Void) {
        catcher.canDrop = canDrop
        catcher.drop = drop
        catcher.autoresizingMask = [.width, .height]
        catcher.registerForDraggedTypes([.fileURL])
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

    private final class Catcher: NSView {
        var canDrop: () -> Bool = { false }
        var drop: ([URL]) -> Void = { _ in }

        /// Clicks go through to the button.
        override func hitTest(_ point: NSPoint) -> NSView? { nil }

        override func draggingEntered(_ sender: any NSDraggingInfo) -> NSDragOperation {
            files(in: sender).isEmpty ? [] : .copy
        }

        override func performDragOperation(_ sender: any NSDraggingInfo) -> Bool {
            let files = files(in: sender)
            guard !files.isEmpty else { return false }
            drop(files)
            return true
        }

        /// Nothing if there is a folder: sending only a part would go unnoticed.
        private func files(in drag: any NSDraggingInfo) -> [URL] {
            let options: [NSPasteboard.ReadingOptionKey: Any] = [.urlReadingFileURLsOnly: true]
            guard canDrop(),
                  let files = drag.draggingPasteboard.readObjects(forClasses: [NSURL.self], options: options) as? [URL],
                  !files.contains(where: \.hasDirectoryPath)
            else { return [] }
            return files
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
