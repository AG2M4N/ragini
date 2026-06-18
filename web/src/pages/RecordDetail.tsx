import { useState, useEffect } from "react";
import { useParams, useNavigate } from "react-router-dom";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { RecordDetail as RecordDetailT } from "@ragini/shared";

import { api, recordsClient } from "@/auth/api";
import Badge from "@/components/Badge";
import { downloadBlob, shareBlob, viewBlob } from "@/utils/pdf";

export default function RecordDetail() {
  const { id } = useParams<{ id: string }>();
  const recordId = Number(id);
  const nav = useNavigate();
  const qc  = useQueryClient();

  const detailQ = useQuery({
    queryKey: ["record-detail", recordId],
    queryFn:  () => recordsClient.detail(recordId),
    enabled:  !Number.isNaN(recordId),
    refetchInterval: 5000,            // live — reflect report/payment changes without a refresh
  });
  const historyQ = useQuery({
    queryKey: ["record-history", recordId],
    queryFn:  () => recordsClient.history(recordId),
    enabled:  !Number.isNaN(recordId),
  });

  if (Number.isNaN(recordId)) {
    return <div className="p-8 text-danger">Invalid record id.</div>;
  }
  if (detailQ.isLoading) {
    return <div className="p-8 text-paper-dim">Loading record…</div>;
  }
  if (detailQ.isError) {
    return (
      <div className="p-8 text-danger">
        Failed to load record: {(detailQ.error as Error).message}
      </div>
    );
  }
  const d = detailQ.data!;
  const balance = d.balance ?? 0;

  return (
    <>
      <div className="pagehead">
        <div className="flex flex-col gap-1">
          <div
            className="lnk text-[12px]"
            onClick={() => nav(-1)}
          >
            ← Records
          </div>
          <h1>{d.patient_name || "—"}</h1>
        </div>
        <div className="flex gap-2 flex-wrap">
          <Badge tone={balance === 0 ? "good" : "bad"} dot>
            {balance === 0 ? "Paid" : `Due ${rupeeShort(balance)}`}
          </Badge>
          {d.report_sent ? (
            <Badge tone="info" dot>Report Sent</Badge>
          ) : d.report_ready ? (
            <Badge tone="accent" dot>Report Ready</Badge>
          ) : (
            <Badge tone="neutral" dot>Report Pending</Badge>
          )}
          {d.whatsapp_flag && <Badge tone="ghost">via WhatsApp</Badge>}
        </div>
      </div>

      <div className="page">
        <div className="grid gap-4 lg:gap-5 grid-cols-1 lg:grid-cols-[1.5fr_1fr]">
          {/* Left column */}
          <div className="flex flex-col gap-4">
            <PatientCard d={d} />
            <TestsCard d={d} />
            <FinancialCard d={d} />
          </div>

          {/* Right column */}
          <div className="flex flex-col gap-4">
            <ContactCard
              recordId={recordId}
              d={d}
              onSaved={() => {
                qc.invalidateQueries({ queryKey: ["record-detail", recordId] });
                qc.invalidateQueries({ queryKey: ["records"] });
              }}
            />
            <BillCard recordId={recordId} d={d} />
            <ReportCard
              recordId={recordId}
              d={d}
              onSent={() => {
                qc.invalidateQueries({ queryKey: ["record-detail", recordId] });
                qc.invalidateQueries({ queryKey: ["records"] });
                qc.invalidateQueries({ queryKey: ["stats"] });
              }}
            />
            <HistoryCard history={historyQ.data ?? []} loading={historyQ.isLoading} />
            <ManageCard
              recordId={recordId}
              d={d}
              onChanged={() => {
                qc.invalidateQueries({ queryKey: ["record-detail", recordId] });
                qc.invalidateQueries({ queryKey: ["records"] });
                qc.invalidateQueries({ queryKey: ["stats"] });
              }}
              onDeleted={() => nav("/records")}
            />
          </div>
        </div>
      </div>
    </>
  );
}

// ── Patient ────────────────────────────────────────────────────────────────

