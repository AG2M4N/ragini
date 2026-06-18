import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { User } from "@ragini/shared";

import { usersClient } from "@/auth/api";
import Badge from "@/components/Badge";
import PasswordInput from "@/components/PasswordInput";

export default function Users() {
  const qc = useQueryClient();
  const usersQ = useQuery({
    queryKey: ["users"],
    queryFn:  () => usersClient.list(),
  });

  const [showNew, setShowNew] = useState(false);
  const [editing, setEditing] = useState<User | null>(null);

  return (
    <div className="p-4 sm:p-6 max-w-5xl mx-auto">
      <header className="flex items-baseline justify-between gap-3 flex-wrap mb-4">
        <div>
          <h1 className="text-2xl font-bold">Users</h1>
          <p className="text-dim text-sm mt-1">
            Manage staff and owner accounts. Users can never be deleted —
            only deactivated to preserve audit history.
          </p>
        </div>
        <button className="btn-primary text-sm" onClick={() => setShowNew(true)}>
          + New user
        </button>
      </header>

      {usersQ.isLoading && <div className="card text-dim">Loading…</div>}

      {usersQ.data && (
        <div className="card p-0 overflow-x-auto">
          <table className="w-full text-sm min-w-[600px]">
            <thead className="bg-cardalt text-dim text-xs uppercase tracking-wider">
              <tr>
                <th className="text-left  px-4 py-3">Username</th>
                <th className="text-left  px-4 py-3">Full name</th>
                <th className="text-left  px-4 py-3">Role</th>
                <th className="text-left  px-4 py-3">Status</th>
                <th className="text-left  px-4 py-3">Last login</th>
                <th className="text-right px-4 py-3">Actions</th>
              </tr>
            </thead>
            <tbody>
              {usersQ.data.map((u) => (
                <tr key={u.id} className="border-t border-white/5 hover:bg-cardalt/40">
                  <td className="px-4 py-3 font-medium">{u.username}</td>
                  <td className="px-4 py-3">{u.full_name || <span className="text-dim italic">—</span>}</td>
                  <td className="px-4 py-3">
                    <Badge tone={u.role === "owner" ? "info" : "neutral"}>
                      {u.role}
                    </Badge>
                  </td>
                  <td className="px-4 py-3">
                    {(u as User & { active?: number }).active
                      ? <Badge tone="success">Active</Badge>
                      : <Badge tone="danger">Inactive</Badge>}
                  </td>
                  <td className="px-4 py-3 text-xs text-dim">
                    {u.last_login_at ?? "—"}
                  </td>
                  <td className="px-4 py-3 text-right">
                    <button
                      className="text-xs text-accent hover:underline"
                      onClick={() => setEditing(u)}
                    >
                      Edit
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {showNew && (
        <NewUserModal
          onClose={() => setShowNew(false)}
          onCreated={() => {
            setShowNew(false);
            qc.invalidateQueries({ queryKey: ["users"] });
          }}
        />
      )}

      {editing && (
        <EditUserModal
          user={editing}
          onClose={() => setEditing(null)}
          onSaved={() => {
            setEditing(null);
            qc.invalidateQueries({ queryKey: ["users"] });
          }}
        />
      )}
    </div>
  );
}

function NewUserModal({ onClose, onCreated }: { onClose: () => void; onCreated: () => void }) {
  const [u, setU] = useState("");
  const [p, setP] = useState("");
  const [n, setN] = useState("");
  const [role, setRole] = useState<"owner" | "staff">("staff");

  const create = useMutation({
    mutationFn: () => usersClient.create({ username: u, password: p, role, full_name: n || undefined }),
    onSuccess:  () => onCreated(),
  });

  return (
    <Modal onClose={onClose} title="Create user">
      <div className="space-y-3">
        <Field label="Username">
          <input className="input" value={u} onChange={(e) => setU(e.target.value)} />
        </Field>
        <Field label="Full name">
          <input className="input" value={n} onChange={(e) => setN(e.target.value)} />
        </Field>
        <Field label="Password (min 8 chars)">
          <PasswordInput className="input" value={p}
                  onChange={(e) => setP(e.target.value)} />
        </Field>
        <Field label="Role">
          <select className="input" value={role}
                   onChange={(e) => setRole(e.target.value as "owner" | "staff")}>
            <option value="staff">Staff</option>
            <option value="owner">Owner</option>
          </select>
        </Field>
        {create.isError && <Err>{(create.error as Error).message}</Err>}
        <ModalButtons
          onCancel={onClose}
          onConfirm={() => create.mutate()}
          confirmText={create.isPending ? "Creating…" : "Create"}
          disabled={create.isPending || !u || p.length < 8}
        />
      </div>
    </Modal>
  );
}

function EditUserModal({
  user, onClose, onSaved,
}: { user: User; onClose: () => void; onSaved: () => void }) {
  const [role, setRole] = useState<"owner" | "staff">(user.role);
  const [name, setName] = useState(user.full_name ?? "");
  const [active, setActive] = useState((user as User & { active?: number }).active !== 0);
  const [newPassword, setNewPassword] = useState("");

  const save = useMutation({
    mutationFn: () => usersClient.update(user.id, {
      role,
      full_name: name,
      active,
      password: newPassword ? newPassword : undefined,
    }),
    onSuccess: () => onSaved(),
  });

  return (
    <Modal onClose={onClose} title={`Edit user — ${user.username}`}>
      <div className="space-y-3">
        <Field label="Full name">
          <input className="input" value={name} onChange={(e) => setName(e.target.value)} />
        </Field>
        <Field label="Role">
          <select className="input" value={role}
                   onChange={(e) => setRole(e.target.value as "owner" | "staff")}>
            <option value="staff">Staff</option>
            <option value="owner">Owner</option>
          </select>
        </Field>
        <label className="flex items-center gap-2 text-sm">
          <input type="checkbox" checked={active}
                  onChange={(e) => setActive(e.target.checked)} />
          Active
        </label>
        <Field label="Reset password (leave blank to keep)">
          <PasswordInput className="input" value={newPassword}
                  onChange={(e) => setNewPassword(e.target.value)}
                  placeholder="New password (min 8 chars)" />
        </Field>
        {save.isError && <Err>{(save.error as Error).message}</Err>}
        <ModalButtons
          onCancel={onClose}
          onConfirm={() => save.mutate()}
          confirmText={save.isPending ? "Saving…" : "Save"}
          disabled={save.isPending ||
                    (newPassword.length > 0 && newPassword.length < 8)}
        />
      </div>
    </Modal>
  );
}

// ── shared modal helpers (also used by other owner pages) ──────────────────

export function Modal({
  title, onClose, children, wide = false,
}: { title: string; onClose: () => void; children: React.ReactNode; wide?: boolean }) {
  return (
    <div className="fixed inset-0 bg-black/60 z-50 grid place-items-center p-4"
         onClick={onClose}>
      <div className={`card w-full ${wide ? "max-w-3xl" : "max-w-md"}`}
           onClick={(e) => e.stopPropagation()}>
        <h2 className="text-lg font-bold mb-4">{title}</h2>
        {children}
      </div>
    </div>
  );
}

export function Field({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <div>
      <label className="block text-xs text-dim mb-1">{label}</label>
      {children}
    </div>
  );
}

export function ModalButtons({
  onCancel, onConfirm, confirmText, disabled,
}: { onCancel: () => void; onConfirm: () => void;
      confirmText: string; disabled?: boolean }) {
  return (
    <div className="flex justify-end gap-2 pt-2">
      <button className="btn-ghost text-sm" onClick={onCancel}>Cancel</button>
      <button className="btn-primary text-sm" onClick={onConfirm} disabled={disabled}>
        {confirmText}
      </button>
    </div>
  );
}

export function Err({ children }: { children: React.ReactNode }) {
  return (
    <div className="text-danger text-xs bg-danger/10 rounded p-2 border border-danger/30">
      {children}
    </div>
  );
}
