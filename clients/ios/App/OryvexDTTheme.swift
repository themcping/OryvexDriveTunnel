import SwiftUI

enum OryvexThemeMode: String, CaseIterable {
    case system = "system"
    case dark = "dark"
    case light = "light"

    var label: String {
        switch self {
        case .system: return "Auto"
        case .dark: return "Dark"
        case .light: return "Light"
        }
    }

    var iconName: String {
        switch self {
        case .system: return "circle.lefthalf.filled"
        case .dark: return "moon.fill"
        case .light: return "sun.max.fill"
        }
    }

    var colorScheme: ColorScheme? {
        switch self {
        case .system: return nil
        case .dark: return .dark
        case .light: return .light
        }
    }

    func next() -> OryvexThemeMode {
        switch self {
        case .system: return .dark
        case .dark: return .light
        case .light: return .system
        }
    }
}

struct OryvexPalette {
    let isDark: Bool

    // Unified flat solid Oryvex DriveTunnel VPN colors (exact parity with Android & Desktop)
    var background: Color { isDark ? Color(hex: 0x090E16) : Color(hex: 0xF1F5F9) }
    var surface: Color { isDark ? Color(hex: 0x0D1420) : Color(hex: 0xFFFFFF) }
    var card: Color { isDark ? Color(hex: 0x121B29) : Color(hex: 0xFFFFFF) }
    var cardElevated: Color { isDark ? Color(hex: 0x182334) : Color(hex: 0xEEF2F7) }
    var border: Color { isDark ? Color(hex: 0x233248) : Color(hex: 0xCBD5E1) }

    var primary: Color { isDark ? Color(hex: 0x0EA5E9) : Color(hex: 0x0284C7) }
    var primaryContainer: Color { isDark ? Color(hex: 0x0C3654) : Color(hex: 0xE0F2FE) }
    var onPrimaryContainer: Color { isDark ? Color(hex: 0xE0F2FE) : Color(hex: 0x0C4A6E) }

    var connected: Color { isDark ? Color(hex: 0x10B981) : Color(hex: 0x059669) }
    var connectedContainer: Color { isDark ? Color(hex: 0x0F3A2B) : Color(hex: 0xDCFCE7) }
    var onConnectedContainer: Color { isDark ? Color(hex: 0xD1FAE5) : Color(hex: 0x065F46) }

    var warning: Color { Color(hex: 0xF59E0B) }
    var warningContainer: Color { isDark ? Color(hex: 0x33250A) : Color(hex: 0xFEF3C7) }
    var onWarningContainer: Color { isDark ? Color(hex: 0xFEF3C7) : Color(hex: 0x78350F) }

    var danger: Color { isDark ? Color(hex: 0xEF4444) : Color(hex: 0xDC2626) }
    var dangerContainer: Color { isDark ? Color(hex: 0x2E1218) : Color(hex: 0xFEE2E2) }
    var onDangerContainer: Color { isDark ? Color(hex: 0xFEE2E2) : Color(hex: 0x991B1B) }

    var textPrimary: Color { isDark ? Color(hex: 0xF8FAFC) : Color(hex: 0x0F172A) }
    var textSecondary: Color { isDark ? Color(hex: 0xCBD5E1) : Color(hex: 0x1E293B) }
}

extension Color {
    init(hex: UInt32, alpha: Double = 1.0) {
        let r = Double((hex >> 16) & 0xFF) / 255.0
        let g = Double((hex >> 8) & 0xFF) / 255.0
        let b = Double(hex & 0xFF) / 255.0
        self.init(.sRGB, red: r, green: g, blue: b, opacity: alpha)
    }
}

struct OryvexCardModifier: ViewModifier {
    let palette: OryvexPalette
    var borderColor: Color? = nil

    func body(content: Content) -> some View {
        content
            .padding(18)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(palette.card)
            .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 16, style: .continuous)
                    .stroke(borderColor ?? palette.border, lineWidth: 1)
            )
    }
}

extension View {
    func oryvexCard(_ palette: OryvexPalette, border: Color? = nil) -> some View {
        modifier(OryvexCardModifier(palette: palette, borderColor: border))
    }
}