function PatientCard({ d }: { d: RecordDetailT }) {
  return (
    <div className="card">
      <div className="flex items-center gap-4">
        <div className="avatar avatar-lg">{initials(d.patient_name)}</div>
        <div className="min-w-0 flex-1">
          <div className="font-serif text-[22px]" style={{ letterSpacing: "-0.01em" }}>
            {d.patient_name || "—"}
          </div>
          <div className="text-paper-mute text-[12px] mt-1 mono">
            {d.patient_id || "—"} · {d.date} · Sl# {d.serial_no} · {d.time}
          </div>
        </div>
      </div>
      <div className="dot-rule my-4" />
      <div className="grid gap-2 grid-cols-2">
        <KV k="Age / Sex" v={`${d.age || "—"} · ${d.sex || "—"}`} />
        <KV k="Ref. doctor" v={d.ref_doctor || "—"} />
      </div>
    </div>
  );
}

function KV({ k, v }: { k: string; v: React.ReactNode }) {
  return (
    <div>
      <div className="text-paper-mute text-[11px] uppercase tracking-wider">{k}</div>
      <div className="text-[13px] mt-0.5">{v}</div>
    </div>
  );
}

// ── Tests ──────────────────────────────────────────────────────────────────

function TestsCard({ d }: { d: RecordDetailT }) {
  const tests = d.tests || [];
  if (tests.length === 0) {
    return <div className="card text-paper-dim text-[13px]">No tests recorded.</div>;
  }
  return (
    <div className="card-flush">
      <div className="card-h">
        <h3>Tests</h3>
        <span className="text-paper-mute text-[11.5px]">{tests.length} item{tests.length === 1 ? "" : "s"}</span>
      </div>
      <div className="card-b">
        <ul className="divide-y divide-line">
          {tests.map((t, i) => (
            <li key={i} className="flex justify-between gap-4 py-3 first:pt-0 last:pb-0">
              <div className="min-w-0">
                <div className="text-[14px]">{t.name}</div>
                {t.sub_items && t.sub_items.length > 0 && (
                  <div className="text-paper-mute text-[11.5px] mt-1">
                    {t.sub_items.join("  ·  ")}
                  </div>
                )}
              </div>
              <div className="tnum text-paper-2 shrink-0">{rupeeShort(t.charge)}</div>
            </li>
          ))}
        </ul>
      </div>
    </div>
  );
}

// ── Financial summary ─────────────────────────────────────────────────────

function FinancialCard({ d }: { d: RecordDetailT }) {
  const charged = d.total_charged || 0;
  const discount = d.discount || 0;
  const net = charged - discount;
  const received = d.total_received || 0;
  const balance = d.balance || 0;
  return (
    <div className="card">
      <div className="uppercase-label mb-3">Financial summary</div>

      <div className="kv"><span className="k">Total charged</span>
                          <span className="v">{rupeeShort(charged)}</span></div>
      {discount > 0 && (
        <>
          <div className="kv"><span className="k">Discount</span>
                              <span className="v" style={{ color: "var(--tw-prose-warning, #d6a851)" }}>
                                − {rupeeShort(discount)}
                              </span></div>
          <div className="kv"><span className="k">Payable</span>
                              <span className="v">{rupeeShort(net)}</span></div>
        </>
      )}
      <div className="kv"><span className="k">Received</span>
                          <span className="v">{rupeeShort(received)}</span></div>
      <div className="kv kv-total">
        <span className="k">Balance</span>
        <span className="v" style={{ color: balance > 0 ? "#d8654a" : "#86b89c" }}>
          {rupeeShort(balance)}
        </span>
      </div>
    </div>
  );
}

// ── Contact ────────────────────────────────────────────────────────────────

