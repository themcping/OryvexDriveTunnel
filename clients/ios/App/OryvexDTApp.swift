import SwiftUI

@main
struct OryvexDTApp: App {
    @AppStorage("oryvexThemeMode") private var themeModeRaw: String = OryvexThemeMode.system.rawValue

    private var themeMode: OryvexThemeMode {
        OryvexThemeMode(rawValue: themeModeRaw) ?? .system
    }

    var body: some Scene {
        WindowGroup {
            ContentView()
                .preferredColorScheme(themeMode.colorScheme)
        }
    }
}
