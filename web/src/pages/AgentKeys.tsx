import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { relativeTime } from "@ragini/shared";

import { agentKeysClient } from "@/auth/api";
import Badge from "@/components/Badge";

import { Modal, Field, ModalButtons, Err } from "./Users";

export default function AgentKeys() {
  const qc = useQueryClient();
  const keysQ = useQuery({
    queryKey: ["agent-keys"],
    queryFn:  () => agentKeysClient.list(),
    refetchInterval: 30_000,
  });

  const [showNew, setShowNew]   = useState(false);
  const [created, setCreated] = useState<{ agent_id: string; api_key: string } | null>(null);

  const revoke = useMutation({
    mutationFn: (agentId: string) => agentKeysClient.revoke(agentId),
    onSuccess:  () => qc.invalidateQueries({ queryKey: ["agent-keys"] }),
  });

  function onlineFromHeartbeat(lastSeen: string | null): boolean {
    if (!lastSeen) return false;
    const d = new Date(lastSeen.replace(" ", "T"));
    return Date.now() - d.getTime() < 5 * 60 * 1000;
  }

  return (
    <div className="p-4 sm:p-6 max-w-5xl mx-auto">
      <header className="flex items-baseline justify-between gap-3 flex-wrap mb-4">
        <div>
          <h1 className="text-2xl font-bold">Agent keys</h1>
          <p className="text-dim text-sm mt-1">
            One key per agent PC. The plaintext key is shown only once
            when created — copy it into the agent's config.json immediately.
          </p>
        </div>
        <button className="btn-primary text-sm" onClick={() => setShowNew(true)}>
          + Generate new key
        </button>
      </header>

      {keysQ.isLoading && <div className="card text-dim">Loading…</div>}

      {keysQ.data && keysQ.data.length === 0 && (
        <div className="card text-center text-dim py-10">
          No agent keys yet. Generate one for each reception PC.
        </div>
      )}

      {keysQ.data && keysQ.data.length > 0 && (
        <div className="card p-0 overflow-x-auto">
          <table className="w-full text-sm min-w-[600px]">
            <thead className="bg-cardalt text-dim text-xs uppercase tracking-wider">
              <tr>
                <th className="text-left  px-4 py-3">Agent ID</th>
                <th className="text-left  px-4 py-3">Description</th>
                <th className="text-left  px-4 py-3">Status</th>
                <th className="text-left  px-4 py-3">Last seen</th>
                <th className="text-left  px-4 py-3">IP</th>
                <th className="text-right px-4 py-3">Actions</th>
              </tr>
            </thead>
            <tbody>
              {keysQ.data.map((k) => {
                const online = k.active === 1 && onlineFromHeartbeat(k.last_seen_at);
                return (
                  <tr key={k.id} className="border-t border-white/5">
                    <td className="px-4 py-3 font-mono text-xs">{k.agent_id}</td>
                    <td className="px-4 py-3">{k.description || <span className="text-dim italic">—</span>}</td>
                    <td className="px-4 py-3">
                      {k.active === 0
                        ? <Badge tone="danger">Revoked</Badge>
                        : online ? <Badge tone="success">● Online</Badge>
                                 : <Badge tone="neutral">Offline</Badge>}
                    </td>
                    <td className="px-4 py-3 text-xs text-dim">
                      {k.last_seen_at ? relativeTime(k.last_seen_at) : "Never"}
                    </td>
                    <td className="px-4 py-3 font-mono text-xs text-dim">
                      {k.last_seen_ip ?? "—"}
                    </td>
                    <td className="px-4 py-3 text-right">
                      {k.active === 1 && (
                        <button
                          className="text-xs text-danger hover:underline"
                          onClick={() => {
                            if (confirm(`Revoke key for ${k.agent_id}?\n\nThat agent will no longer be able to POST records or reports.`)) {
                              revoke.mutate(k.agent_id);
                            }
                          }}
                        >
                          Revoke
                        </button>
                      )}
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      )}

      {showNew && (
        <NewKeyModal
          onClose={() => setShowNew(false)}
          onCreated={(payload) => {
            setShowNew(false);
            setCreated(payload);
            qc.invalidateQueries({ queryKey: ["agent-keys"] });
          }}
        />
      )}

      {created && (
        <CreatedKeyModal data={created} onClose={() => setCreated(null)} />
      )}
    </div>
  );
}

function NewKeyModal({
  onClose, onCreated,
}: { onClose: () => void; onCreated: (d: { agent_id: string; api_key: string }) => void }) {
  const [agentId, setAgentId] = useState("");
  const [desc,    setDesc]    = useState("");
  const create = useMutation({
    mutationFn: () => agentKeysClient.create(agentId, desc || undefined),
    onSuccess:  (data) => onCreated({ agent_id: data.agent_id, api_key: data.api_key }),
  });

  return (
    <Modal title="Generate new agent key" onClose={onClose}>
      <div className="space-y-3">
        <Field label="Agent ID (e.g. agent-pc-1)">
          <input className="input" value={agentId}
                  onChange={(e) => setAgentId(e.target.value)} autoFocus />
        </Field>
        <Field label="Description (optional)">
          <input className="input" value={desc}
                  onChange={(e) => setDesc(e.target.value)}
                  placeholder="Reception desk 1" />
        </Field>
        {create.isError && <Err>{(create.error as Error).message}</Err>}
        <ModalButtons
          onCancel={onClose}
          onConfirm={() => create.mutate()}
          confirmText={create.isPending ? "Generating…" : "Generate"}
          disabled={create.isPending || agentId.length < 2}
        />
      </div>
    </Modal>
  );
}

function CreatedKeyModal({
  data, onClose,
}: { data: { agent_id: string; api_key: string }; onClose: () => void }) {
  const [copied, setCopied] = useState(false);

  function copy() {
    navigator.clipboard.writeText(data.api_key);
    setCopied(true);
    setTimeout(() => setCopied(false), 2000);
  }

  return (
    <Modal title="Key generated — save it now" onClose={onClose} wide>
      <div className="space-y-3">
        <div className="text-warning text-xs">
          ⚠ This is the only time the plaintext key will be shown.
          Copy it into the agent's config.json before closing this dialog.
        </div>
        <Field label="Agent ID">
          <code className="block p-3 bg-cardalt rounded text-sm">{data.agent_id}</code>
        </Field>
        <Field label="API Key">
          <div className="flex gap-2">
            <code className="flex-1 p-3 bg-cardalt rounded text-xs font-mono break-all">
              {data.api_key}
            </code>
            <button className="btn-primary text-sm whitespace-nowrap" onClick={copy}>
              {copied ? "✓ Copied" : "Copy"}
            </button>
          </div>
        </Field>
        <div className="flex justify-end pt-2">
          <button className="btn-primary text-sm" onClick={onClose}>I've saved it</button>
        </div>
      </div>
    </Modal>
  );
}
