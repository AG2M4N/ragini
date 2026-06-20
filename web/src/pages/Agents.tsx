import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { relativeTime } from "@ragini/shared";
import type { AgentHealth, AgentFailureType } from "@ragini/shared";

import { agentHealthClient } from "@/auth/api";
import Badge from "@/components/Badge";

type Row = {
  type: AgentFailureType;
  id: string;            // queue id (as string) or file name
  key: string;
  primary: string;
  secondary?: string;
  attempts?: number;
  ageSeconds?: number;
};

function rowsFor(a: AgentHealth): Row[] {
  const out: Row[] = [];
  for (const it of a.queue_failed ?? [])
    out.push({
      type: "queue", id: String(it.id), key: `queue:${it.id}`,
      primary: it.label || it.endpoint || "Stuck sync",
      secondary: it.last_error, attempts: it.attempts,
    });
  for (const it of a.booking_failed ?? [])
    out.push({
      type: "booking_failed", id: it.name!, key: `booking_failed:${it.name}`,
      primary: it.name!, secondary: it.reason || "Could not be read",
      ageSeconds: it.age_seconds,
    });
  for (const it of a.report_failed ?? [])
    out.push({
      type: "report_failed", id: it.name!, key: `report_failed:${it.name}`,
      primary: it.name!, secondary: it.reason || "Could not be read",
      ageSeconds: it.age_seconds,
    });
  return out;
}

function age(s?: number): string {
  if (s == null) return "";
  if (s < 90) return `${s}s`;
  if (s < 5400) return `${Math.round(s / 60)}m`;
  if (s < 172800) return `${Math.round(s / 3600)}h`;
  return `${Math.round(s / 86400)}d`;
}

function online(lastSeen: string | null): boolean {
  if (!lastSeen) return false;
  return Date.now() - new Date(lastSeen.replace(" ", "T")).getTime() < 5 * 60 * 1000;
}

export default function Agents() {
  const qc = useQueryClient();
  const q = useQuery({
    queryKey: ["agents-health"],
    queryFn:  () => agentHealthClient.list(),
    refetchInterval: 15_000,
  });

  // Items the owner has pressed Delete on — kept greyed/"Deleting…" until the
  // agent reconciles (next heartbeat) and they drop out of the snapshot.
  const [pending, setPending] = useState<Set<string>>(new Set());

  const cancel = useMutation({
    mutationFn: (v: { agentId: string; type: AgentFailureType; id: string }) =>
      agentHealthClient.cancel(v.agentId, v.type, v.id),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["agents-health"] }),
  });

  function del(agentId: string, r: Row) {
    if (!confirm(`Delete this stuck item?\n\n${r.primary}\n\nThe agent will stop retrying it.`)) return;
    setPending((p) => new Set(p).add(`${agentId}|${r.key}`));
    cancel.mutate({ agentId, type: r.type, id: r.id });
  }

  return (
    <div className="p-4 sm:p-6 max-w-5xl mx-auto">
      <header className="mb-4">
        <h1 className="text-2xl font-bold">Agent sync &amp; failures</h1>
        <p className="text-dim text-sm mt-1">
          Items stuck on each reception PC — uploads still retrying to the server,
          or files the agent couldn't read. Delete one to stop it retrying.
          Agents apply deletions within ~a minute.
        </p>
      </header>

      {q.isLoading && <div className="card text-dim">Loading…</div>}
      {q.data && q.data.length === 0 && (
        <div className="card text-center text-dim py-10">No agents registered yet.</div>
      )}

      <div className="space-y-4">
        {q.data?.map((a) => {
          const rows = rowsFor(a).filter((r) => !pending.has(`${a.agent_id}|${r.key}`));
          const pend = rowsFor(a).filter((r) => pending.has(`${a.agent_id}|${r.key}`));
          return (
            <div key={a.agent_id} className="card p-0 overflow-hidden">
              <div className="flex items-center justify-between gap-3 flex-wrap px-4 py-3 bg-cardalt">
                <div className="flex items-center gap-2">
                  <span className="font-mono text-sm">{a.agent_id}</span>
                  {a.description && <span className="text-dim text-xs">· {a.description}</span>}
                  {online(a.last_seen_at)
                    ? <Badge tone="success">● Online</Badge>
                    : <Badge tone="neutral">Offline</Badge>}
                </div>
                <div className="text-xs text-dim">
                  {rows.length + pend.length === 0
                    ? <span className="text-success">✓ All clear</span>
                    : <span className="text-danger">{rows.length + pend.length} stuck</span>}
                  {a.reported_at && <> · reported {relativeTime(a.reported_at)}</>}
                </div>
              </div>

              {rows.length + pend.length === 0 ? (
                <div className="px-4 py-5 text-dim text-sm">
                  Nothing stuck — all bills and reports are syncing.
                </div>
              ) : (
                <ul className="divide-y divide-white/5">
                  {rows.map((r) => (
                    <li key={r.key} className="px-4 py-3 flex items-start justify-between gap-3">
                      <div className="min-w-0">
                        <div className="flex items-center gap-2">
                          <FailBadge type={r.type} />
                          <span className="text-sm truncate">{r.primary}</span>
                        </div>
                        {r.secondary && (
                          <div className="text-xs text-dim mt-0.5 break-words">
                            {r.secondary}
                          </div>
                        )}
                        <div className="text-[11px] text-dim mt-0.5">
                          {r.attempts != null && <>retried {r.attempts}×</>}
                          {r.ageSeconds != null && <>waiting {age(r.ageSeconds)}</>}
                        </div>
                      </div>
                      <button
                        className="text-xs text-danger hover:underline whitespace-nowrap shrink-0"
                        onClick={() => del(a.agent_id, r)}
                      >
                        Delete
                      </button>
                    </li>
                  ))}
                  {pend.map((r) => (
                    <li key={r.key} className="px-4 py-3 flex items-center justify-between gap-3 opacity-50">
                      <span className="text-sm truncate">{r.primary}</span>
                      <span className="text-xs text-dim">Deleting…</span>
                    </li>
                  ))}
                </ul>
              )}
            </div>
          );
        })}
      </div>
    </div>
  );
}

function FailBadge({ type }: { type: AgentFailureType }) {
  if (type === "queue") return <Badge tone="warning">Retrying</Badge>;
  return <Badge tone="danger">Unreadable</Badge>;
}
