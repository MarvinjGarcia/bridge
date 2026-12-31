import BridgeKit
import CoreImage.CIFilterBuiltins
import SwiftUI

struct PairingCodeView: View {
    let offer: PairingOffer
    let cancel: () -> Void

    var body: some View {
        VStack(spacing: 12) {
            Text("Scan this code with the app on your phone")
                .font(.system(size: 14, weight: .semibold))
                .multilineTextAlignment(.center)
                .fixedSize(horizontal: false, vertical: true)
            if let code = Self.image(for: offer.url.absoluteString) {
                Image(decorative: code, scale: 1)
                    .interpolation(.none)
                    .resizable()
                    .frame(width: 208, height: 208)
                    // Readers need a light margin around the code, also in dark mode.
                    .padding(14)
                    .background(.white, in: .rect(cornerRadius: 12, style: .continuous))
                    .accessibilityLabel("Pairing code")
            }
            HStack {
                Text("Expires in \(Text(timerInterval: Date.now...max(offer.expiresAt, .now), showsHours: false))")
                    .monospacedDigit()
                    .foregroundStyle(.secondary)
                Spacer()
                Button("Cancel", action: cancel)
            }
            .font(.callout)
        }
    }

    private static func image(for text: String) -> CGImage? {
        let filter = CIFilter.qrCodeGenerator()
        filter.message = Data(text.utf8)
        filter.correctionLevel = "M"
        guard let output = filter.outputImage else { return nil }
        return CIContext().createCGImage(output, from: output.extent)
    }
}