function ContactCard({
  recordId, d, onSaved,
}: { recordId: number; d: RecordDetailT; onSaved: () => void }) {
  const [editing, setEditing] = useState(false);
  const [phone,    setPhone]    = useState("");
  const [whatsapp, setWhatsapp] = useState(true);
  const [time,     setTime]     = useState("");

  useEffect(() => {
    setPhone(d.phone_number ?? "");
    setWhatsapp(d.whatsapp_flag ?? true);
    setTime(d.expected_report_time ?? "");
  }, [d.phone_number, d.whatsapp_flag, d.expected_report_time]);

  const save = useMutation({
    mutationFn: () => recordsClient.updateContact(recordId, {
      phone_number:         phone.trim() || null,
      whatsapp_flag:        whatsapp,
      expected_report_time: time.trim() || null,
    }),
    onSuccess: () => { setEditing(false); onSaved(); },
  });

  return (
    <div className="card-flush">
      <div className="card-h">
        <h3>Contact</h3>
        {!editing && (
          <span className="lnk text-[12px]" onClick={() => setEditing(true)}>
            Edit
          </span>
        )}
      </div>
      <div className="card-b">
        {!editing ? (
          <div className="flex flex-col gap-2 text-[13px]">
            <Row k="Phone" v={d.phone_number || <em className="text-paper-mute not-italic">—</em>} />
            <Row k="WhatsApp" v={d.whatsapp_flag ? "Yes" : "No"} />
            <Row k="Report time" v={d.expected_report_time || <em className="text-paper-mute not-italic">—</em>} />
          </div>
        ) : (
          <div className="flex flex-col gap-3">
            <div className="field">
              <label className="field-label">Phone number</label>
              <input className="input" value={phone}
                      onChange={(e) => setPhone(e.target.value)} />
            </div>
            <div className="field">
              <label className="field-label">Expected report time</label>
              <input className="input" value={time}
                      onChange={(e) => setTime(e.target.value)}
                      placeholder="e.g. 5:00 PM today" />
            </div>
            <label className="flex items-center gap-2 text-[13px]">
              <span
                className={`switch ${whatsapp ? "switch-on" : ""}`}
                onClick={() => setWhatsapp(!whatsapp)}
                role="switch"
                aria-checked={whatsapp}
              />
              Send report via WhatsApp
            </label>
            {save.isError && (
              <div className="callout callout-bad">{(save.error as Error).message}</div>
            )}
            <div className="flex gap-2 pt-1">
              <button
                className="btn-primary flex-1"
                onClick={() => save.mutate()}
                disabled={save.isPending}
              >
                {save.isPending ? "Saving…" : "Save"}
              </button>
              <button className="btn-ghost" onClick={() => setEditing(false)}>
                Cancel
              </button>
            </div>
          </div>
        )}
      </div>
    </div>
  );
}

function Row({ k, v }: { k: string; v: React.ReactNode }) {
  return (
    <div className="flex items-start">
      <div className="w-24 shrink-0 text-paper-mute text-[12px]">{k}</div>
      <div className="text-[13px] flex-1">{v}</div>
    </div>
  );
}

// ── Bill card: thermal print + view / share / download ─────────────────────

function BillCard({ recordId, d }: { recordId: number; d: RecordDetailT }) {
  const [busy, setBusy] = useState<null | "print" | "view" | "share" | "download">(null);
  const [msg,  setMsg]  = useState<{ kind: "ok" | "bad"; text: string } | null>(null);

  const fileName = `bill_${d.patient_name?.replace(/\s+/g, "_") || recordId}.pdf`;

  async function fetchBlob(): Promise<Blob> {
    const r = await api.raw(`/records/${recordId}/bill.pdf`);
    if (!r.ok) {
      if (r.status === 404) throw new Error("Record not found.");
      throw new Error(`Could not render bill (HTTP ${r.status}).`);
    }
    return r.blob();
  }

  async function runBlob(kind: "view" | "share" | "download") {
    setBusy(kind); setMsg(null);
    try {
      const blob = await fetchBlob();
      if (kind === "view") viewBlob(blob);
      else if (kind === "download") downloadBlob(blob, fileName);
      else {
        const how = await shareBlob(blob, fileName, `Bill for ${d.patient_name || "patient"}`);
        if (how === "downloaded") {
          setMsg({ kind: "ok", text: "Sharing isn't supported here — the bill was downloaded instead." });
        }
      }
    } catch (e) {
      setMsg({ kind: "bad", text: e instanceof Error ? e.message : String(e) });
    } finally {
      setBusy(null);
    }
  }

  async function print() {
    setBusy("print"); setMsg(null);
    try {
      const res = await recordsClient.printBill(recordId);
      setMsg({ kind: "ok", text: `Sent to the thermal printer (${res.printer.replace(/^https?:\/\//, "")}).` });
    } catch (e) {
      setMsg({ kind: "bad", text: e instanceof Error ? e.message : String(e) });
    } finally {
      setBusy(null);
    }
  }

  return (
    <div className="card-flush">
      <div className="card-h">
        <h3>Booking bill</h3>
        <span className="text-paper-mute text-[11.5px]">Thermal receipt</span>
      </div>
      <div className="card-b">
        <button
          className="btn-primary btn-lg w-full"
          style={{ height: 44 }}
          onClick={print}
          disabled={busy !== null}
        >
          <svg className="i" viewBox="0 0 16 16" fill="none" stroke="currentColor"
                strokeWidth="1.5" strokeLinejoin="round">
            <path d="M4 6V2h8v4M4 12H3a1 1 0 01-1-1V7a1 1 0 011-1h10a1 1 0 011 1v4a1 1 0 01-1 1h-1M4 10h8v4H4z"/>
          </svg>
          {busy === "print" ? "Printing…" : "Print on thermal printer"}
        </button>

        <div className="grid grid-cols-3 gap-2 mt-2">
          <button className="btn-ghost" onClick={() => runBlob("view")} disabled={busy !== null}>
            {busy === "view" ? "Opening…" : "View"}
          </button>
          <button className="btn-ghost" onClick={() => runBlob("share")} disabled={busy !== null}>
            {busy === "share" ? "Sharing…" : "Share"}
          </button>
          <button className="btn-ghost" onClick={() => runBlob("download")} disabled={busy !== null}>
            {busy === "download" ? "…" : "Download"}
          </button>
        </div>

        {msg && (
          <div className={`callout mt-3 ${msg.kind === "ok" ? "callout-good" : "callout-bad"}`}>
            {msg.text}
          </div>
        )}
      </div>
    </div>
  );
}

