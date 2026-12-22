// swift-tools-version: 5.9
import PackageDescription
import Foundation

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
let package = Package(name: "RadioTrial", platforms: [.macOS(.v13)], dependencies: packages,
                      targets: [.executableTarget(name: "RadioTrial", dependencies: crypto)])
