// Shared TypeScript types — match the FastAPI backend schema.
// Used by both web and mobile apps.

export type UserRole = "owner" | "staff";

export interface User {
  id: number;
  username: string;
  role: UserRole;
  full_name: string | null;
  last_login_at?: string | null;
}

export interface LoginResponse {
  access_token: string;
  refresh_token: string;
  token_type: string;
  user: User;
}

export interface RefreshResponse {
  access_token: string;
  token_type: string;
}

// ── Records ────────────────────────────────────────────────────────────────

export interface RecordSummary {
  id: number;
  patient_id: string | null;
  patient_name: string | null;
  serial_no: string | null;
  date: string | null;
  paid_status: string | null;
  total_charged: number;
  discount?: number;          // payable = total_charged − discount
  balance: number;
  phone_number: string | null;
  whatsapp_flag: number;
  expected_report_time: string | null;
  report_ready: number;
  report_uploaded_at: string | null;
  report_sent: number;
  report_sent_at: string | null;
  created_at: string;
  updated_at: string;
}

export interface TestLine {
  name: string;
  charge: number;
  sub_items?: string[];
}

export interface RecordDetail {
  id?: number;
  patient_id?: string | null;
  patient_name?: string | null;
  serial_no?: string | null;
  date?: string | null;
  time?: string | null;
  age?: string | null;
  sex?: string | null;
  ref_doctor?: string | null;
  tests?: TestLine[];
  total_charged?: number;
  discount?: number;
  total_received?: number;
  balance?: number;
  paid_status?: string | null;
  table_total?: number;
  // Plaintext meta merged in by get_record
  phone_number?: string | null;
  whatsapp_flag?: boolean;
  expected_report_time?: string | null;
  contact_added_at?: string | null;
  contact_added_by?: string | null;
  report_ready?: boolean;
  report_path?: string | null;
  report_uploaded_at?: string | null;
  report_uploaded_by?: string | null;
  report_sent?: boolean;
  report_sent_at?: string | null;
  report_sent_by?: string | null;
  created_at?: string;
  updated_at?: string;
  // History-only fields
  _version?: number;
  _recorded_at?: string;
}

export interface RecordsListResponse {
  total: number;
  limit: number;
  offset: number;
  records: RecordSummary[];
}

// ── Stats / Audit ──────────────────────────────────────────────────────────

export interface RevenuePoint {
  date: string;        // ISO YYYY-MM-DD
  revenue: number;
  bookings: number;
}

export interface Stats {
  total_records: number;
  total_revenue: number;     // payable = total_charged − discount
  total_collected: number;   // actually received so far
  total_discount: number;    // total discounts given
  total_charged: number;     // gross, before discount
  total_due: number;
  due_count: number;
  today_records: number;
  today_revenue: number;     // payable billed today
  reports_ready: number;
  reports_pending: number;
  reports_mismatch: number;
  reports_stuck: number;       // auto-retry gave up — needs owner Retry/Delete
  reports_sent_today: number;
  // Business metrics
  avg_bill_value: number;    // average payable per bill
  collection_rate: number;   // collected ÷ payable, 0..1
  dues_0_7: number;
  dues_8_30: number;
  dues_30_plus: number;
  revenue_series: RevenuePoint[];
}

export interface AuditEntry {
  id: number;
  timestamp: string;
  actor_type: "user" | "agent" | "system";
  actor_id: string;
  actor_name: string | null;
  action: string;
  entity_type: string | null;
  entity_id: string | null;
  details: string | null;
  ip_address: string | null;
}

// ── Pending / Mismatch reports ─────────────────────────────────────────────

export interface PendingReport {
  id: number;
  patient_id: string;
  patient_name: string | null;
  age: string | null;
  gender: string | null;
  file_path: string;
  agent_id: string | null;
  first_received: string;
  last_attempt: string | null;
  attempts: number;
  status:
    | "pending"
    | "mismatch"
    | "stuck"
    | "matched"
    | "matched_manual"
    | "expired"
    | "missing_file"
    | "discarded";
}
