// swift-tools-version: 5.9
import PackageDescription

let package = Package(
    name: "DigiLocker",
    platforms: [.iOS(.v16)],
    products: [.library(name: "DigiLocker", targets: ["DigiLocker"])],
    targets: [
        .target(name: "DigiLocker", resources: [.copy("Artwork")]),
        .testTarget(name: "DigiLockerTests", dependencies: ["DigiLocker"])
    ]
)
