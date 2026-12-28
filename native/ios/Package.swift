// swift-tools-version:5.9
//
// Compiles and tests the app's core logic on macOS (`swift test`). The iPhone
// app itself is built from project.yml and compiles the same Ragini/Core files
// directly, so app code never says `import RaginiCore`.
import PackageDescription

let package = Package(
    name: "RaginiCore",
    platforms: [.macOS(.v14), .iOS(.v17)],
    products: [.library(name: "RaginiCore", targets: ["RaginiCore"])],
    targets: [
        .target(name: "RaginiCore", path: "Ragini/Core"),
        .testTarget(name: "RaginiCoreTests",
                    dependencies: ["RaginiCore"],
                    path: "Tests/RaginiCoreTests"),
    ],
    swiftLanguageVersions: [.v5]
)
