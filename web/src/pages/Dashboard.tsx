import { useQuery } from "@tanstack/react-query";
import { Link, useNavigate } from "react-router-dom";
import { relativeTime } from "@ragini/shared";
import type { RecordSummary, Stats } from "@ragini/shared";

import { recordsClient, statsClient } from "@/auth/api";
import { useAuth } from "@/auth/useAuth";
import Badge from "@/components/Badge";

const REFETCH_MS = 30_000;

export default function Dashboard() {
  const auth = useAuth();
  const nav  = useNavigate();

  const statsQ = useQuery({
    queryKey: ["stats"],
    queryFn:  () => statsClient.get(),
    refetchInterval: REFETCH_MS,
  });

  const recentQ = useQuery({
    queryKey: ["records", "recent"],
    queryFn:  () => recordsClient.list({ limit: 8 }),
    refetchInterval: REFETCH_MS,
  });

  const s = statsQ.data;

  return (
    <>
      <div className="pagehead">
        <div className="flex flex-col gap-1">
          <div className="crumb">Today, {todayLabel()}</div>
          <h1>Hello, {firstName(auth.user?.full_name) || auth.user?.username}.</h1>
        </div>
      </div>

      <div className="page">
        {/* Hero + KPIs */}
        <div className="grid gap-4 sm:gap-6 mb-6 grid-cols-1 lg:grid-cols-[1.4fr_1fr]">
          <HeroCard s={s} loading={statsQ.isLoading} />
          <KPICol s={s} loading={statsQ.isLoading} />
        </div>

        {/* Dues aging */}
        <DuesAging s={s} />

        {/* Action items */}
        <div className="uppercase-label mb-3">Needs attention</div>
        <div className="grid gap-3 mb-8 grid-cols-1 sm:grid-cols-2">
          <ActionCard
            count={s?.reports_ready ?? 0}
            title="Reports ready to send via WhatsApp"
            sub="Patient phone present, report uploaded"
            alert={(s?.reports_ready ?? 0) > 0}
            to="/records?report_status=ready"
          />
          <ActionCard
            count={(s?.reports_pending ?? 0) + (s?.reports_mismatch ?? 0) + (s?.reports_stuck ?? 0)}
            title="Reports needing review"
            sub={`${s?.reports_pending ?? 0} pending · ${s?.reports_mismatch ?? 0} mismatch · ${s?.reports_stuck ?? 0} stuck`}
            alert={(s?.reports_mismatch ?? 0) + (s?.reports_stuck ?? 0) > 0}
            to="/reports"
          />
          <ActionCard
            count={s?.due_count ?? 0}
            title="Records with outstanding dues"
            sub={s ? `${rupeeShort(s.total_due)} unpaid` : ""}
            alert={(s?.due_count ?? 0) > 0}
            to="/records?paid_status=due"
          />
          <ActionCard
            count={s?.today_records ?? 0}
            title="Bookings today"
            sub={s ? `${rupeeShort(s.today_revenue)} billed` : ""}
            to="/records"
          />
        </div>

        {/* Recent activity */}
        <div className="card-flush">
          <div className="card-h">
            <h3>Recent activity</h3>
            <Link to="/records" className="lnk text-[12px]">View all →</Link>
          </div>
          <div className="card-b">
            {recentQ.isLoading && (
              <div className="text-paper-dim text-[13px]">Loading…</div>
            )}
            {recentQ.data && recentQ.data.records.length === 0 && (
              <div className="text-paper-dim text-[13px] text-center py-6">
                No records yet. They'll appear here as soon as your agents ingest them.
              </div>
            )}
            <ul className="divide-y divide-line">
              {recentQ.data?.records.map((r) => (
                <li
                  key={r.id}
                  onClick={() => nav(`/records/${r.id}`)}
                  className="flex items-center justify-between px-2 py-3 -mx-2
                              rounded-md hover:bg-cardalt cursor-pointer transition-colors"
                >
                  <div className="min-w-0 flex items-center gap-3">
                    <div className="avatar">{initials(r.patient_name)}</div>
                    <div className="min-w-0">
                      <div className="font-medium truncate">{r.patient_name || "—"}</div>
                      <div className="text-[11.5px] text-paper-mute mt-0.5">
                        <span className="mono">{r.patient_id}</span>
                        <span className="mx-1.5">·</span>
                        {r.date} · Sl# {r.serial_no}
                        <span className="mx-1.5">·</span>
                        {relativeTime(r.updated_at)}
                      </div>
                    </div>
                  </div>
                  <div className="flex items-center gap-2 shrink-0">
                    <div className="text-right text-[13px]">
                      <div className="tnum">{rupeeShort(r.total_charged)}</div>
                      {r.balance > 0 && (
                        <div className="text-[11.5px] text-danger tnum">
                          Due {rupeeShort(r.balance)}
                        </div>
                      )}
                    </div>
                    {r.report_sent ? (
                      <Badge tone="info" dot>Sent</Badge>
                    ) : r.report_ready ? (
                      <Badge tone="accent" dot>Ready</Badge>
                    ) : (
                      <Badge tone="neutral" dot>Pending</Badge>
                    )}
                  </div>
                </li>
              ))}
            </ul>
          </div>
        </div>
      </div>
    </>
  );
}

