import SwiftUI

// PLACEHOLDER — port of mobile/src/screens/RecordDetail.tsx goes here. Keep the
// type name and `id`: navigation already uses them.
struct RecordDetailView: View {
    let id: Int

    var body: some View {
        Screen(title: "Record #\(id)") { NotPortedYet() }
    }
}