// ── Report card + WhatsApp send + dues confirm ─────────────────────────────

function ReportCard({
  recordId, d, onSent,
}: { recordId: number; d: RecordDetailT; onSent: () => void }) {
  const [busy,           setBusy]           = useState<null | "view" | "share" | "download">(null);
  const [error,          setError]          = useState<string | null>(null);
  const [showDuesModal,  setShowDuesModal]  = useState(false);

  const sendMut = useMutation({
    mutationFn: (force: boolean) => recordsClient.sendReport(recordId, force),
    onSuccess:  () => { setShowDuesModal(false); onSent(); },
  });

  async function fetchBlob(): Promise<Blob> {
    const r = await api.raw(`/records/${recordId}/report`);
    if (!r.ok) {
      if (r.status === 404) throw new Error("Report is not available yet.");
      if (r.status === 410) throw new Error("Report file no longer exists.");
      throw new Error(`Could not fetch report (HTTP ${r.status}).`);
    }
    return r.blob();
  }

  const fileName = `report_${d.patient_name?.replace(/\s+/g, "_") || recordId}.pdf`;

  async function runBlob(kind: "view" | "share" | "download") {
    setBusy(kind); setError(null);
    try {
      const blob = await fetchBlob();
      if (kind === "view") viewBlob(blob);
      else if (kind === "download") downloadBlob(blob, fileName);
      else {
        const how = await shareBlob(blob, fileName, `Report for ${d.patient_name || "patient"}`);
        if (how === "downloaded") {
          setError("Sharing isn't supported here — the report was downloaded instead.");
        }
      }
    } catch (e) {
      setError(e instanceof Error ? e.message : String(e));
    } finally {
      setBusy(null);
    }
  }

  const balance     = d.balance ?? 0;
  const hasDues     = balance > 0;
  const hasPhone    = !!d.phone_number;
  const canSend     = !!d.report_ready && !d.report_sent && hasPhone;

  function onSendClick() {
    if (hasDues) setShowDuesModal(true);
    else         sendMut.mutate(false);
  }

  return (
    <>
      <div className="card-flush">
        <div className="card-h">
          <h3>Report</h3>
          {d.report_ready && !d.report_sent && (
            <Badge tone="accent" dot>Ready to send</Badge>
          )}
        </div>
        <div className="card-b">
          {d.report_ready ? (
            <>
              <div className="flex flex-col gap-2 text-[13px] mb-3">
                <Row
                  k="Status"
                  v={d.report_sent
                      ? <Badge tone="info" dot>Sent</Badge>
                      : <Badge tone="good" dot>Ready</Badge>}
                />
                <Row k="Uploaded" v={d.report_uploaded_at || "—"} />
                {d.report_sent && <Row k="Sent at" v={d.report_sent_at || "—"} />}
              </div>

              {!d.report_sent && (
                <button
                  className="btn-primary btn-lg w-full"
                  style={{ height: 44 }}
                  onClick={onSendClick}
                  disabled={!canSend || sendMut.isPending}
                  title={!hasPhone ? "Add a phone number first" : undefined}
                >
                  <svg className="i" viewBox="0 0 16 16" fill="none" stroke="currentColor"
                        strokeWidth="1.5" strokeLinejoin="round">
                    <path d="M14 2L2 7l5 2 2 5z"/>
                  </svg>
                  {sendMut.isPending
                    ? "Sending…"
                    : hasPhone ? "Send via WhatsApp" : "Add contact to send"}
                </button>
              )}

              <div className="text-[11px] text-paper-mute mt-3 mb-1">
                Branded copy (with letterhead) — view, share or download:
              </div>
              <div className="grid grid-cols-3 gap-2">
                <button className="btn-ghost" onClick={() => runBlob("view")} disabled={busy !== null}>
                  {busy === "view" ? "Opening…" : "View"}
                </button>
                <button className="btn-ghost" onClick={() => runBlob("share")} disabled={busy !== null}>
                  {busy === "share" ? "Sharing…" : "Share"}
                </button>
                <button className="btn-ghost" onClick={() => runBlob("download")} disabled={busy !== null}>
                  {busy === "download" ? "…" : "Download"}
                </button>
              </div>

              <ReportPrintRow recordId={recordId} />

              {sendMut.isError && (
                <div className="callout callout-bad mt-3">
                  {(sendMut.error as Error).message}
                </div>
              )}
              {error && <div className="callout callout-bad mt-3">{error}</div>}
            </>
          ) : (
            <div className="text-paper-dim text-[13px]">
              Report not yet uploaded. It will appear here as soon as the lab generates it.
            </div>
          )}
        </div>
      </div>

      {showDuesModal && (
        <DuesConfirm
          balance={balance}
          patientName={d.patient_name ?? ""}
          phone={d.phone_number ?? ""}
          onCancel={() => setShowDuesModal(false)}
          onConfirm={() => sendMut.mutate(true)}
          busy={sendMut.isPending}
          error={sendMut.isError ? (sendMut.error as Error).message : null}
        />
      )}
    </>
  );
}

