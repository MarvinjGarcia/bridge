import BridgeKit
import SwiftUI

/// A transfer in the menu: what it is, how it goes and what can be done with it.
struct TransferView: View {
    let transfer: Transfer
    let cancel: () -> Void
    let dismiss: () -> Void
    let reveal: () -> Void

    private var incoming: Bool { transfer.direction == .incoming }

    var body: some View {
        HStack(alignment: .top, spacing: 10) {
            Image(systemName: incoming ? "arrow.down" : "arrow.up")
                .font(.system(size: 11, weight: .bold))
                .foregroundStyle(transfer.hasFailed ? Palette.danger : Palette.accent)
                .frame(width: 24, height: 24)
                .background(Palette.key, in: .circle)
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 4) {
                transfer.title.fontWeight(.medium).lineLimit(1).truncationMode(.middle)
                if transfer.isActive {
                    ProgressView(value: transfer.state == .moving ? transfer.progress : nil)
                        .progressViewStyle(.linear)
                }
                transfer.status
                    .font(.subheadline)
                    .foregroundStyle(transfer.hasFailed ? Palette.danger : Color.secondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
            Spacer(minLength: 0)
            if incoming, !transfer.saved.isEmpty, !transfer.isActive {
                button("Show in Finder", "magnifyingglass", reveal)
            }
            if transfer.isActive {
                button("Cancel", "xmark", cancel)
            } else {
                button("Dismiss", "xmark", dismiss)
            }
        }
        .font(.callout)
        .card(padding: 10)
    }

    private func button(_ title: LocalizedStringKey, _ symbol: String, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: symbol).font(.system(size: 11, weight: .semibold))
        }
        .buttonStyle(IconKeyStyle())
        .help(title)
        .accessibilityLabel(title)
    }
}

extension Transfer {
    var hasFailed: Bool {
        if case .failed = state { true } else { false }
    }

    var title: Text {
        if count > 1 { return Text("\(count) files") }
        return name.isEmpty ? Text("1 file") : Text(verbatim: name)
    }

    var status: Text {
        let incoming = direction == .incoming
        return switch state {
        case .waiting: Text("Waiting for the phone…")
        case .moving: amount
        case .done: incoming ? Text("Saved in Downloads") : Text("Sent")
        case .cancelled: Text("Cancelled")
        case .failed(.noAnswer): Text("The phone did not answer. Try again.")
        case .failed(.interrupted): Text("The connection was lost. Try again.")
        case .failed(.noSpace):
            incoming ? Text("There is not enough space on this Mac.") : Text("There is not enough space on the phone.")
        case .failed(.cannotRead):
            incoming ? Text("The phone could not read the file.") : Text("The file could not be read.")
        case .failed(.tooMany): Text("There are more than 10,000 files. Compress the folder first.")
        case .failed(.cannotSave):
            incoming ? Text("The file could not be saved in Downloads.") : Text("The phone could not save the file.")
        }
    }

    private var amount: Text {
        let moved = moved.formatted(.byteCount(style: .file))
        guard let bytes else { return Text(verbatim: moved) }
        return Text("\(moved) of \(bytes.formatted(.byteCount(style: .file)))")
    }
}
