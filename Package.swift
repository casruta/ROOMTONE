// swift-tools-version: 5.9
import PackageDescription
import Foundation

// This manifest tests the radio-independent Swift sources. Xcode's app target
// includes the same sources directly, with only Apple frameworks.
var packages: [Package.Dependency] = []
var crypto: [Target.Dependency] = []
#if os(Linux)
if let path = ProcessInfo.processInfo.environment["ROOMTONE_CRYPTO_PATH"] {
    packages = [.package(name: "swift-crypto", path: path)]
} else {
    packages = [.package(url: "https://github.com/apple/swift-crypto.git", exact: "3.8.0")]
}
crypto = [.product(name: "Crypto", package: "swift-crypto")]
#endif

let package = Package(
    name: "RoomtoneCore",
    platforms: [.iOS(.v16), .macOS(.v13)],
    products: [.library(name: "RoomtoneCore", targets: ["RoomtoneCore"])],
    dependencies: packages,
    targets: [
        .target(name: "RoomtoneCore", dependencies: crypto),
        .testTarget(name: "RoomtoneCoreTests", dependencies: ["RoomtoneCore"])
    ]
)
