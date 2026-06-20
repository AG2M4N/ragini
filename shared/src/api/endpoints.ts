import type { ApiClient } from "./client";
import type {
  AuditEntry,
  LoginResponse,
  PendingReport,
  RecordDetail,
  RecordsListResponse,
  Stats,
  User,
} from "../types";

// ── Auth ───────────────────────────────────────────────────────────────────

export const authApi = (c: ApiClient) => ({
  // force=true signs out any other device the account is already logged in on.
  login: (username: string, password: string, force = false) =>
    c.post<LoginResponse>("/auth/login", { username, password, force }),
  logout: (refresh_token: string) =>
    c.post<{ status: string }>("/auth/logout", { refresh_token }),
  me: () => c.get<User>("/auth/me"),
  changePassword: (current_password: string, new_password: string) =>
    c.post<{ status: string; message: string }>("/auth/change-password", {
      current_password,
      new_password,
    }),

  // Recovery / forgot-password
  recoveryStatus: () =>
    c.get<{ configured: boolean }>("/auth/recovery-status"),
  setRecovery: (current_password: string, new_recovery_password: string) =>
    c.post<{ status: string; message: string }>("/auth/set-recovery", {
      current_password,
      new_recovery_password,
    }),
  recover: (username: string, recovery_password: string, new_password: string) =>
    c.post<{ status: string; message: string }>("/auth/recover", {
      username,
      recovery_password,
      new_password,
    }),
});

// ── Records ────────────────────────────────────────────────────────────────

export interface RecordsQuery {
  date?: string;
  paid_status?: "paid" | "due" | string;
  search?: string;
  report_status?: "ready" | "pending" | "sent";
  limit?: number;
  offset?: number;
}

export const recordsApi = (c: ApiClient) => ({
  list: (q: RecordsQuery = {}) => {
    const params = new URLSearchParams();
    if (q.date)          params.set("date", q.date);
    if (q.paid_status)   params.set("paid_status", q.paid_status);
    if (q.search)        params.set("search", q.search);
    if (q.report_status) params.set("report_status", q.report_status);
    if (q.limit  !== undefined) params.set("limit", String(q.limit));
    if (q.offset !== undefined) params.set("offset", String(q.offset));
    const qs = params.toString() ? `?${params.toString()}` : "";
    return c.get<RecordsListResponse>(`/records${qs}`);
  },
  detail: (id: number) =>
    c.get<RecordDetail>(`/records/${id}`),
  history: (id: number) =>
    c.get<RecordDetail[]>(`/records/${id}/history`),
  updateContact: (
    id: number,
    body: {
      phone_number?: string | null;
      whatsapp_flag?: boolean | null;
      expected_report_time?: string | null;
    },
  ) => c.patch<{ status: string }>(`/records/${id}/contact`, body),
  downloadReportUrl: (baseUrl: string, id: number) =>
    `${baseUrl}/records/${id}/report`,
  // Booking bill (thermal receipt) rendered on demand by the server.
  billPdfUrl: (baseUrl: string, id: number) =>
    `${baseUrl}/records/${id}/bill.pdf`,
  // Print the bill on the clinic's thermal printer (the printer-agent PC).
  printBill: (id: number) =>
    c.post<{ status: string; printer: string }>(`/records/${id}/print`),
  // Report printers (one per agent PC with a document printer). Labels only.
  reportPrinters: () =>
    c.get<{ printers: string[] }>(`/report-printers`),
  // Print the RAW (un-branded) report on a chosen agent's document printer.
  printReport: (id: number, printer?: string) =>
    c.post<{ status: string; printer: string }>(
      `/records/${id}/print-report`,
      { printer: printer ?? null },
    ),
  sendReport: (id: number, confirmWithDues = false) =>
    c.post<{
      status: string; record_id: number;
      sent_to: string; had_dues: boolean;
    }>(`/records/${id}/send-report`, { confirm_with_dues: confirmWithDues }),
  // Manual edit — requires an owner's password. Only the provided fields change.
  // When `tests` is sent, total_charged is derived from the test costs.
  editRecord: (
    id: number,
    body: {
      owner_password: string;
      patient_name?: string | null;
      age?: string | null;
      sex?: string | null;
      ref_doctor?: string | null;
      date?: string | null;
      serial_no?: string | null;
      discount?: number | null;
      total_received?: number | null;
      total_charged?: number | null;
      tests?: { name: string; charge: number; sub_items?: string[] }[] | null;
    },
  ) => c.patch<RecordDetail>(`/records/${id}`, body),
  // Permanent delete — requires an owner's password.
  deleteRecord: (id: number, ownerPassword: string) =>
    c.post<{ status: string; record_id: number }>(
      `/records/${id}/delete`,
      { owner_password: ownerPassword },
    ),
});

