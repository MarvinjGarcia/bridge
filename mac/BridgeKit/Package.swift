// swift-tools-version: 6.0
import PackageDescription

let package = Package(
    name: "BridgeKit",
    platforms: [.macOS(.v14)],
    products: [
        .library(name: "BridgeKit", targets: ["BridgeKit"])
    ],
    targets: [
        .target(name: "BridgeKit"),
        .executableTarget(name: "bridge-dev", dependencies: ["BridgeKit"]),
        .testTarget(name: "BridgeKitTests", dependencies: ["BridgeKit"]),
    ]
)