// Print the RAW (un-branded) report on a clinic document printer. The clinic
// prints onto its own letterhead, so this copy must NOT carry the overlay.
function ReportPrintRow({ recordId }: { recordId: number }) {
  const printersQ = useQuery({
    queryKey: ["report-printers"],
    queryFn:  () => recordsClient.reportPrinters(),
    staleTime: 60_000,
  });
  const printers = printersQ.data?.printers ?? [];

  const [printer, setPrinter] = useState<string>(
    () => localStorage.getItem("ragini.reportPrinter") || "",
  );
  // Default to the first printer once the list loads (or if the saved one is gone)
  useEffect(() => {
    if (printers.length && (!printer || !printers.includes(printer))) {
      setPrinter(printers[0]);
    }
  }, [printers]); // eslint-disable-line react-hooks/exhaustive-deps

  const [busy, setBusy] = useState(false);
  const [msg,  setMsg]  = useState<{ kind: "ok" | "bad"; text: string } | null>(null);

  async function print() {
    setBusy(true); setMsg(null);
    try {
      const res = await recordsClient.printReport(recordId, printer || undefined);
      if (printer) localStorage.setItem("ragini.reportPrinter", printer);
      setMsg({ kind: "ok", text: `Sent to ${res.printer} — printing without branding.` });
    } catch (e) {
      setMsg({ kind: "bad", text: e instanceof Error ? e.message : String(e) });
    } finally {
      setBusy(false);
    }
  }

  if (printersQ.isLoading) return null;
  if (printers.length === 0) {
    return (
      <div className="callout callout-info mt-3 text-[12px]">
        No report printer configured. Add one under <span className="mono">report_print_agents</span> in
        the server config to print here.
      </div>
    );
  }

  return (
    <div className="mt-4 pt-3" style={{ borderTop: "1px solid rgba(245, 238, 220, 0.07)" }}>
      <div className="text-[11px] text-paper-mute mb-1.5">
        Print on the clinic printer (no branding — for letterhead paper):
      </div>
      <div className="flex gap-2">
        {printers.length > 1 && (
          <select
            className="input"
            style={{ maxWidth: 190 }}
            value={printer}
            onChange={(e) => setPrinter(e.target.value)}
          >
            {printers.map((p) => <option key={p} value={p}>{p}</option>)}
          </select>
        )}
        <button className="btn flex-1" onClick={print} disabled={busy}>
          <svg className="i" viewBox="0 0 16 16" fill="none" stroke="currentColor"
                strokeWidth="1.5" strokeLinejoin="round">
            <path d="M4 6V2h8v4M4 12H3a1 1 0 01-1-1V7a1 1 0 011-1h10a1 1 0 011 1v4a1 1 0 01-1 1h-1M4 10h8v4H4z"/>
          </svg>
          {busy ? "Printing…" : printers.length > 1 ? "Print report" : `Print report · ${printers[0]}`}
        </button>
      </div>
      {msg && (
        <div className={`callout mt-2 ${msg.kind === "ok" ? "callout-good" : "callout-bad"}`}>
          {msg.text}
        </div>
      )}
    </div>
  );
}

