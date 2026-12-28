import SwiftUI

extension View {
    /// The app's dialog: a bottom sheet as tall as its content, with an optional
    /// serif title. Port of the old Modal component.
    ///
    ///     .modalSheet(isPresented: $editing, title: "Edit contact") { … }
    func modalSheet<Content: View>(isPresented: Binding<Bool>, title: String? = nil, subtitle: String? = nil,
                                   @ViewBuilder content: @escaping () -> Content) -> some View {
        sheet(isPresented: isPresented) {
            FittedSheet {
                ModalSheetBody(title: title, subtitle: subtitle, content: content())
            }
        }
    }

    /// Same, driven by an optional item.
    func modalSheet<Item: Identifiable, Content: View>(item: Binding<Item?>, title: String? = nil,
                                                       subtitle: String? = nil,
                                                       @ViewBuilder content: @escaping (Item) -> Content) -> some View {
        sheet(item: item) { value in
            FittedSheet {
                ModalSheetBody(title: title, subtitle: subtitle, content: content(value))
            }
        }
    }
}

private struct ModalSheetBody<Content: View>: View {
    let title: String?
    let subtitle: String?
    let content: Content

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            if title != nil || subtitle != nil {
                VStack(alignment: .leading, spacing: 6) {
                    if let title {
                        Text(title).textStyle(.h2).accessibilityAddTraits(.isHeader)
                    }
                    if let subtitle {
                        Text(subtitle).font(Theme.Fonts.sans(13)).foregroundStyle(Theme.Colors.paperDim)
                    }
                }
                .padding(Theme.Spacing.lg)
                Hairline()
            }
            VStack(alignment: .leading, spacing: Theme.Spacing.md) { content }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(Theme.Spacing.lg)
        }
        .padding(.top, Theme.Spacing.sm)
    }
}

/// Sizes a sheet to its content; taller content than the screen scrolls.
struct FittedSheet<Content: View>: View {
    @ViewBuilder let content: Content
    @State private var height: CGFloat = 320

    var body: some View {
        ScrollView {
            content.background {
                GeometryReader { g in
                    Color.clear
                        .onAppear { height = g.size.height }
                        .onChange(of: g.size.height) { _, h in height = h }
                }
            }
        }
        .scrollBounceBehavior(.basedOnSize)
        .scrollDismissesKeyboard(.interactively)
        .presentationDetents([.height(height)])
        .presentationDragIndicator(.visible)
        .presentationBackground(Theme.Colors.card)
        .presentationCornerRadius(Theme.Radius.lg)
        .preferredColorScheme(.dark)
    }
}
