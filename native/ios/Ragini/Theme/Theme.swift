import SwiftUI
import UIKit

/// Warm dark "ledger" — paper and ink, saffron accent. Values are those of the
/// old app's theme.ts.
enum Theme {
    enum Colors {
        // Surfaces — warm charcoals
        static let bg = Color(hex: 0x0E0D0B)
        static let card = Color(hex: 0x15140F)
        static let cardAlt = Color(hex: 0x1C1A14)
        static let ink3 = Color(hex: 0x26231B)
        static let ink4 = Color(hex: 0x322E23)

        static let border = Color(hex: 0xF5EEDC, opacity: 0.07)
        static let border2 = Color(hex: 0xF5EEDC, opacity: 0.12)

        // Text — warm paper whites
        static let paper = Color(hex: 0xF3ECDB)
        static let paper2 = Color(hex: 0xD9D1BD)
        static let paperDim = Color(hex: 0xA59D8A)
        static let paperMute = Color(hex: 0x76705F)

        // Accent — saffron
        static let accent = Color(hex: 0xE6A648)
        static let accent2 = Color(hex: 0xF0BD6E)
        static let accentDim = Color(hex: 0x8A6428)
        static let accentSoft = Color(hex: 0xE6A648, opacity: 0.13)
        /// Text on an accent-coloured button.
        static let onAccent = Color(hex: 0x1A1305)

        /// Sage — paid, ready, online
        static let good = Color(hex: 0x86B89C)
        static let goodSoft = Color(hex: 0x86B89C, opacity: 0.13)
        /// Terracotta — dues, errors
        static let bad = Color(hex: 0xD8654A)
        static let badSoft = Color(hex: 0xD8654A, opacity: 0.14)
        /// Mustard — discount, attention
        static let warn = Color(hex: 0xD6A851)
        static let warnSoft = Color(hex: 0xD6A851, opacity: 0.13)
        /// Dusty sky — sent
        static let info = Color(hex: 0x7EA7C8)
        static let infoSoft = Color(hex: 0x7EA7C8, opacity: 0.13)
    }

    enum Spacing {
        static let xs: CGFloat = 4
        static let sm: CGFloat = 8
        static let md: CGFloat = 12
        static let lg: CGFloat = 16
        static let xl: CGFloat = 24
        static let xxl: CGFloat = 32
    }

    enum Radius {
        static let sm: CGFloat = 6
        static let md: CGFloat = 10
        static let lg: CGFloat = 14
        static let xl: CGFloat = 20
    }

    /// Fonts by point size. All of them follow the phone's text-size setting
    /// (the app caps it, see RaginiApp).
    enum Fonts {
        static func serif(_ size: CGFloat) -> Font { .custom("Georgia", size: size) }
        static func mono(_ size: CGFloat) -> Font { .custom("Menlo", size: size) }
        static func sans(_ size: CGFloat, _ weight: Font.Weight = .regular) -> Font {
            .system(size: min(UIFontMetrics.default.scaledValue(for: size), size * 1.35), weight: weight)
        }
    }

    /// One device pixel, like StyleSheet.hairlineWidth.
    static let hairline: CGFloat = 1 / 3
}

extension Color {
    init(hex: UInt32, opacity: Double = 1) {
        self.init(.sRGB,
                  red: Double((hex >> 16) & 0xFF) / 255,
                  green: Double((hex >> 8) & 0xFF) / 255,
                  blue: Double(hex & 0xFF) / 255,
                  opacity: opacity)
    }
}

/// The text presets of theme.ts: `Text("…").textStyle(.label)`.
enum TextPreset {
    case h1, h2, hero, label, body, dim, mute, mono
}

extension View {
    @ViewBuilder
    func textStyle(_ preset: TextPreset) -> some View {
        switch preset {
        case .h1: font(Theme.Fonts.serif(26)).tracking(-0.4).foregroundStyle(Theme.Colors.paper)
        case .h2: font(Theme.Fonts.serif(18)).foregroundStyle(Theme.Colors.paper)
        case .hero: font(Theme.Fonts.serif(48)).tracking(-1.2).foregroundStyle(Theme.Colors.paper)
        case .label: font(Theme.Fonts.sans(11, .medium)).tracking(1.1).textCase(.uppercase)
                .foregroundStyle(Theme.Colors.paperMute)
        case .body: font(Theme.Fonts.sans(14)).foregroundStyle(Theme.Colors.paper)
        case .dim: font(Theme.Fonts.sans(12)).foregroundStyle(Theme.Colors.paperDim)
        case .mute: font(Theme.Fonts.sans(11)).foregroundStyle(Theme.Colors.paperMute)
        case .mono: font(Theme.Fonts.mono(12)).foregroundStyle(Theme.Colors.paper2)
        }
    }

    /// Rounded surface with a hairline border.
    func surface(_ fill: Color = Theme.Colors.card, radius: CGFloat = Theme.Radius.md,
                 border: Color = Theme.Colors.border, lineWidth: CGFloat = Theme.hairline) -> some View {
        let shape = RoundedRectangle(cornerRadius: radius, style: .continuous)
        return background(fill, in: shape).overlay(shape.strokeBorder(border, lineWidth: lineWidth))
    }
}

/// Hairline rule in the theme's border colour.
struct Hairline: View {
    var color = Theme.Colors.border
    var body: some View { color.frame(height: Theme.hairline) }
}
