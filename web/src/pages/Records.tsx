import { useEffect, useMemo, useRef, useState } from "react";
import { useNavigate } from "react-router-dom";
import { useQuery, keepPreviousData } from "@tanstack/react-query";
import { relativeTime } from "@ragini/shared";

import { recordsClient } from "@/auth/api";
import Badge from "@/components/Badge";
import { useDebounce } from "@/hooks/useDebounce";

const PAGE_SIZE = 100;

type PaidT   = "" | "paid" | "due";
type ReportT = "" | "pending" | "ready" | "sent";

// Kept at module scope so the filters, page and scroll position survive leaving
// the page (e.g. opening a record) and coming back — instead of resetting to top.
type RecordsView = {
  search: string; date: string; paid: PaidT; report: ReportT; page: number;
};
let savedView: RecordsView | null = null;
let savedScrollY = 0;

export default function Records() {
  const nav = useNavigate();

  const [search,       setSearch]       = useState(()       => savedView?.search ?? "");
  // Held as ISO (yyyy-mm-dd) for the native date input; defaults to today.
  const [date,         setDate]         = useState(()       => savedView?.date   ?? todayISO());
  const [paidStatus,   setPaidStatus]   = useState<PaidT>(()   => savedView?.paid   ?? "");
  const [reportStatus, setReportStatus] = useState<ReportT>(() => savedView?.report ?? "");
  const [page,         setPage]         = useState(()       => savedView?.page   ?? 0);

  const dSearch = useDebounce(search, 300);
  const dDate   = useDebounce(date,   300);

  const query = useQuery({
    queryKey: ["records", dSearch, dDate, paidStatus, reportStatus, page],
    placeholderData: keepPreviousData,
    refetchInterval: 5000,            // live — pick up new bookings without a manual refresh
    queryFn: () =>
      recordsClient.list({
        search:        dSearch || undefined,
        date:          dDate ? isoToApiDate(dDate) : undefined,
        paid_status:   paidStatus   || undefined,
        report_status: reportStatus || undefined,
        limit:  PAGE_SIZE,
        offset: page * PAGE_SIZE,
      }),
  });

  // Remember filters + page so returning to this list restores them.
  useEffect(() => {
    savedView = { search, date, paid: paidStatus, report: reportStatus, page };
  }, [search, date, paidStatus, reportStatus, page]);

  // Restore scroll once the (cached) rows are painted — only once per mount.
  // The position itself is captured on row click (see openRecord) rather than via
  // a scroll listener: leaving the tall list shrinks the page and clamps scroll to
  // 0, which a listener would wrongly record right before we navigate away.
  const restored = useRef(false);
  useEffect(() => {
    if (restored.current || !query.data) return;
    restored.current = true;
    if (savedScrollY > 0) requestAnimationFrame(() => window.scrollTo(0, savedScrollY));
  }, [query.data]);

  function openRecord(id: number) {
    savedScrollY = window.scrollY;
    nav(`/records/${id}`);
  }

  const total = query.data?.total ?? 0;
  const totalPages = Math.max(1, Math.ceil(total / PAGE_SIZE));

  const week = useMemo(pastWeek, []);

  function pick(value: string) { setDate(value); setPage(0); }
  function clearFilters() {
    setSearch(""); setDate(""); setPaidStatus(""); setReportStatus(""); setPage(0);
  }

  return (
    <>
      <div className="pagehead">
        <div className="flex flex-col gap-1">
          <div className="crumb">
            {query.isLoading ? "Loading…" :
              `${total.toLocaleString("en-IN")} record${total === 1 ? "" : "s"}`}
          </div>
          <h1>Records</h1>
        </div>
        <div
          className="flex items-center gap-1.5 text-paper-mute text-[11px]"
          title="This list refreshes automatically every 5 seconds"
        >
          <span
            className="inline-block w-1.5 h-1.5 rounded-full animate-pulse"
            style={{ background: "#86b89c" }}
          />
          Live
        </div>
      </div>

      <div className="page">
        {/* Filter bar */}
        <div className="card mb-4">
          {/* Search + date + clear */}
          <div className="grid gap-3 grid-cols-1 sm:grid-cols-[2fr_1fr_auto]">
            <div className="field">
              <label className="field-label">Search</label>
              <input
                className="input"
                placeholder="Patient name, ID, or serial number…"
                value={search}
                onChange={(e) => { setSearch(e.target.value); setPage(0); }}
              />
            </div>
            <div className="field">
              <label className="field-label">Date</label>
              <input
                type="date"
                className="input"
                value={date}
                onChange={(e) => pick(e.target.value)}
              />
            </div>
            <div className="field justify-self-end self-end">
              <button className="btn-ghost btn-sm" onClick={clearFilters}>
                Clear filters
              </button>
            </div>
          </div>

          {/* Day selector — quick access to the past week */}
          <div className="mt-4">
            <div className="uppercase-label mb-2">Day</div>
            <div className="flex gap-2 overflow-x-auto pb-1 hscroll">
              <DayChip label="All" sub="dates" on={date === ""} onClick={() => pick("")} />
              {week.map((d) => (
                <DayChip
                  key={d.iso}
                  label={d.label}
                  sub={d.sub}
                  on={date === d.iso}
                  onClick={() => pick(d.iso)}
                />
              ))}
            </div>
          </div>

          {/* Chip filters */}
          <div className="flex items-center gap-2 mt-4 flex-wrap">
            <span className="uppercase-label mr-2">Payment</span>
            <Chip on={paidStatus === ""}     onClick={() => { setPaidStatus(""); setPage(0); }}>All</Chip>
            <Chip on={paidStatus === "paid"} onClick={() => { setPaidStatus("paid"); setPage(0); }}>Paid</Chip>
            <Chip on={paidStatus === "due"}  onClick={() => { setPaidStatus("due"); setPage(0); }}>Has dues</Chip>

            <span
              className="w-px h-5 mx-3"
              style={{ background: "rgba(245, 238, 220, 0.12)" }}
            />

            <span className="uppercase-label mr-2">Report</span>
            <Chip on={reportStatus === ""}        onClick={() => { setReportStatus(""); setPage(0); }}>All</Chip>
            <Chip on={reportStatus === "pending"} onClick={() => { setReportStatus("pending"); setPage(0); }}>Pending</Chip>
            <Chip on={reportStatus === "ready"}   onClick={() => { setReportStatus("ready"); setPage(0); }}>Ready</Chip>
            <Chip on={reportStatus === "sent"}    onClick={() => { setReportStatus("sent"); setPage(0); }}>Sent</Chip>
          </div>
        </div>

        {query.isError && (
          <div className="callout callout-bad mb-4">
            Failed to load records: {(query.error as Error).message}
          </div>
        )}

        {!query.isLoading && total === 0 && (
          <div className="card text-center text-paper-dim py-10">
            No records match these filters.
          </div>
        )}

        {total > 0 && (
          <div className="card-flush">
            <div className="overflow-x-auto">
              <table className="tbl">
                <thead>
                  <tr>
                    <th>Patient</th>
                    <th className="hidden md:table-cell">Patient ID</th>
                    <th>Date · Sl#</th>
                    <th className="text-right">Charged</th>
                    <th className="text-right">Balance</th>
                    <th>Status</th>
                    <th className="hidden sm:table-cell">Updated</th>
                  </tr>
                </thead>
                <tbody>
                  {query.data?.records.map((r) => {
                    const paid = r.balance === 0;
                    return (
                      <tr key={r.id} onClick={() => openRecord(r.id)}>
                        <td>
                          <div className="flex items-center gap-2.5">
                            <div className="avatar">{initials(r.patient_name)}</div>
                            <div className="min-w-0">
                              <div className="font-medium">{r.patient_name || "—"}</div>
                              {r.phone_number && (
                                <div className="text-[11.5px] text-paper-mute mt-0.5">
                                  📞 {r.phone_number}
                                </div>
                              )}
                            </div>
                          </div>
                        </td>
                        <td className="mono text-paper-mute text-[12px] hidden md:table-cell">
                          {r.patient_id ?? "—"}
                        </td>
                        <td>
                          <div>{r.date ?? "—"}</div>
                          <div className="text-[11.5px] text-paper-mute mono">
                            Sl# {r.serial_no ?? "—"}
                          </div>
                        </td>
                        <td className="text-right tnum">{rupeeShort(r.total_charged)}</td>
                        <td className="text-right tnum">
                          {r.balance > 0
                            ? <span className="text-danger">{rupeeShort(r.balance)}</span>
                            : <span className="text-paper-mute">—</span>}
                        </td>
                        <td>
                          <div className="flex gap-1.5 flex-wrap">
                            <Badge tone={paid ? "good" : "bad"} dot>
                              {paid ? "Paid" : "Due"}
                            </Badge>
                            {r.report_sent ? (
                              <Badge tone="info" dot>Sent</Badge>
                            ) : r.report_ready ? (
                              <Badge tone="accent" dot>Ready</Badge>
                            ) : (
                              <Badge tone="neutral" dot>Pending</Badge>
                            )}
                            {r.whatsapp_flag === 1 && (
                              <Badge tone="ghost">via WhatsApp</Badge>
                            )}
                          </div>
                        </td>
                        <td className="text-[11.5px] text-paper-mute hidden sm:table-cell">
                          {relativeTime(r.updated_at)}
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>

            {totalPages > 1 && (
              <div
                className="flex items-center justify-between px-4 py-3 text-[12.5px]"
                style={{ borderTop: "1px solid rgba(245, 238, 220, 0.07)" }}
              >
                <div className="text-paper-mute">
                  Page {page + 1} of {totalPages} · showing {query.data?.records.length} of {total}
                </div>
                <div className="flex gap-2">
                  <button
                    className="btn-ghost btn-sm"
                    onClick={() => setPage((p) => Math.max(0, p - 1))}
                    disabled={page === 0}
                  >
                    Previous
                  </button>
                  <button
                    className="btn-ghost btn-sm"
                    onClick={() => setPage((p) => Math.min(totalPages - 1, p + 1))}
                    disabled={page >= totalPages - 1}
                  >
                    Next
                  </button>
                </div>
              </div>
            )}
          </div>
        )}
      </div>
    </>
  );
}

function DayChip({
  label, sub, on, onClick,
}: { label: string; sub?: string; on: boolean; onClick: () => void }) {
  return (
    <button className={`daychip ${on ? "daychip-on" : ""}`} onClick={onClick}>
      <span className="dc-label">{label}</span>
      {sub && <span className="dc-sub">{sub}</span>}
    </button>
  );
}

function Chip({
  on, onClick, children,
}: { on: boolean; onClick: () => void; children: React.ReactNode }) {
  return (
    <button className={`chip ${on ? "chip-on" : ""}`} onClick={onClick}>
      {children}
    </button>
  );
}

function initials(s?: string | null) {
  if (!s) return "—";
  return s.replace(/^(Mr\.|Mrs\.|Smt\.|Mst\.|Ms\.|Dr\.)\s*/i, "")
          .split(" ").filter(Boolean).slice(0, 2)
          .map((p) => p[0]).join("").toUpperCase();
}

function rupeeShort(amount?: number | null): string {
  if (amount === null || amount === undefined) return "—";
  if (Math.abs(amount) >= 100000) {
    return `₹${(amount / 100000).toFixed(1)}L`;
  }
  return `₹${amount.toLocaleString("en-IN")}`;
}

// ── Date helpers ────────────────────────────────────────────────────────────

// The past 7 days as quick-pick chips (today first).
function pastWeek(): { iso: string; label: string; sub: string }[] {
  const base = new Date();
  base.setHours(0, 0, 0, 0);
  return Array.from({ length: 7 }, (_, i) => {
    const d = new Date(base);
    d.setDate(base.getDate() - i);
    return {
      iso:   toISO(d),
      label: i === 0 ? "Today" : i === 1 ? "Yesterday"
                     : d.toLocaleDateString("en-IN", { weekday: "short" }),
      sub:   d.toLocaleDateString("en-IN", { day: "numeric", month: "short" }),
    };
  });
}

// Today as yyyy-mm-dd (what <input type="date"> expects), in local time.
function toISO(d: Date): string {
  const m   = String(d.getMonth() + 1).padStart(2, "0");
  const day = String(d.getDate()).padStart(2, "0");
  return `${d.getFullYear()}-${m}-${day}`;
}
function todayISO(): string { return toISO(new Date()); }

// The records API stores/filters dates as dd/mm/yyyy, so convert from ISO.
function isoToApiDate(iso: string): string {
  const [y, m, d] = iso.split("-");
  return `${d}/${m}/${y}`;
}
