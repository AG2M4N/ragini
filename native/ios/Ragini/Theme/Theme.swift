import SwiftUI
import UIKit

/// Warm dark "ledger" — paper and ink, saffron accent. Values are those of the
/// old app's theme.ts.
enum Theme {
    enum Colors {
        // Surfaces — pure black, with near-black cards
        static let bg = Color(hex: 0x000000)
        static let card = Color(hex: 0x0E0E10)
        static let cardAlt = Color(hex: 0x16161A)
        static let ink3 = Color(hex: 0x1F1F24)
        static let ink4 = Color(hex: 0x2A2A31)

        static let border = Color(hex: 0xFFFFFF, opacity: 0.08)
        static let border2 = Color(hex: 0xFFFFFF, opacity: 0.14)

        // Text — white, stepping down through cool greys
        static let paper = Color(hex: 0xFFFFFF)
        static let paper2 = Color(hex: 0xD6D6DC)
        static let paperDim = Color(hex: 0x9A9AA3)
        static let paperMute = Color(hex: 0x66666F)

        // Accent — yellow; text on it is black
        static let accent = Color(hex: 0xF8E94A)
        static let accent2 = Color(hex: 0xFFF27A)
        static let accentDim = Color(hex: 0x8F8526)
        static let accentSoft = Color(hex: 0xF8E94A, opacity: 0.13)
        /// Text on an accent-coloured button.
        static let onAccent = Color(hex: 0x000000)

        /// Mint — paid, ready, online
        static let good = Color(hex: 0x6EE7A0)
        static let goodSoft = Color(hex: 0x6EE7A0, opacity: 0.13)
        /// Coral — dues, errors
        static let bad = Color(hex: 0xFF6B7A)
        static let badSoft = Color(hex: 0xFF6B7A, opacity: 0.14)
        /// Orange — discount, attention
        static let warn = Color(hex: 0xFFB454)
        static let warnSoft = Color(hex: 0xFFB454, opacity: 0.13)
        /// Sky — sent
        static let info = Color(hex: 0x6CC4FF)
        static let infoSoft = Color(hex: 0x6CC4FF, opacity: 0.13)

        // Blocks — solid, saturated fills for hero cards and charts. White or
        // black text sits directly on them.
        static let indigo = Color(hex: 0x3B2FD9)
        static let indigoDeep = Color(hex: 0x2A1FB0)
        static let violet = Color(hex: 0x8C6BFF)
        static let mint = Color(hex: 0x5FCB8B)
        static let rose = Color(hex: 0xF08BA0)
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
        /// Names and titles. Not for figures: Georgia's digits have different heights.
        static func serif(_ size: CGFloat) -> Font { .custom("Georgia", size: size) }
        /// Amounts and counts: plain, equally tall and equally wide digits.
        static func figure(_ size: CGFloat) -> Font { sans(size, .semibold).monospacedDigit() }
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