// ── Hero — today's revenue with sparkline ──────────────────────────────────

function HeroCard({ s, loading }: { s?: Stats; loading: boolean }) {
  const series = s?.revenue_series ?? [];
  const days   = series.length || 30;
  const windowTotal = series.reduce((sum, p) => sum + p.revenue, 0);
  return (
    <div className="card">
      <div className="hero-label">Today's revenue</div>
      <div className="flex items-end gap-4 sm:gap-6 mt-3 flex-wrap">
        <RupeeHero amount={s?.today_revenue} />
        <Sparkline series={series} />
      </div>
      <div className="flex gap-4 mt-4 text-[12px] text-paper-dim flex-wrap">
        <span>{s?.today_records ?? "—"} bookings</span>
        <span>·</span>
        <span>{s?.reports_sent_today ?? "—"} reports sent</span>
        <span className="ml-auto text-paper-mute">
          {rupeeShort(windowTotal)} · last {days}d
        </span>
        {loading && <span className="text-paper-mute">refreshing…</span>}
      </div>
    </div>
  );
}

function RupeeHero({ amount }: { amount?: number }) {
  if (amount === undefined) return <div className="hero-stat">—</div>;
  const whole = Math.floor(amount);
  return (
    <div className="hero-stat tnum">
      <span className="rupee">₹</span>{whole.toLocaleString("en-IN")}
    </div>
  );
}

function Sparkline({ series }: { series: { revenue: number }[] }) {
  const data = series.map((p) => p.revenue);
  const w = 160, h = 28;
  if (data.length < 2) {
    return <svg className="spark" width={w} height={h} viewBox={`0 0 ${w} ${h}`} />;
  }
  const max = Math.max(...data), min = Math.min(...data);
  const span = Math.max(1, max - min);
  const pts = data.map((v, i) => {
    const x = (i / (data.length - 1)) * (w - 2) + 1;
    const y = h - 2 - ((v - min) / span) * (h - 4);
    return [x, y] as const;
  });
  const linePath = "M" + pts.map(([x, y]) => `${x.toFixed(1)},${y.toFixed(1)}`).join(" L");
  const areaPath = linePath + ` L${(w-1).toFixed(1)},${h-1} L1,${h-1} Z`;
  const last = pts[pts.length - 1];
  return (
    <svg className="spark" width={w} height={h} viewBox={`0 0 ${w} ${h}`}>
      <path className="area" d={areaPath} />
      <path className="line" d={linePath} />
      <circle cx={last[0]} cy={last[1]} r="2.5" fill="#e6a648" />
    </svg>
  );
}

// ── KPI column ─────────────────────────────────────────────────────────────

function KPICol({ s, loading }: { s?: Stats; loading: boolean }) {
  if (loading || !s) {
    return (
      <div className="grid gap-3 grid-cols-2">
        {[0,1,2,3].map((i) => (
          <div key={i} className="kpi">
            <div className="k">Loading</div>
            <div className="v">—</div>
          </div>
        ))}
      </div>
    );
  }
  return (
    <div className="grid gap-3 grid-cols-2">
      <KPI k="Total revenue" v={rupeeShort(s.total_revenue)} sub="payable · all-time" />
      <KPI k="Collected" v={rupeeShort(s.total_collected)} sub="received so far" />
      <KPI k="Outstanding dues" v={rupeeShort(s.total_due)}
            sub={`${s.due_count} record${s.due_count === 1 ? "" : "s"}`} />
      <KPI k="Discounts given" v={rupeeShort(s.total_discount)} sub="all-time" />
      <KPI k="Collection rate" v={`${Math.round(s.collection_rate * 100)}%`}
            sub="collected ÷ payable" />
      <KPI k="Avg bill value" v={rupeeShort(Math.round(s.avg_bill_value))} sub="payable per bill" />
      <KPI k="Total records" v={s.total_records.toLocaleString("en-IN")} sub="all-time" />
      <KPI k="Reports ready" v={String(s.reports_ready)} sub="awaiting send" />
    </div>
  );
}

