import SwiftUI

/// Home before any figures are known: the same blocks, without numbers.
struct DashboardSkeleton: View {
    let owner: Bool
    private static let bars: [CGFloat] = [0.45, 0.7, 0.35, 0.85, 0.6, 0.5, 0.75]

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Spacing.md) {
            if owner {
                hero
                SkeletonCard(lines: 1).frame(height: 230, alignment: .top)
            }
            pair
            if owner {
                SkeletonBar(width: 120, height: 9).padding(.top, Theme.Spacing.sm)
                pair
                pair
            }
            SkeletonBar(width: 120, height: 9).padding(.top, Theme.Spacing.sm)
            ForEach(0..<3, id: \.self) { _ in
                HStack(spacing: Theme.Spacing.md) {
                    SkeletonBar(width: 48, height: 48, radius: Theme.Radius.md)
                    SkeletonBar(width: 24, height: 26)
                    VStack(alignment: .leading, spacing: 8) {
                        SkeletonBar(width: 180)
                        SkeletonBar(width: 120, height: 9)
                    }
                    Spacer(minLength: 0)
                }
                .padding(14)
                .surface()
            }
        }
        .loadingShimmer()
    }

    private var hero: some View {
        let grey = Theme.Colors.paper.opacity(0.14)
        return VStack(alignment: .leading, spacing: 0) {
            SkeletonBar(width: 120, height: 10, color: grey)
            SkeletonBar(width: 180, height: 40, radius: 10, color: grey).padding(.top, 12)
            SkeletonBar(width: 170, height: 24, radius: 12, color: grey).padding(.top, 12)
            SkeletonBar(width: 90, height: 12, color: grey).padding(.top, 35)
            HStack(alignment: .bottom, spacing: 0) {
                ForEach(Array(Self.bars.enumerated()), id: \.offset) { _, h in
                    VStack(spacing: 9) {
                        SkeletonBar(width: 30, height: 118 * h, radius: 7, color: grey)
                        SkeletonBar(width: 24, height: 20, color: grey)
                    }
                    .frame(maxWidth: .infinity)
                }
            }
            .frame(height: 176, alignment: .bottom)
            .padding(.top, 23)
            SkeletonBar(height: 1, color: grey).padding(.vertical, 14)
            HStack(spacing: Theme.Spacing.md) {
                ForEach(0..<2, id: \.self) { _ in
                    SkeletonBar(width: 90, height: 32, color: grey).frame(maxWidth: .infinity, alignment: .leading)
                }
            }
        }
        .modifier(HeroBlock())
    }

    private var pair: some View {
        HStack(spacing: Theme.Spacing.sm) {
            ForEach(0..<2, id: \.self) { _ in
                VStack(alignment: .leading, spacing: 11) {
                    SkeletonBar(width: 80, height: 9)
                    SkeletonBar(width: 100, height: 22)
                    SkeletonBar(width: 60, height: 9)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(Theme.Spacing.md)
                .surface()
            }
        }
    }
}

/// Rows of "Recent activity" that are not known yet.
struct RecentSkeleton: View {
    var body: some View {
        VStack(spacing: 0) {
            ForEach(0..<4, id: \.self) { i in
                if i > 0 { Hairline() }
                HStack(spacing: Theme.Spacing.sm) {
                    SkeletonBar(width: 32, height: 32, radius: 16)
                    VStack(alignment: .leading, spacing: 7) {
                        SkeletonBar(width: 150)
                        SkeletonBar(width: 110, height: 9)
                    }
                    Spacer(minLength: 0)
                    SkeletonBar(width: 50)
                }
                .padding(.horizontal, Theme.Spacing.lg)
                .padding(.vertical, Theme.Spacing.md)
            }
        }
        .loadingShimmer()
    }
}
