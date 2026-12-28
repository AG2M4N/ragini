import SwiftUI

/// Circle with a patient's initials (titles such as "Mrs." are skipped).
struct Avatar: View {
    let name: String?
    var size: CGFloat = 30

    var body: some View {
        Text(Self.initials(name))
            .font(.system(size: size * 0.36, weight: .medium))
            .foregroundStyle(Theme.Colors.paper2)
            .frame(width: size, height: size)
            .background(Theme.Colors.ink3, in: Circle())
            .overlay(Circle().strokeBorder(Theme.Colors.border2, lineWidth: 1))
            .accessibilityHidden(true)
    }

    static func initials(_ name: String?) -> String {
        guard let name, !name.isEmpty else { return "—" }
        let bare = name.replacing(#/^(Mr\.|Mrs\.|Smt\.|Mst\.|Ms\.|Dr\.)\s*/#.ignoresCase(), with: "")
        return bare.split(separator: " ").prefix(2).compactMap(\.first).map(String.init)
            .joined().uppercased()
    }
}
