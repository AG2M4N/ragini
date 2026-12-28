import SwiftUI

// PLACEHOLDER — port of mobile/src/screens/Account.tsx goes here.
// Only the user summary and signing out work so far.
struct AccountView: View {
    @Environment(AppModel.self) private var model
    @State private var confirmSignOut = false

    var body: some View {
        Screen(title: "Account") {
            Card {
                Text("Signed in as").textStyle(.label)
                Text(model.user?.displayName ?? "").textStyle(.h2).padding(.top, Theme.Spacing.sm)
                Text("@\(model.user?.username ?? "")  ·  \(model.user?.role.rawValue ?? "")")
                    .textStyle(.dim).padding(.top, 2)
            }
            Card {
                Button("Sign out") { confirmSignOut = true }.buttonStyle(.ragini(.danger))
            }
            NotPortedYet()
        }
        .alert("Sign out?", isPresented: $confirmSignOut) {
            Button("Cancel", role: .cancel) {}
            Button("Sign out", role: .destructive) { model.logout() }
        } message: {
            Text("You'll need to sign back in to use the app.")
        }
    }
}
