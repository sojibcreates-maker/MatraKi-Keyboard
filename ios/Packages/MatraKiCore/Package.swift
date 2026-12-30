// swift-tools-version:5.9
// MatraKi Keyboard engine for iOS: layouts, phonetic, dictionary, suggestions, smart chips, crypto, clipboard rules.
// Pure Swift + Foundation so it builds and tests on Linux (`swift test`) as well as on Apple platforms.
import PackageDescription

let package = Package(
    name: "MatraKiCore",
    platforms: [.iOS(.v15), .macOS(.v12)],
    products: [.library(name: "MatraKiCore", targets: ["MatraKiCore"])],
    dependencies: [
        // CryptoKit is used on Apple platforms; swift-crypto provides the same API on Linux (tests only).
        .package(url: "https://github.com/apple/swift-crypto.git", "3.0.0"..<"4.0.0"),
    ],
    targets: [
        .target(name: "MatraKiCore",
                dependencies: [.product(name: "Crypto", package: "swift-crypto", condition: .when(platforms: [.linux]))]),
        .testTarget(name: "MatraKiCoreTests", dependencies: ["MatraKiCore"]),
    ]
)