function DuesConfirm({
  balance, patientName, phone, onCancel, onConfirm, busy, error,
}: {
  balance: number; patientName: string; phone: string;
  onCancel: () => void; onConfirm: () => void;
  busy: boolean; error: string | null;
}) {
  return (
    <div
      className="fixed inset-0 z-50 grid place-items-center p-6"
      style={{ background: "rgba(8, 7, 5, 0.65)", backdropFilter: "blur(4px)" }}
      onClick={onCancel}
    >
      <div className="card" style={{ maxWidth: 460, width: "100%" }} onClick={(e) => e.stopPropagation()}>
        <div className="callout callout-warn mb-3">
          ⚠ Patient has outstanding dues
        </div>
        <div className="font-serif text-[20px]">{patientName}</div>
        <div className="text-paper-dim text-[13px] mt-2">
          Outstanding balance of <span className="text-danger font-medium">{rupeeShort(balance)}</span>.
          The report will be sent via WhatsApp to <span className="mono">{phone}</span>.
        </div>

        {error && <div className="callout callout-bad mt-3">{error}</div>}

        <div className="flex gap-2 justify-end mt-4">
          <button className="btn-ghost" onClick={onCancel}>Cancel</button>
          <button className="btn-primary" onClick={onConfirm} disabled={busy}>
            {busy ? "Sending…" : "Send anyway"}
          </button>
        </div>
      </div>
    </div>
  );
}

// ── Version history ──────────────────────────────────────────────────────

function HistoryCard({ history, loading }: { history: RecordDetailT[]; loading: boolean }) {
  if (loading) {
    return <div className="card text-paper-dim text-[13px]">Loading history…</div>;
  }
  if (history.length === 0) {
    return (
      <div className="card text-paper-dim text-[13px]">
        No prior versions — this record has never been updated.
      </div>
    );
  }
  const sorted = [...history].sort((a, b) => (b._version ?? 0) - (a._version ?? 0));
  return (
    <div className="card">
      <div className="uppercase-label mb-3">Version history</div>
      <div className="tline">
        {sorted.map((v) => (
          <div key={v._version} className="tline-item">
            <div className="when">
              v{v._version} · superseded {v._recorded_at}
            </div>
            <div className="what mt-1">
              charged {rupeeShort(v.total_charged || 0)} · balance{" "}
              <span style={{ color: (v.balance || 0) > 0 ? "#d8654a" : "#86b89c" }}>
                {rupeeShort(v.balance || 0)}
              </span>
            </div>
            <div className="text-[11.5px] text-paper-mute mt-0.5">{v.paid_status}</div>
          </div>
        ))}
      </div>
    </div>
  );
}

// ── Manage: owner-gated manual edit / delete ───────────────────────────────

function Overlay({ children, onClose }: { children: React.ReactNode; onClose: () => void }) {
  return (
    <div
      className="fixed inset-0 z-50 grid place-items-center p-6"
      style={{ background: "rgba(8, 7, 5, 0.65)", backdropFilter: "blur(4px)" }}
      onClick={onClose}
    >
      {children}
    </div>
  );
}

function Field({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <div className="field">
      <label className="field-label">{label}</label>
      {children}
    </div>
  );
}

function ManageCard({
  recordId, d, onChanged, onDeleted,
}: {
  recordId: number; d: RecordDetailT; onChanged: () => void; onDeleted: () => void;
}) {
  const [mode, setMode] = useState<null | "edit" | "delete">(null);
  return (
    <div className="card-flush">
      <div className="card-h"><h3>Manage record</h3></div>
      <div className="card-b">
        <div className="text-paper-mute text-[12px] mb-3">
          Manual corrections and deletion require the{" "}
          <span className="text-paper-2">owner’s password</span>.
        </div>
        <div className="grid grid-cols-2 gap-2">
          <button className="btn-ghost" onClick={() => setMode("edit")}>Edit details</button>
          <button className="btn-danger" onClick={() => setMode("delete")}>Delete record</button>
        </div>
      </div>

      {mode === "edit" && (
        <EditRecordModal
          recordId={recordId} d={d}
          onClose={() => setMode(null)}
          onSaved={() => { setMode(null); onChanged(); }}
        />
      )}
      {mode === "delete" && (
        <DeleteRecordModal
          recordId={recordId} d={d}
          onClose={() => setMode(null)}
          onDeleted={() => { setMode(null); onDeleted(); }}
        />
      )}
    </div>
  );
}

