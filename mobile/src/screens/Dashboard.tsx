import { useState } from "react";
import { Pressable, StyleSheet, Text, View } from "react-native";
import { useNavigation } from "@react-navigation/native";
import type { NativeStackNavigationProp } from "@react-navigation/native-stack";
import { useQuery } from "@tanstack/react-query";
import { relativeTime } from "@ragini/shared";
import type { RevenuePoint } from "@ragini/shared";

import { recordsClient, statsClient } from "@/auth/api";
import { useAuth } from "@/auth/useAuth";
import ActionCard from "@/components/ActionCard";
import Avatar from "@/components/Avatar";
import Badge from "@/components/Badge";
import Card from "@/components/Card";
import OwnerMenu from "@/components/OwnerMenu";
import Screen from "@/components/Screen";
import StatTile from "@/components/StatTile";
import { colors, monoFamily, serifFamily, spacing } from "@/theme";
import type { RootStackParamList } from "@/navigation/types";

const REFRESH_MS = 30_000;
const WINDOW = 7; // candles shown at once

export default function Dashboard() {
  const auth = useAuth();
  const nav = useNavigation<NativeStackNavigationProp<RootStackParamList>>();
  const [showMenu, setShowMenu] = useState(false);
  const isOwner = auth.hasRole("owner");

  const statsQ = useQuery({
    queryKey: ["stats"],
    queryFn:  () => statsClient.get(),
    refetchInterval: REFRESH_MS,
  });
  const recentQ = useQuery({
    queryKey: ["records", "recent"],
    queryFn:  () => recordsClient.list({ limit: 8 }),
    refetchInterval: REFRESH_MS,
    enabled: isOwner,   // recent activity is owner-only
  });
  // Only the unpaid records (small set) → total dues per day / month on-device.
  const dueQ = useQuery({
    queryKey: ["records", "due-all"],
    queryFn:  () => recordsClient.list({ paid_status: "due", limit: 500 }),
    refetchInterval: REFRESH_MS,
  });

  const s = statsQ.data;
  const refreshing = statsQ.isFetching || recentQ.isFetching || dueQ.isFetching;
  const pendingReview = (s?.reports_pending ?? 0) + (s?.reports_mismatch ?? 0) + (s?.reports_stuck ?? 0);
  const dueRecords = dueQ.data?.records ?? [];
  // Server reachability — the /stats fetch is our liveness probe.
  const serverStatus: "checking" | "online" | "offline" =
    statsQ.isLoading ? "checking" : statsQ.isError ? "offline" : "online";

  const series: RevenuePoint[] = s?.revenue_series ?? [];
  const lastIdx = series.length - 1;

  // Candle selection + browse window.
  const [selIdx, setSelIdx] = useState<number | null>(null);   // null = today
  const [winStart, setWinStart] = useState<number | null>(null); // null = latest
  const sel = series.length
    ? (selIdx == null ? lastIdx : Math.min(Math.max(selIdx, 0), lastIdx))
    : -1;
  const lastStart = Math.max(0, series.length - WINDOW);
  const start = winStart == null ? lastStart : Math.min(Math.max(winStart, 0), lastStart);

  const selPoint = sel >= 0 ? series[sel] : undefined;
  const isToday = sel === lastIdx;
  const selISO = selPoint?.date;
  const selRevenue = selPoint?.revenue ?? 0;
  const selRecords = selPoint?.bookings ?? 0;

  // Outstanding for the SELECTED day (changes with the candle).
  let selDue = 0, selDueCount = 0;
  if (selISO) {
    for (const r of dueRecords) {
      if (r.date && ddmmyyyyToISO(r.date) === selISO) { selDue += r.balance; selDueCount++; }
    }
  }

  // This-month stats (all derived on-device — no server change).
  const ymISO = monthKeyISO(new Date());
  const monthPts = series.filter((p) => p.date.startsWith(ymISO));
  const monthRevenue  = monthPts.reduce((a, p) => a + p.revenue, 0);
  const monthBookings = monthPts.reduce((a, p) => a + p.bookings, 0);
  const mmYYYY = ddmmyyyy(new Date()).slice(3);
  let monthDue = 0, monthDueCount = 0;
  for (const r of dueRecords) {
    if (r.date && r.date.slice(3) === mmYYYY) { monthDue += r.balance; monthDueCount++; }
  }
  const monthCollected = Math.max(0, monthRevenue - monthDue);
  const monthRate = monthRevenue > 0 ? monthCollected / monthRevenue : 0;
  const monthAvg  = monthBookings > 0 ? Math.round(monthRevenue / monthBookings) : 0;

  // Tapping a candle or pressing an arrow moves the selection by ONE day; the
  // 7-candle window scrolls only when the new selection would be off-screen.
  function selectIdx(i: number) {
    const n = Math.min(Math.max(i, 0), lastIdx);
    setSelIdx(n === lastIdx ? null : n);
    if (n < start) setWinStart(n);
    else if (n > start + WINDOW - 1) setWinStart(n - WINDOW + 1);
  }
  function refresh() { statsQ.refetch(); recentQ.refetch(); dueQ.refetch(); }
  function backToToday() { setSelIdx(null); setWinStart(null); }

  return (
    <Screen
      crumb={todayLabel()}
      title={`Hello, ${firstName(auth.user?.full_name) || auth.user?.username}.`}
      refreshing={refreshing}
      onRefresh={refresh}
      onMenu={isOwner ? () => setShowMenu(true) : undefined}
    >
      {/* Server reachability */}
      <View style={styles.statusRow}>
        <View
          style={[styles.statusDot, {
            backgroundColor: serverStatus === "online" ? colors.good
              : serverStatus === "offline" ? colors.bad : colors.paperMute,
          }]}
        />
        <Text style={styles.statusText}>
          {serverStatus === "online" ? "Server online"
            : serverStatus === "offline" ? "Server offline" : "Checking server…"}
        </Text>
      </View>

      {/* Hero — revenue + candle chart. Owner only (no revenue for staff). */}
      {isOwner && (
        <Card>
          <View style={styles.heroHead}>
            <Text style={styles.heroLabel}>
              {isToday ? "Today's revenue" : fmtDay(selISO)}
            </Text>
            {!isToday && (
              <Pressable onPress={backToToday} hitSlop={8}>
                <Text style={styles.todayLink}>Today ›</Text>
              </Pressable>
            )}
          </View>
          <Text style={styles.hero}>
            <Text style={styles.heroRupee}>₹</Text>
            {selRevenue.toLocaleString("en-IN")}
          </Text>
          {series.length >= 2 && (
            <CandleChart
              series={series}
              start={start}
              sel={sel}
              onSelect={selectIdx}
            />
          )}
        </Card>
      )}

      {/* Selected-day figures — change with the candle */}
      <View style={styles.row}>
        <StatTile
          label="Outstanding"
          value={`₹${selDue.toLocaleString("en-IN")}`}
          hint={`${isToday ? "today" : "that day"} · ${selDueCount} record${selDueCount === 1 ? "" : "s"}`}
          tone={selDue > 0 ? "bad" : "good"}
        />
        <StatTile
          label="Total records"
          value={selRecords.toLocaleString("en-IN")}
          hint={isToday ? "today" : "that day"}
        />
      </View>

      {/* Month stats — owner only (hidden from staff) */}
      {isOwner && (
        <>
          <Text style={styles.sectionLabel}>Stats · this month</Text>
          <View style={styles.row}>
            <StatTile label="Total revenue" value={`₹${rupeeShortNum(monthRevenue)}`} hint={`${monthBookings} bills`} />
            <StatTile label="Collected" value={`₹${rupeeShortNum(monthCollected)}`} hint="received" />
          </View>
          <View style={styles.row}>
            <StatTile
              label="Outstanding"
              value={`₹${monthDue.toLocaleString("en-IN")}`}
              hint={`${monthDueCount} record${monthDueCount === 1 ? "" : "s"}`}
              tone={monthDue > 0 ? "bad" : "good"}
            />
            <StatTile
              label="Collection rate"
              value={`${Math.round(monthRate * 100)}%`}
              hint="collected ÷ payable"
              tone={monthRate < 0.75 ? "warn" : "good"}
            />
          </View>
          <View style={styles.row}>
            <StatTile label="Avg bill" value={`₹${rupeeShortNum(monthAvg)}`} hint="payable / bill" />
            <View style={{ flex: 1 }} />
          </View>
        </>
      )}

      {/* Action items */}
      <Text style={styles.sectionLabel}>Needs attention</Text>
      <View style={{ gap: spacing.sm }}>
        <ActionCard
          count={s?.reports_ready ?? 0}
          title="Reports ready to send via WhatsApp"
          sub="Patient phone present, report uploaded"
          alert={(s?.reports_ready ?? 0) > 0}
          onPress={() => nav.navigate("Main", { screen: "RecordsTab" })}
        />
        <ActionCard
          count={pendingReview}
          title="Reports needing review"
          sub={`${s?.reports_pending ?? 0} pending · ${s?.reports_mismatch ?? 0} mismatch · ${s?.reports_stuck ?? 0} stuck`}
          alert={pendingReview > 0}
          onPress={() => nav.navigate("Main", { screen: "ReportsTab" })}
        />
        <ActionCard
          count={s?.due_count ?? 0}
          title="Records with outstanding dues"
          sub={s ? `₹${(s.total_due).toLocaleString("en-IN")} unpaid` : ""}
          alert={(s?.due_count ?? 0) > 0}
          onPress={() => nav.navigate("Main", { screen: "RecordsTab" })}
        />
      </View>

      {/* Recent activity — owner only (hidden from staff) */}
      {isOwner && (
        <>
          <Text style={styles.sectionLabel}>Recent activity</Text>
          <Card flush>
            {recentQ.isLoading && (
              <Text style={[styles.dim, { padding: spacing.lg }]}>Loading…</Text>
            )}
            {recentQ.data && recentQ.data.records.length === 0 && (
              <Text style={[styles.dim, { padding: spacing.lg, textAlign: "center" }]}>
                No records yet.
              </Text>
            )}
            {recentQ.data?.records.map((r: import("@ragini/shared").RecordSummary, i: number) => (
              <Pressable
                key={r.id}
                onPress={() => nav.navigate("RecordDetail", { id: r.id })}
                style={[styles.recentRow, i > 0 && styles.divider]}
              >
                <Avatar name={r.patient_name} size={32} />
                <View style={{ flex: 1, minWidth: 0, marginLeft: spacing.sm }}>
                  <Text style={styles.recentName} numberOfLines={1}>{r.patient_name || "—"}</Text>
                  <Text style={styles.recentMeta} numberOfLines={1}>
                    <Text style={{ fontFamily: monoFamily }}>{r.patient_id}</Text>
                    {"  ·  "}{r.date} · {relativeTime(r.updated_at)}
                  </Text>
                </View>
                <View style={{ alignItems: "flex-end", gap: 4 }}>
                  <Text style={styles.recentAmount}>₹{((r.total_charged ?? 0) - (r.discount ?? 0)).toLocaleString("en-IN")}</Text>
                  {r.report_sent
                    ? <Badge tone="info" dot>Sent</Badge>
                    : r.report_ready
                      ? <Badge tone="accent" dot>Ready</Badge>
                      : <Badge tone="neutral" dot>Pending</Badge>}
                </View>
              </Pressable>
            ))}
          </Card>
        </>
      )}

      {isOwner && <OwnerMenu visible={showMenu} onClose={() => setShowMenu(false)} />}
    </Screen>
  );
}

