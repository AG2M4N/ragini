import { useState } from "react";
import { useMutation, useQuery, useQueryClient, keepPreviousData } from "@tanstack/react-query";
import type { PendingReport, RecordSummary } from "@ragini/shared";
import { relativeTime } from "@ragini/shared";

import { recordsClient, reportsClient } from "@/auth/api";
import Badge from "@/components/Badge";
import { useDebounce } from "@/hooks/useDebounce";

type Tab = "pending" | "mismatch" | "stuck";

export default function Reports() {
  const [tab, setTab] = useState<Tab>("pending");
  const [assignTarget, setAssignTarget] = useState<PendingReport | null>(null);

  const qc = useQueryClient();

  const pendingQ = useQuery({
    queryKey: ["reports", "pending"],
    queryFn:  () => reportsClient.pending(),
    refetchInterval: 30_000,
  });
  const mismatchQ = useQuery({
    queryKey: ["reports", "mismatch"],
    queryFn:  () => reportsClient.mismatch(),
    refetchInterval: 30_000,
  });
  const stuckQ = useQuery({
    queryKey: ["reports", "stuck"],
    queryFn:  () => reportsClient.stuck(),
    refetchInterval: 30_000,
  });

  const retryMut = useMutation({
    mutationFn: () => reportsClient.retryPending(),
    onSuccess:  () => qc.invalidateQueries({ queryKey: ["reports"] }),
  });

  const retryOneMut = useMutation({
    mutationFn: (id: number) => reportsClient.retryOne(id),
    onSuccess:  () => {
      qc.invalidateQueries({ queryKey: ["reports"] });
      qc.invalidateQueries({ queryKey: ["records"] });
      qc.invalidateQueries({ queryKey: ["stats"] });
    },
  });

  const discardMut = useMutation({
    mutationFn: (id: number) => reportsClient.discard(id),
    onSuccess:  () => {
      qc.invalidateQueries({ queryKey: ["reports"] });
      qc.invalidateQueries({ queryKey: ["stats"] });
    },
  });

  const current = tab === "pending" ? pendingQ : tab === "mismatch" ? mismatchQ : stuckQ;
  const rows = current.data ?? [];

  return (
    <div className="p-4 sm:p-6 max-w-7xl mx-auto">
      <header className="flex items-baseline justify-between gap-3 flex-wrap mb-4">
        <div>
          <h1 className="text-2xl font-bold">Reports</h1>
          <p className="text-dim text-sm mt-1">
            Reports waiting for a matching record or needing manual review
          </p>
        </div>
        <button
          className="btn-ghost text-sm"
          onClick={() => retryMut.mutate()}
          disabled={retryMut.isPending}
        >
          {retryMut.isPending ? "Retrying…" : "↻ Retry pending now"}
        </button>
      </header>

      {/* Tabs */}
      <div className="flex gap-1 mb-4 border-b border-white/5">
        <TabBtn active={tab === "pending"}  onClick={() => setTab("pending")}>
          Pending <CountBadge n={pendingQ.data?.length} />
        </TabBtn>
        <TabBtn active={tab === "mismatch"} onClick={() => setTab("mismatch")}>
          Mismatch <CountBadge n={mismatchQ.data?.length} tone="danger" />
        </TabBtn>
        <TabBtn active={tab === "stuck"} onClick={() => setTab("stuck")}>
          Stuck <CountBadge n={stuckQ.data?.length} tone="danger" />
        </TabBtn>
      </div>

      {/* Body */}
      {current.isLoading && (
        <div className="card text-dim text-sm">Loading…</div>
      )}

      {current.isError && (
        <div className="card text-danger text-sm">
          Failed to load: {(current.error as Error).message}
        </div>
      )}

      {!current.isLoading && rows.length === 0 && (
        <div className="card text-center text-dim py-10">
          {tab === "pending"
            ? "No pending reports — every incoming report has matched a record."
            : tab === "mismatch"
            ? "No mismatched reports."
            : "No stuck reports — nothing is waiting on you."}
        </div>
      )}

      {rows.length > 0 && (
        <div className="card p-0 overflow-x-auto">
          <table className="w-full text-sm min-w-[600px]">
            <thead className="bg-cardalt text-dim text-xs uppercase tracking-wider">
              <tr>
                <th className="text-left  px-4 py-3">Patient (from filename)</th>
                <th className="text-left  px-4 py-3">Patient ID</th>
                <th className="text-left  px-4 py-3">Age / Sex</th>
                <th className="text-left  px-4 py-3">Received</th>
                <th className="text-left  px-4 py-3">Attempts</th>
                <th className="text-right px-4 py-3">Actions</th>
              </tr>
            </thead>
            <tbody>
              {rows.map((r) => (
                <tr key={r.id} className="border-t border-white/5 hover:bg-cardalt/40">
                  <td className="px-4 py-3 font-medium">{r.patient_name || "—"}</td>
                  <td className="px-4 py-3 font-mono text-xs text-dim">{r.patient_id}</td>
                  <td className="px-4 py-3">{r.age || "—"} · {r.gender || "—"}</td>
                  <td className="px-4 py-3 text-xs text-dim">
                    {relativeTime(r.first_received)}
                    <br />
                    {r.last_attempt && (
                      <span>last: {relativeTime(r.last_attempt)}</span>
                    )}
                  </td>
                  <td className="px-4 py-3 tabular-nums">{r.attempts}</td>
                  <td className="px-4 py-3 text-right whitespace-nowrap">
                    <button
                      className="text-xs text-accent hover:underline mr-3 disabled:opacity-40"
                      onClick={() => retryOneMut.mutate(r.id)}
                      disabled={retryOneMut.isPending}
                    >
                      {retryOneMut.isPending && retryOneMut.variables === r.id
                        ? "Retrying…"
                        : "↻ Retry"}
                    </button>
                    <button
                      className="text-xs text-accent hover:underline mr-3"
                      onClick={() => setAssignTarget(r)}
                    >
                      Assign…
                    </button>
                    <button
                      className="text-xs text-danger hover:underline"
                      onClick={() => {
                        if (confirm(`Discard this report for ${r.patient_name}?\n\nThe PDF file will be deleted permanently.`)) {
                          discardMut.mutate(r.id);
                        }
                      }}
                      disabled={discardMut.isPending}
                    >
                      Discard
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {assignTarget && (
        <AssignModal
          target={assignTarget}
          onClose={() => setAssignTarget(null)}
          onAssigned={() => {
            setAssignTarget(null);
            qc.invalidateQueries({ queryKey: ["reports"] });
            qc.invalidateQueries({ queryKey: ["records"] });
            qc.invalidateQueries({ queryKey: ["stats"] });
          }}
        />
      )}
    </div>
  );
}

// ── helpers ─────────────────────────────────────────────────────────────────

function TabBtn({ active, onClick, children }: {
  active: boolean;
  onClick: () => void;
  children: React.ReactNode;
}) {
  return (
    <button
      onClick={onClick}
      className={
        "px-4 py-2 -mb-px border-b-2 text-sm transition-colors " +
        (active
          ? "border-accent text-white"
          : "border-transparent text-dim hover:text-white")
      }
    >
      {children}
    </button>
  );
}

function CountBadge({ n, tone = "info" }: {
  n?: number;
  tone?: "info" | "danger";
}) {
  if (n === undefined) return null;
  if (n === 0) return <Badge tone="neutral">0</Badge>;
  return <Badge tone={tone}>{n}</Badge>;
}

// ── Assign modal ────────────────────────────────────────────────────────────

function AssignModal({
  target, onClose, onAssigned,
}: {
  target: PendingReport;
  onClose: () => void;
  onAssigned: () => void;
}) {
  const [search, setSearch] = useState(target.patient_id);
  const dSearch = useDebounce(search, 250);

  const recordsQ = useQuery({
    queryKey: ["assign-search", dSearch],
    placeholderData: keepPreviousData,
    enabled: !!dSearch,
    queryFn: () => recordsClient.list({ search: dSearch, limit: 20 }),
  });

  const assignMut = useMutation({
    mutationFn: (recordId: number) => reportsClient.assign(target.id, recordId),
    onSuccess:  () => onAssigned(),
  });

  return (
    <div className="fixed inset-0 bg-black/60 z-50 grid place-items-center p-4"
         onClick={onClose}>
      <div className="card max-w-2xl w-full" onClick={(e) => e.stopPropagation()}>
        <header className="mb-4">
          <h2 className="text-lg font-bold">Assign report to a record</h2>
          <p className="text-xs text-dim mt-1">
            Report metadata from filename: <span className="font-mono">{target.patient_id}</span>
            {" · "}{target.patient_name}{" · "}{target.age}{" · "}{target.gender}
          </p>
        </header>

        <input
          className="input mb-3"
          placeholder="Search records by name, patient ID, or serial…"
          value={search}
          onChange={(e) => setSearch(e.target.value)}
          autoFocus
        />

        <div className="max-h-[55vh] overflow-y-auto -mx-2">
          {recordsQ.isLoading && (
            <div className="text-dim text-sm p-3">Searching…</div>
          )}
          {recordsQ.data && recordsQ.data.records.length === 0 && (
            <div className="text-dim text-sm p-3">No matches.</div>
          )}
          <ul className="space-y-1">
            {recordsQ.data?.records.map((r: RecordSummary) => (
              <li key={r.id}
                  className="flex items-center justify-between px-3 py-2
                             rounded hover:bg-cardalt/60">
                <div className="min-w-0">
                  <div className="font-medium">{r.patient_name || "—"}</div>
                  <div className="text-xs text-dim mt-0.5">
                    <span className="font-mono">{r.patient_id}</span> · {r.date} · Sl# {r.serial_no}
                  </div>
                </div>
                <button
                  className="btn-primary text-xs px-3 py-1.5"
                  onClick={() => assignMut.mutate(r.id)}
                  disabled={assignMut.isPending}
                >
                  Assign
                </button>
              </li>
            ))}
          </ul>
        </div>

        {assignMut.isError && (
          <div className="text-danger text-xs mt-3">
            Assign failed: {(assignMut.error as Error).message}
          </div>
        )}

        <div className="flex justify-end mt-4">
          <button className="btn-ghost text-sm" onClick={onClose}>Cancel</button>
        </div>
      </div>
    </div>
  );
}