type TestRow = { name: string; charge: string; sub: string };

function EditRecordModal({
  recordId, d, onClose, onSaved,
}: { recordId: number; d: RecordDetailT; onClose: () => void; onSaved: () => void }) {
  const [name,     setName]     = useState(d.patient_name ?? "");
  const [age,      setAge]      = useState(d.age ?? "");
  const [sex,      setSex]      = useState(d.sex ?? "");
  const [ref,      setRef]      = useState(d.ref_doctor ?? "");
  const [date,     setDate]     = useState(d.date ?? "");
  const [serial,   setSerial]   = useState(String(d.serial_no ?? ""));
  const [discount, setDiscount] = useState(String(d.discount ?? 0));
  const [received, setReceived] = useState(String(d.total_received ?? 0));
  const [tests,    setTests]    = useState<TestRow[]>(
    () => (d.tests ?? []).map((t) => ({
      name: t.name ?? "", charge: String(t.charge ?? 0),
      sub: (t.sub_items ?? []).join(", "),
    })),
  );
  const [pw, setPw] = useState("");

  const num = (s: string) => Number(s) || 0;
  const charged = tests.reduce((s, t) => s + num(t.charge), 0);
  const balance = Math.max(0, charged - num(discount) - num(received));

  const patchTest = (i: number, patch: Partial<TestRow>) =>
    setTests((ts) => ts.map((t, j) => (j === i ? { ...t, ...patch } : t)));
  const addTest = () => setTests((ts) => [...ts, { name: "", charge: "0", sub: "" }]);
  const removeTest = (i: number) => setTests((ts) => ts.filter((_, j) => j !== i));

  const save = useMutation({
    mutationFn: () => recordsClient.editRecord(recordId, {
      owner_password: pw,
      patient_name: name, age, sex, ref_doctor: ref, date, serial_no: serial,
      discount: num(discount), total_received: num(received),
      tests: tests.filter((t) => t.name.trim()).map((t) => ({
        name: t.name.trim(), charge: num(t.charge),
        sub_items: t.sub.split(",").map((s) => s.trim()).filter(Boolean),
      })),
    }),
    onSuccess: onSaved,
  });

  return (
    <Overlay onClose={onClose}>
      <div className="card" style={{ maxWidth: 560, width: "100%", maxHeight: "85vh", overflowY: "auto" }}
           onClick={(e) => e.stopPropagation()}>
        <div className="font-serif text-[20px]">Edit record</div>
        <div className="text-paper-mute text-[12px] mt-1 mb-3">
          Total charged is the sum of the test costs; balance &amp; paid status recompute automatically.
        </div>

        <div className="grid grid-cols-2 gap-3">
          <Field label="Patient name"><input className="input" value={name} onChange={(e) => setName(e.target.value)} /></Field>
          <Field label="Ref. doctor"><input className="input" value={ref} onChange={(e) => setRef(e.target.value)} /></Field>
          <Field label="Age"><input className="input" value={age} onChange={(e) => setAge(e.target.value)} /></Field>
          <Field label="Sex"><input className="input" value={sex} onChange={(e) => setSex(e.target.value)} /></Field>
          <Field label="Date"><input className="input" value={date} onChange={(e) => setDate(e.target.value)} /></Field>
          <Field label="Serial no"><input className="input" value={serial} onChange={(e) => setSerial(e.target.value)} /></Field>
        </div>

        {/* Tests editor — name, cost, optional sub-items; add / remove rows */}
        <div className="field mt-3">
          <label className="field-label">Tests &amp; charges</label>
          <div className="flex flex-col gap-2">
            {tests.map((t, i) => (
              <div key={i} className="flex flex-col gap-1.5 p-2 rounded-md"
                   style={{ border: "1px solid rgba(245,238,220,0.10)" }}>
                <div className="flex gap-2 items-center">
                  <input className="input flex-1" placeholder="Test name" value={t.name}
                         onChange={(e) => patchTest(i, { name: e.target.value })} />
                  <input className="input" style={{ width: 88 }} inputMode="numeric" placeholder="₹"
                         value={t.charge} onChange={(e) => patchTest(i, { charge: e.target.value })} />
                  <button className="btn-danger btn-sm" title="Remove test" onClick={() => removeTest(i)}>✕</button>
                </div>
                <input className="input" placeholder="sub-items (comma separated, optional)"
                       value={t.sub} onChange={(e) => patchTest(i, { sub: e.target.value })}
                       style={{ height: 32, fontSize: 12 }} />
              </div>
            ))}
            <button className="btn-ghost btn-sm self-start" onClick={addTest}>+ Add test</button>
          </div>
        </div>

        <div className="grid grid-cols-2 gap-3 mt-3">
          <Field label="Discount"><input className="input" inputMode="numeric" value={discount} onChange={(e) => setDiscount(e.target.value)} /></Field>
          <Field label="Received"><input className="input" inputMode="numeric" value={received} onChange={(e) => setReceived(e.target.value)} /></Field>
          <Field label="Total charged (auto)">
            <input className="input" disabled value={`₹${charged.toLocaleString("en-IN")}`} />
          </Field>
          <Field label="Balance (auto)">
            <input className="input" disabled value={`₹${balance.toLocaleString("en-IN")}`}
                   style={{ color: balance > 0 ? "#d8654a" : "#86b89c" }} />
          </Field>
        </div>

        <div className="dot-rule my-4" />
        <Field label="Owner password">
          <input className="input" type="password" value={pw}
                 onChange={(e) => setPw(e.target.value)} placeholder="Required to save changes" />
        </Field>

        {save.isError && <div className="callout callout-bad mt-3">{(save.error as Error).message}</div>}

        <div className="flex gap-2 justify-end mt-4">
          <button className="btn-ghost" onClick={onClose}>Cancel</button>
          <button className="btn-primary" onClick={() => save.mutate()} disabled={!pw || save.isPending}>
            {save.isPending ? "Saving…" : "Save changes"}
          </button>
        </div>
      </div>
    </Overlay>
  );
}