// ── Candle chart: 7 bars; tap a bar or use ‹ › to step one day at a time ──

function CandleChart({
  series, start, sel, onSelect,
}: {
  series: RevenuePoint[];
  start: number;
  sel: number;
  onSelect: (i: number) => void;
}) {
  const view = series.slice(start, start + WINDOW);
  const max = Math.max(1, ...view.map((p) => p.revenue));
  const lastIdx = series.length - 1;
  const canPrev = sel > 0;
  const canNext = sel < lastIdx;

  return (
    <View style={styles.candleWrap}>
      <Pressable
        disabled={!canPrev}
        hitSlop={10}
        onPress={() => onSelect(sel - 1)}
        style={styles.candleArrowBtn}
      >
        <Text style={[styles.candleArrow, !canPrev && styles.candleArrowOff]}>‹</Text>
      </Pressable>

      <View style={styles.candleRow}>
        {view.map((p, i) => {
          const gi = start + i;
          const on = gi === sel;
          return (
            <Pressable key={p.date} onPress={() => onSelect(gi)} style={styles.candleCol}>
              <View style={styles.candleBarArea}>
                <View
                  style={{
                    width: 9,
                    height: Math.max(3, (p.revenue / max) * 62),
                    borderRadius: 2,
                    backgroundColor: colors.accent,
                    opacity: on ? 1 : 0.35,
                  }}
                />
              </View>
              <Text style={[styles.candleDay, on && styles.candleDayOn]}>{dayNum(p.date)}</Text>
            </Pressable>
          );
        })}
      </View>

      <Pressable
        disabled={!canNext}
        hitSlop={10}
        onPress={() => onSelect(sel + 1)}
        style={styles.candleArrowBtn}
      >
        <Text style={[styles.candleArrow, !canNext && styles.candleArrowOff]}>›</Text>
      </Pressable>
    </View>
  );
}

