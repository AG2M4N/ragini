import SwiftUI

struct OwnerBackupsView: View {
    @Environment(AppModel.self) private var model
    @State private var snapshots = Loader<[BackupSnapshot]>("backups")
    @State private var backup = ServerAction()
    @State private var restore = ServerAction()
    @State private var confirming: BackupSnapshot?
    /// The snapshot being restored, for its spinner.
    @State private var restoring: String?
    @State private var notice: OwnerNotice?

    var body: some View {
        Screen(title: "Backups",
               crumb: snapshots.value.map { "\($0.count) snapshots" } ?? "Loading",
               onRefresh: load) {
            Button("↓ Backup now") { Task { await runBackup() } }
                .buttonStyle(.ownerCompact(.primary, busy: backup.isRunning))
                .disabled(backup.isRunning || restore.isRunning)
        } content: {
            Text("Automatic daily backups + the ability to take one now or restore from any snapshot.")
                .textStyle(.dim)
            LoadStateView(snapshots) { await load() }
            if snapshots.value?.isEmpty == true {
                EmptyNote("No backups yet. Tap \"Backup now\" to create the first one.")
            }
            ForEach(Array((snapshots.value ?? []).enumerated()), id: \.element.id) { i, snapshot in
                card(snapshot).entrance(i).transition(.opacity)
            }
        }
        .animation(Motion.standard, value: snapshots.value?.map(\.id))
        .loads { await load() }
        .alert("Restore from this snapshot?", isPresented: $confirming.ownerIsPresent(),
               presenting: confirming) { snapshot in
            Button("Cancel", role: .cancel) {}
            Button("Restore", role: .destructive) { Task { await runRestore(snapshot) } }
        } message: { snapshot in
            Text("\(snapshot.label)\n\nThe current database will be saved as a pre-restore safety snapshot first."
                + "\n\nRecords added after this backup point will no longer be active "
                + "(but remain in the backup folder).")
        }
        .errorAlert("Backup failed", backup)
        .errorAlert("Restore failed", restore)
        .ownerNoticeAlert($notice)
    }

    private func card(_ snapshot: BackupSnapshot) -> some View {
        Card {
            HStack(spacing: Theme.Spacing.sm) {
                VStack(alignment: .leading, spacing: 4) {
                    Text(snapshot.label)
                        .font(Theme.Fonts.serif(16)).foregroundStyle(Theme.Colors.paper)
                    HStack(spacing: Theme.Spacing.md) {
                        Text("\(JSONValue.number(snapshot.dbSizeKb).displayString) KB").textStyle(.dim)
                        if snapshot.hasSalt {
                            Badge("✓ pair", tone: .good)
                        } else {
                            Badge("⚠ no salt", tone: .warn)
                        }
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                Button("Restore") { confirming = snapshot }
                    .buttonStyle(.ownerCompact(.danger, busy: restoring == snapshot.timestamp))
                    .disabled(restore.isRunning || backup.isRunning)
                    .accessibilityLabel("Restore \(snapshot.label)")
            }
        }
    }

    private func load() async {
        await snapshots.load { try await model.api.backups.list() }
    }

    private func runBackup() async {
        guard await backup.run({ try await model.api.backups.run() }) else { return }
        notice = OwnerNotice(title: "Backup", message: "Backup completed.")
        await load()
    }

    private func runRestore(_ snapshot: BackupSnapshot) async {
        restoring = snapshot.timestamp
        defer { restoring = nil }
        var from = ""
        guard await restore.run({
            from = try await model.api.backups.restore(timestamp: snapshot.timestamp).restoredFrom
        }) else { return }
        notice = OwnerNotice(title: "Restored", message: "From \(from)")
        await load()
    }
}