function DeleteRecordModal({
  recordId, d, onClose, onDeleted,
}: { recordId: number; d: RecordDetailT; onClose: () => void; onDeleted: () => void }) {
  const [pw, setPw] = useState("");
  const del = useMutation({
    mutationFn: () => recordsClient.deleteRecord(recordId, pw),
    onSuccess: onDeleted,
  });

  return (
    <Overlay onClose={onClose}>
      <div className="card" style={{ maxWidth: 460, width: "100%" }} onClick={(e) => e.stopPropagation()}>
        <div className="callout callout-bad mb-3">⚠ This permanently deletes the record</div>
        <div className="font-serif text-[20px]">{d.patient_name || "—"}</div>
        <div className="text-paper-dim text-[13px] mt-2">
          <span className="mono">{d.patient_id}</span> · {d.date} · charged{" "}
          {rupeeShort(d.total_charged || 0)}. This removes the record, its version
          history and any stored report files. (Daily backups still retain it.)
        </div>

        <div className="dot-rule my-4" />
        <Field label="Owner password">
          <input className="input" type="password" value={pw}
                 onChange={(e) => setPw(e.target.value)} placeholder="Required to delete" />
        </Field>

        {del.isError && <div className="callout callout-bad mt-3">{(del.error as Error).message}</div>}

        <div className="flex gap-2 justify-end mt-4">
          <button className="btn-ghost" onClick={onClose}>Cancel</button>
          <button className="btn-danger" onClick={() => del.mutate()} disabled={!pw || del.isPending}>
            {del.isPending ? "Deleting…" : "Delete permanently"}
          </button>
        </div>
      </div>
    </Overlay>
  );
}

// ── Helpers ───────────────────────────────────────────────────────────────

function initials(s?: string | null) {
  if (!s) return "—";
  return s.replace(/^(Mr\.|Mrs\.|Smt\.|Mst\.|Ms\.|Dr\.)\s*/i, "")
          .split(" ").filter(Boolean).slice(0, 2)
          .map((p) => p[0]).join("").toUpperCase();
}

function rupeeShort(amount?: number | null): string {
  if (amount === null || amount === undefined) return "—";
  if (Math.abs(amount) >= 100000) return `₹${(amount / 100000).toFixed(1)}L`;
  return `₹${amount.toLocaleString("en-IN")}`;
}
