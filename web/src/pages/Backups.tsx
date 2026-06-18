import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { backupClient } from "@/auth/api";
import Badge from "@/components/Badge";

export default function Backups() {
  const qc = useQueryClient();
  const backupsQ = useQuery({
    queryKey: ["backups"],
    queryFn:  () => backupClient.list(),
  });

  const run = useMutation({
    mutationFn: () => backupClient.run(),
    onSuccess:  () => qc.invalidateQueries({ queryKey: ["backups"] }),
  });

  const restore = useMutation({
    mutationFn: (timestamp: string) => backupClient.restore(timestamp),
    onSuccess:  () => qc.invalidateQueries({ queryKey: ["backups"] }),
  });

  return (
    <div className="p-4 sm:p-6 max-w-4xl mx-auto">
      <header className="flex items-baseline justify-between gap-3 flex-wrap mb-4">
        <div>
          <h1 className="text-2xl font-bold">Backups</h1>
          <p className="text-dim text-sm mt-1">
            Automatic daily backups + the ability to take one now or restore from any snapshot.
          </p>
        </div>
        <button className="btn-primary text-sm"
                onClick={() => run.mutate()}
                disabled={run.isPending}>
          {run.isPending ? "Backing up…" : "↓ Backup now"}
        </button>
      </header>

      {run.isSuccess && (
        <div className="card text-success text-sm mb-4">✓ Backup completed</div>
      )}
      {run.isError && (
        <div className="card text-danger text-sm mb-4">
          Backup failed: {(run.error as Error).message}
        </div>
      )}

      {restore.isSuccess && (
        <div className="card text-success text-sm mb-4">
          ✓ Restored from {restore.data?.restored_from}
        </div>
      )}
      {restore.isError && (
        <div className="card text-danger text-sm mb-4">
          Restore failed: {(restore.error as Error).message}
        </div>
      )}

      {backupsQ.isLoading && <div className="card text-dim">Loading…</div>}

      {backupsQ.data && backupsQ.data.length === 0 && (
        <div className="card text-center text-dim py-10">
          No backups yet. Click "Backup now" to create the first one.
        </div>
      )}

      {backupsQ.data && backupsQ.data.length > 0 && (
        <div className="card p-0 overflow-x-auto">
          <table className="w-full text-sm min-w-[600px]">
            <thead className="bg-cardalt text-dim text-xs uppercase tracking-wider">
              <tr>
                <th className="text-left  px-4 py-3">When</th>
                <th className="text-right px-4 py-3">Size</th>
                <th className="text-left  px-4 py-3">Salt</th>
                <th className="text-right px-4 py-3">Actions</th>
              </tr>
            </thead>
            <tbody>
              {backupsQ.data.map((b) => (
                <tr key={b.timestamp} className="border-t border-white/5">
                  <td className="px-4 py-3">{b.label}</td>
                  <td className="px-4 py-3 text-right tabular-nums">
                    {b.db_size_kb} KB
                  </td>
                  <td className="px-4 py-3">
                    {b.has_salt
                      ? <Badge tone="success">✓ pair</Badge>
                      : <Badge tone="warning">⚠ no salt</Badge>}
                  </td>
                  <td className="px-4 py-3 text-right">
                    <button
                      className="text-xs text-danger hover:underline"
                      onClick={() => {
                        if (confirm(
                          `Restore from ${b.label}?\n\n` +
                          "The current database will be saved as a pre-restore safety " +
                          "snapshot before being overwritten. Records added after this " +
                          "backup will no longer be active (they remain in the backup folder).",
                        )) {
                          restore.mutate(b.timestamp);
                        }
                      }}
                      disabled={restore.isPending}
                    >
                      Restore
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </div>
  );
}
