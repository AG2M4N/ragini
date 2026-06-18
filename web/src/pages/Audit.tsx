import { useState } from "react";
import { keepPreviousData, useQuery } from "@tanstack/react-query";

import { auditClient } from "@/auth/api";
import Badge from "@/components/Badge";
import { useDebounce } from "@/hooks/useDebounce";

const PAGE_SIZE = 50;

const actionTone: Record<string, "success" | "danger" | "warning" | "info" | "neutral"> = {
  login:                  "success",
  logout:                 "neutral",
  login_failed:           "danger",
  ingest_inserted:        "info",
  ingest_updated:         "info",
  ingest_stale:           "neutral",
  contact_added:          "info",
  contact_updated:        "info",
  report_pending:         "warning",
  report_mismatch:        "danger",
  report_matched:         "success",
  report_assigned_manual: "success",
  report_discarded:       "neutral",
  create_user:            "success",
  update_user:            "info",
  create_agent_key:       "success",
  revoke_agent_key:       "danger",
  change_password:        "info",
};

export default function Audit() {
  const [actorId, setActorId] = useState("");
  const [entityType, setEntityType] = useState("");
  const [entityId, setEntityId] = useState("");
  const [page, setPage] = useState(0);

  const dActor   = useDebounce(actorId, 300);
  const dEntType = useDebounce(entityType, 300);
  const dEntId   = useDebounce(entityId, 300);

  const q = useQuery({
    queryKey: ["audit", dActor, dEntType, dEntId, page],
    placeholderData: keepPreviousData,
    queryFn: () => auditClient.list({
      actor_id:    dActor   || undefined,
      entity_type: dEntType || undefined,
      entity_id:   dEntId   || undefined,
      limit:  PAGE_SIZE,
      offset: page * PAGE_SIZE,
    }),
  });

  return (
    <div className="p-4 sm:p-6 max-w-7xl mx-auto">
      <header className="mb-4">
        <h1 className="text-2xl font-bold">Audit log</h1>
        <p className="text-dim text-sm mt-1">
          Every user and agent action is recorded here. Records are never deleted.
        </p>
      </header>

      <div className="card mb-4 grid grid-cols-1 md:grid-cols-4 gap-3">
        <div>
          <label className="block text-xs text-dim mb-1">Actor (username or agent ID)</label>
          <input className="input" value={actorId}
                  onChange={(e) => { setActorId(e.target.value); setPage(0); }} />
        </div>
        <div>
          <label className="block text-xs text-dim mb-1">Entity type</label>
          <select className="input" value={entityType}
                   onChange={(e) => { setEntityType(e.target.value); setPage(0); }}>
            <option value="">All</option>
            <option value="record">record</option>
            <option value="report">report</option>
            <option value="user">user</option>
            <option value="agent">agent</option>
          </select>
        </div>
        <div>
          <label className="block text-xs text-dim mb-1">Entity ID</label>
          <input className="input" value={entityId}
                  onChange={(e) => { setEntityId(e.target.value); setPage(0); }} />
        </div>
        <div className="flex items-end">
          <button className="btn-ghost text-sm"
                  onClick={() => { setActorId(""); setEntityType(""); setEntityId(""); setPage(0); }}>
            Clear
          </button>
        </div>
      </div>

      {q.isLoading && <div className="card text-dim">Loading…</div>}

      {q.data && q.data.length === 0 && (
        <div className="card text-center text-dim py-10">
          No entries match these filters.
        </div>
      )}

      {q.data && q.data.length > 0 && (
        <div className="card p-0 overflow-x-auto">
          <table className="w-full text-sm min-w-[600px]">
            <thead className="bg-cardalt text-dim text-xs uppercase tracking-wider">
              <tr>
                <th className="text-left px-4 py-3">When</th>
                <th className="text-left px-4 py-3">Actor</th>
                <th className="text-left px-4 py-3">Action</th>
                <th className="text-left px-4 py-3">Entity</th>
                <th className="text-left px-4 py-3">Details</th>
                <th className="text-left px-4 py-3">IP</th>
              </tr>
            </thead>
            <tbody>
              {q.data.map((e) => (
                <tr key={e.id} className="border-t border-white/5 hover:bg-cardalt/40">
                  <td className="px-4 py-3 text-xs text-dim font-mono whitespace-nowrap">
                    {e.timestamp}
                  </td>
                  <td className="px-4 py-3 text-sm whitespace-nowrap">
                    {e.actor_name}
                    <div className="text-xs text-dim">{e.actor_type}</div>
                  </td>
                  <td className="px-4 py-3">
                    <Badge tone={actionTone[e.action] ?? "neutral"}>
                      {e.action}
                    </Badge>
                  </td>
                  <td className="px-4 py-3 text-xs font-mono whitespace-nowrap">
                    {e.entity_type ? `${e.entity_type}/${e.entity_id}` : "—"}
                  </td>
                  <td className="px-4 py-3 text-xs text-dim">{e.details || "—"}</td>
                  <td className="px-4 py-3 text-xs font-mono text-dim">{e.ip_address || "—"}</td>
                </tr>
              ))}
            </tbody>
          </table>
          <div className="flex justify-between items-center px-4 py-3 border-t border-white/5 text-sm">
            <div className="text-dim text-xs">Page {page + 1}</div>
            <div className="flex gap-2">
              <button className="btn-ghost text-xs disabled:opacity-40"
                      onClick={() => setPage((p) => Math.max(0, p - 1))}
                      disabled={page === 0}>
                Previous
              </button>
              <button className="btn-ghost text-xs disabled:opacity-40"
                      onClick={() => setPage((p) => p + 1)}
                      disabled={(q.data?.length ?? 0) < PAGE_SIZE}>
                Next
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
