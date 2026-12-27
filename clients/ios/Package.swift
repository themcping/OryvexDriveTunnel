// swift-tools-version: 6.0
import PackageDescription

let package = Package(
    name: "OryvexDTProfileImport",
    platforms: [.macOS(.v13)],
    products: [.library(name: "OryvexDTProfileImport", targets: ["OryvexDTProfileImport"])],
    targets: [
        .target(name: "OryvexDTProfileImport", path: "App",
                exclude: ["Assets.xcassets", "PrivacyInfo.xcprivacy", "VPN-Privacy.txt", "PrivacyViews.swift", "ClientDriveActivity.swift", "ContentView.swift", "ProfileQRScanner.swift", "ProfileShare.swift", "TunnelController.swift", "TunnelDisconnectState.swift", "TunnelStopAlertSettingsView.swift", "OryvexDTApp.swift", "Info.plist", "OryvexDriveTunnel.entitlements"],
                sources: ["ProfileFileImport.swift"]),
        .testTarget(name: "OryvexDTProfileImportTests", dependencies: ["OryvexDTProfileImport"], path: "Tests/ProfileImportTests"),
        .target(name: "OryvexDTTunnelRouting", path: "TunnelExtension",
                exclude: ["PrivacyInfo.xcprivacy", "PacketBridge.swift", "PacketTunnelProvider.swift", "GoTunnelEngine.swift", "Info.plist", "OryvexDTPacketTunnel.entitlements"],
                sources: ["TunnelRouting.swift"]),
        .testTarget(name: "OryvexDTTunnelRoutingTests", dependencies: ["OryvexDTTunnelRouting"], path: "Tests/TunnelRoutingTests"),
    ],
    swiftLanguageModes: [.v6]
)