// ── Stats / audit ──────────────────────────────────────────────────────────

export const statsApi = (c: ApiClient) => ({
  get: () => c.get<Stats>("/stats"),
});

export const auditApi = (c: ApiClient) => ({
  list: (opts: {
    actor_id?: string;
    entity_type?: string;
    entity_id?: string;
    limit?: number;
    offset?: number;
  } = {}) => {
    const params = new URLSearchParams();
    Object.entries(opts).forEach(([k, v]) => {
      if (v !== undefined && v !== null) params.set(k, String(v));
    });
    const qs = params.toString() ? `?${params.toString()}` : "";
    return c.get<AuditEntry[]>(`/audit${qs}`);
  },
});

// ── Reports (pending / mismatch) ───────────────────────────────────────────

export const reportsApi = (c: ApiClient) => ({
  pending:   () => c.get<PendingReport[]>("/reports/pending"),
  mismatch:  () => c.get<PendingReport[]>("/reports/mismatch"),
  stuck:     () => c.get<PendingReport[]>("/reports/stuck"),
  retryPending: () =>
    c.post<{ status: string }>("/reports/retry-pending"),
  retryOne: (pendingId: number) =>
    c.post<{ status: string; result: string }>(`/reports/${pendingId}/retry`),
  assign: (pendingId: number, recordId: number) =>
    c.post<{ status: string; record_id: number }>(
      `/reports/${pendingId}/assign/${recordId}`,
    ),
  discard: (pendingId: number) =>
    c.del<{ status: string }>(`/reports/${pendingId}`),
});

// ── Users / agent keys / backups (owner only) ──────────────────────────────

export const usersApi = (c: ApiClient) => ({
  list: () => c.get<User[]>("/users"),
  create: (body: {
    username: string;
    password: string;
    role: "owner" | "staff";
    full_name?: string;
  }) => c.post<User>("/users", body),
  update: (
    id: number,
    body: {
      role?: "owner" | "staff";
      full_name?: string;
      active?: boolean;
      password?: string;
    },
  ) => c.put<{ status: string }>(`/users/${id}`, body),
});

export const agentKeysApi = (c: ApiClient) => ({
  list: () => c.get<{
    id: number; agent_id: string; description: string | null;
    active: number; created_at: string;
    last_seen_at: string | null; last_seen_ip: string | null;
  }[]>("/agent-keys"),
  create: (agent_id: string, description?: string) =>
    c.post<{ agent_id: string; api_key: string; warning: string }>(
      "/agent-keys",
      { agent_id, description },
    ),
  revoke: (agent_id: string) =>
    c.del<{ status: string }>(`/agent-keys/${agent_id}`),
});

// ── Agent health / stuck items (owner only) ────────────────────────────────

export interface AgentFailureItem {
  id?: number;          // outbound-queue items
  name?: string;        // failed/ files
  kind?: string;        // report | bill | contact | sync
  label?: string;       // human-readable description (queue items)
  endpoint?: string;
  attempts?: number;
  last_error?: string;  // queue items
  reason?: string;      // failed/ files
  created_at?: string;
  age_seconds?: number;
}

export interface AgentHealth {
  agent_id: string;
  description: string | null;
  last_seen_at: string | null;
  reported_at: string | null;
  queue_failed: AgentFailureItem[];
  booking_failed: AgentFailureItem[];
  report_failed: AgentFailureItem[];
}

export type AgentFailureType = "queue" | "booking_failed" | "report_failed";

export const agentHealthApi = (c: ApiClient) => ({
  list: () => c.get<AgentHealth[]>("/agents/health"),
  // Delete a stuck item so the agent stops retrying it (owner only).
  cancel: (agentId: string, itemType: AgentFailureType, itemId: string | number) =>
    c.post<{ status: string }>(
      `/agents/${encodeURIComponent(agentId)}/failures/cancel`,
      { item_type: itemType, item_id: String(itemId) },
    ),
});

export const backupApi = (c: ApiClient) => ({
  run: () => c.post<{ status: string; message: string }>("/backup"),
  list: () => c.get<Array<{
    timestamp: string;
    label: string;
    db_file: string;
    salt_file: string;
    has_salt: boolean;
    db_size_kb: number;
  }>>("/backups"),
  restore: (timestamp: string) =>
    c.post<{ status: string; restored_from: string }>(`/restore/${timestamp}`),
});

// ── Config (owner only) ────────────────────────────────────────────────────

export const configApi = (c: ApiClient) => ({
  get:    () => c.get<Record<string, unknown>>("/config"),
  update: (body: Record<string, unknown>) =>
    c.put<{ status: string; updated: string[] }>("/config", body),
});
