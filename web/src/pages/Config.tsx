import { useEffect, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { authClient, configClient } from "@/auth/api";
import { Err } from "./Users";

// Fields that the server explicitly locks (cannot be changed via /config PUT)
const LOCKED_FIELDS = ["db_path", "salt_path", "jwt_secret"];

export default function Config() {
  const qc = useQueryClient();
  const cfgQ = useQuery({
    queryKey: ["config"],
    queryFn:  () => configClient.get(),
  });

  const [draft, setDraft] = useState<Record<string, unknown>>({});

  useEffect(() => {
    if (cfgQ.data) setDraft(cfgQ.data);
  }, [cfgQ.data]);

  const save = useMutation({
    mutationFn: (changes: Record<string, unknown>) => configClient.update(changes),
    onSuccess:  () => qc.invalidateQueries({ queryKey: ["config"] }),
  });

  function changed(): Record<string, unknown> {
    if (!cfgQ.data) return {};
    const out: Record<string, unknown> = {};
    for (const [k, v] of Object.entries(draft)) {
      if (JSON.stringify(v) !== JSON.stringify(cfgQ.data[k])) out[k] = v;
    }
    return out;
  }

  const diffs = changed();
  const dirty = Object.keys(diffs).length > 0;

  return (
    <div className="p-4 sm:p-6 max-w-3xl mx-auto space-y-4">
      <header>
        <h1 className="text-2xl font-bold">Server config</h1>
        <p className="text-dim text-sm mt-1">
          Live configuration. Locked fields (DB path, encryption secret) can
          only be changed by editing <code className="text-xs">config.json</code> on
          the server and restarting.
        </p>
      </header>

      <RecoveryPasswordCard />

      {cfgQ.isLoading && <div className="card text-dim">Loading…</div>}

      {cfgQ.data && (
        <div className="card space-y-3">
          {Object.entries(cfgQ.data).map(([k, v]) => {
            const locked = LOCKED_FIELDS.includes(k);
            return (
              <ConfigField
                key={k}
                fieldKey={k}
                value={(draft[k] ?? v) as unknown}
                onChange={(val) => setDraft((d) => ({ ...d, [k]: val }))}
                locked={locked}
              />
            );
          })}

          {save.isError && <Err>{(save.error as Error).message}</Err>}
          {save.isSuccess && (
            <div className="text-success text-xs">Saved: {save.data?.updated.join(", ")}</div>
          )}

          <div className="flex justify-between items-center pt-3 border-t border-white/5">
            <div className="text-xs text-dim">
              {dirty
                ? `${Object.keys(diffs).length} change${Object.keys(diffs).length === 1 ? "" : "s"} pending`
                : "No changes"}
            </div>
            <div className="flex gap-2">
              <button className="btn-ghost text-sm" disabled={!dirty}
                       onClick={() => setDraft(cfgQ.data!)}>
                Reset
              </button>
              <button className="btn-primary text-sm"
                       disabled={!dirty || save.isPending}
                       onClick={() => save.mutate(diffs)}>
                {save.isPending ? "Saving…" : "Save changes"}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}

function ConfigField({
  fieldKey, value, onChange, locked,
}: {
  fieldKey: string;
  value: unknown;
  onChange: (v: unknown) => void;
  locked: boolean;
}) {
  const isList   = Array.isArray(value);
  const isNumber = typeof value === "number";
  const isBool   = typeof value === "boolean";
  const isObject = !isList && value !== null && typeof value === "object";

  return (
    <div>
      <label className="block text-xs text-dim mb-1 flex justify-between">
        <span className="font-mono">{fieldKey}</span>
        {locked && <span className="text-warning">🔒 locked</span>}
      </label>
      {isBool ? (
        <input type="checkbox" disabled={locked} checked={value as boolean}
                onChange={(e) => onChange(e.target.checked)} />
      ) : isList ? (
        <input className="input font-mono text-sm" disabled={locked}
                value={(value as string[]).join(", ")}
                onChange={(e) => onChange(e.target.value.split(",").map((s) => s.trim()).filter(Boolean))} />
      ) : isObject ? (
        <textarea className="input font-mono text-xs h-24" disabled={locked}
                  value={JSON.stringify(value, null, 2)}
                  onChange={(e) => {
                    try { onChange(JSON.parse(e.target.value)); } catch { /* ignore */ }
                  }} />
      ) : isNumber ? (
        <input className="input" type="number" disabled={locked}
                value={value as number}
                onChange={(e) => onChange(Number(e.target.value))} />
      ) : (
        <input className="input" disabled={locked}
                value={(value as string) ?? ""}
                onChange={(e) => onChange(e.target.value)} />
      )}
    </div>
  );
}

// ── Recovery password ──────────────────────────────────────────────────────

function RecoveryPasswordCard() {
  const statusQ = useQuery({
    queryKey: ["recovery-status"],
    queryFn:  () => authClient.recoveryStatus(),
  });

  const [editing, setEditing] = useState(false);
  const [current,       setCurrent]       = useState("");
  const [recovery,      setRecovery]      = useState("");
  const [confirmRec,    setConfirmRec]    = useState("");
  const qc = useQueryClient();

  const set = useMutation({
    mutationFn: () => authClient.setRecovery(current, recovery),
    onSuccess:  () => {
      setEditing(false); setCurrent(""); setRecovery(""); setConfirmRec("");
      qc.invalidateQueries({ queryKey: ["recovery-status"] });
    },
  });

  const canSubmit =
    current.length > 0 &&
    recovery.length >= 12 &&
    recovery === confirmRec;

  return (
    <div className="card space-y-3">
      <div className="flex justify-between items-start">
        <div>
          <h2 className="text-sm font-semibold">Recovery password</h2>
          <p className="text-xs text-dim mt-1">
            A second "rescue" password kept by the owner. Any user who forgets
            their login can reset their own password using this rescue password
            from the Login screen. Store it somewhere safe — a sealed envelope
            in a drawer, a password manager, etc.
          </p>
        </div>
        <span className={
          "text-xs px-2 py-1 rounded " +
          (statusQ.data?.configured
            ? "bg-success/20 text-success"
            : "bg-warning/20 text-warning")
        }>
          {statusQ.data?.configured ? "✓ Configured" : "Not set"}
        </span>
      </div>

      {!editing ? (
        <button className="btn-ghost text-sm self-start"
                 onClick={() => setEditing(true)}>
          {statusQ.data?.configured
            ? "Change recovery password"
            : "Set recovery password"}
        </button>
      ) : (
        <div className="space-y-3 pt-2 border-t border-white/5">
          <div>
            <label className="block text-xs text-dim mb-1">Your current login password</label>
            <input className="input" type="password" value={current}
                    onChange={(e) => setCurrent(e.target.value)} autoFocus />
          </div>
          <div>
            <label className="block text-xs text-dim mb-1">
              New recovery password (min 12 chars)
            </label>
            <input className="input" type="password" value={recovery}
                    onChange={(e) => setRecovery(e.target.value)} />
          </div>
          <div>
            <label className="block text-xs text-dim mb-1">Confirm</label>
            <input className="input" type="password" value={confirmRec}
                    onChange={(e) => setConfirmRec(e.target.value)} />
          </div>
          {recovery.length > 0 && recovery !== confirmRec && (
            <Err>Recovery passwords don't match.</Err>
          )}
          {set.isError && <Err>{(set.error as Error).message}</Err>}
          {set.isSuccess && (
            <div className="text-success text-xs">
              ✓ {set.data?.message}
            </div>
          )}
          <div className="flex gap-2 justify-end">
            <button className="btn-ghost text-sm" onClick={() => setEditing(false)}>
              Cancel
            </button>
            <button className="btn-primary text-sm"
                     disabled={!canSubmit || set.isPending}
                     onClick={() => set.mutate()}>
              {set.isPending ? "Saving…" : "Save"}
            </button>
          </div>
        </div>
      )}
    </div>
  );
}