function KPI({ k, v, sub }: { k: string; v: string; sub?: string }) {
  return (
    <div className="kpi">
      <div className="k">{k}</div>
      <div className="v tnum">{v}</div>
      {sub && <div className="text-paper-mute text-[11px] mt-1">{sub}</div>}
    </div>
  );
}

// ── Dues aging ───────────────────────────────────────────────────────────

function DuesAging({ s }: { s?: Stats }) {
  if (!s) return null;
  const b0 = s.dues_0_7, b1 = s.dues_8_30, b2 = s.dues_30_plus;
  const total = b0 + b1 + b2;
  const pct = (v: number) => (total > 0 ? (v / total) * 100 : 0);
  return (
    <div className="card mb-8">
      <div className="flex items-center justify-between mb-3">
        <div className="uppercase-label">Outstanding dues by age</div>
        <div className="text-[12px] text-paper-dim">{rupeeShort(total)} total</div>
      </div>
      {total === 0 ? (
        <div className="text-paper-dim text-[13px]">No outstanding dues.</div>
      ) : (
        <>
          <div className="flex h-2.5 rounded-full overflow-hidden bg-cardalt">
            <div style={{ width: `${pct(b0)}%`, background: "#86b89c" }} />
            <div style={{ width: `${pct(b1)}%`, background: "#d6a851" }} />
            <div style={{ width: `${pct(b2)}%`, background: "#d8654a" }} />
          </div>
          <div className="grid grid-cols-3 gap-3 mt-4">
            <AgeBucket label="0–7 days"  amount={b0} color="#86b89c" pct={pct(b0)} />
            <AgeBucket label="8–30 days" amount={b1} color="#d6a851" pct={pct(b1)} />
            <AgeBucket label="30+ days"  amount={b2} color="#d8654a" pct={pct(b2)} />
          </div>
        </>
      )}
    </div>
  );
}

function AgeBucket({
  label, amount, color, pct,
}: { label: string; amount: number; color: string; pct: number }) {
  return (
    <div>
      <div className="flex items-center gap-1.5">
        <span style={{ width: 8, height: 8, borderRadius: 99, background: color }} />
        <span className="text-paper-mute text-[11px] uppercase tracking-wider">{label}</span>
      </div>
      <div className="tnum text-[18px] mt-1">{rupeeShort(amount)}</div>
      <div className="text-paper-mute text-[11px]">{Math.round(pct)}% of dues</div>
    </div>
  );
}

// ── Action card ────────────────────────────────────────────────────────────

function ActionCard({
  count, title, sub, alert, to,
}: {
  count: number;
  title: string;
  sub?: string;
  alert?: boolean;
  to: string;
}) {
  const nav = useNavigate();
  return (
    <div className={`actioncard ${alert ? "alert" : ""}`} onClick={() => nav(to)}>
      <div className="ac-count tnum">{count.toLocaleString("en-IN")}</div>
      <div className="min-w-0">
        <div className="ac-title">{title}</div>
        {sub && <div className="ac-sub">{sub}</div>}
      </div>
      <div className="ac-arrow">
        <svg width="16" height="16" viewBox="0 0 16 16" fill="none" stroke="currentColor" strokeWidth="1.5">
          <path d="M3 8h10M9 4l4 4-4 4" />
        </svg>
      </div>
    </div>
  );
}

// ── Helpers ────────────────────────────────────────────────────────────────

function firstName(s?: string | null) {
  if (!s) return "";
  return s.replace(/^(Mr\.|Mrs\.|Smt\.|Mst\.|Ms\.|Dr\.)\s*/i, "").split(" ")[0];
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
    return `₹${(amount / 100000).toFixed(1)} L`;
  }
  return `₹${amount.toLocaleString("en-IN")}`;
}

function todayLabel(): string {
  const d = new Date();
  const day = d.toLocaleDateString("en-GB", { weekday: "long" });
  const date = d.toLocaleDateString("en-GB", { day: "numeric", month: "long" });
  return `${day}, ${date}`;
}

// Unused but kept for tree-shake tolerance
export type { RecordSummary };