// ── helpers ─────────────────────────────────────────────────────────────

function firstName(s?: string | null) {
  if (!s) return "";
  return s.replace(/^(Mr\.|Mrs\.|Smt\.|Mst\.|Ms\.|Dr\.)\s*/i, "").split(" ")[0];
}
function rupeeShortNum(amount: number): string {
  if (Math.abs(amount) >= 100000) return `${(amount / 100000).toFixed(1)}L`;
  return amount.toLocaleString("en-IN");
}
function todayLabel(): string {
  const d = new Date();
  const day = d.toLocaleDateString("en-GB", { weekday: "long" });
  const date = d.toLocaleDateString("en-GB", { day: "numeric", month: "long" });
  return `Today, ${day} ${date}`;
}
function ddmmyyyy(d: Date): string {
  const day = String(d.getDate()).padStart(2, "0");
  const m   = String(d.getMonth() + 1).padStart(2, "0");
  return `${day}/${m}/${d.getFullYear()}`;
}
function ddmmyyyyToISO(s: string): string {
  const [d, m, y] = s.split("/");
  return `${y}-${m}-${d}`;
}
function monthKeyISO(d: Date): string {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}`;
}
function fmtDay(iso?: string): string {
  if (!iso) return "Revenue";
  const [y, m, d] = iso.split("-").map(Number);
  const dt = new Date(y, (m || 1) - 1, d || 1);
  return dt.toLocaleDateString("en-IN", { weekday: "short", day: "numeric", month: "short" });
}
function dayNum(iso: string): string {
  return String(parseInt(iso.split("-")[2] || "0", 10));
}

const styles = StyleSheet.create({
  row: { flexDirection: "row", gap: spacing.sm },

  statusRow: { flexDirection: "row", alignItems: "center", gap: 6, marginBottom: spacing.sm },
  statusDot: { width: 8, height: 8, borderRadius: 4 },
  statusText: { color: colors.paperDim, fontSize: 12 },
  sectionLabel: {
    color: colors.paperMute, fontSize: 11, letterSpacing: 1.2,
    textTransform: "uppercase", marginTop: spacing.sm, marginBottom: -spacing.xs,
  },

  // Hero
  heroHead: { flexDirection: "row", justifyContent: "space-between", alignItems: "center" },
  heroLabel: { color: colors.paperMute, fontSize: 11, letterSpacing: 1.2, textTransform: "uppercase" },
  todayLink: { color: colors.accent, fontSize: 12, fontWeight: "600" },
  hero: {
    fontFamily: serifFamily, fontSize: 48, color: colors.paper,
    letterSpacing: -1.2, lineHeight: 56, marginTop: 6, fontVariant: ["tabular-nums"],
  },
  heroRupee: { color: colors.paperMute, fontSize: 30 },

  // Candle chart
  candleWrap: { flexDirection: "row", alignItems: "center", marginTop: spacing.md },
  candleArrowBtn: { width: 28, alignItems: "center", justifyContent: "center" },
  candleArrow: { color: colors.accent, fontSize: 24, fontWeight: "600" },
  candleArrowOff: { color: colors.border2 },
  candleRow: { flex: 1, flexDirection: "row", alignItems: "flex-end" },
  candleCol: { flex: 1, alignItems: "center" },
  candleBarArea: { height: 64, justifyContent: "flex-end" },
  candleDay: { color: colors.paperMute, fontSize: 11, marginTop: 5, fontVariant: ["tabular-nums"] },
  candleDayOn: { color: colors.accent, fontWeight: "700" },

  // Recent activity
  recentRow: { flexDirection: "row", alignItems: "center", padding: spacing.md },
  divider: { borderTopWidth: StyleSheet.hairlineWidth, borderTopColor: colors.border },
  recentName: { color: colors.paper, fontSize: 14, fontWeight: "500" },
  recentMeta: { color: colors.paperMute, fontSize: 11, marginTop: 2 },
  recentAmount: { color: colors.paper, fontSize: 13, fontVariant: ["tabular-nums"] },

  dim: { color: colors.paperDim, fontSize: 13 },
});
