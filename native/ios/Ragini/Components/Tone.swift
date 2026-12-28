import SwiftUI

/// Meaning-carrying colours shared by Badge, StatTile and KVRow.
enum Tone {
    case neutral, ghost, good, bad, warn, info, accent

    var foreground: Color {
        switch self {
        case .neutral: return Theme.Colors.paper2
        case .ghost: return Theme.Colors.paperDim
        case .good: return Theme.Colors.good
        case .bad: return Theme.Colors.bad
        case .warn: return Theme.Colors.warn
        case .info: return Theme.Colors.info
        case .accent: return Theme.Colors.accent
        }
    }

    var background: Color {
        switch self {
        case .neutral: return Theme.Colors.cardAlt
        case .ghost: return .clear
        case .good: return Theme.Colors.goodSoft
        case .bad: return Theme.Colors.badSoft
        case .warn: return Theme.Colors.warnSoft
        case .info: return Theme.Colors.infoSoft
        case .accent: return Theme.Colors.accentSoft
        }
    }

    /// Colour for a figure: like `foreground`, but neutral is full paper white.
    var value: Color { self == .neutral ? Theme.Colors.paper : foreground }
}
