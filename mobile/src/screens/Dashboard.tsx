import { useRef, useState } from "react";
import { PanResponder, Pressable, StyleSheet, Text, View } from "react-native";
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
  });

  // Only the unpaid records (small set), so we can total dues by day/month on
  // the device without a dedicated server endpoint.
  const dueQ = useQuery({
    queryKey: ["records", "due-all"],
    queryFn:  () => recordsClient.list({ paid_status: "due", limit: 500 }),
    refetchInterval: REFRESH_MS,
  });

  const s = statsQ.data;
  const refreshing = statsQ.isFetching || recentQ.isFetching || dueQ.isFetching;
  const pendingReview = (s?.reports_pending ?? 0) + (s?.reports_mismatch ?? 0) + (s?.reports_stuck ?? 0);

  // This-month revenue from the daily series (already payable, after discount).
  const series: RevenuePoint[] = s?.revenue_series ?? [];
  const ymISO  = monthKeyISO(new Date());
  const monthRevenue  = series.filter((p) => p.date.startsWith(ymISO)).reduce((a, p) => a + p.revenue, 0);
  const monthBookings = series.filter((p) => p.date.startsWith(ymISO)).reduce((a, p) => a + p.bookings, 0);

  // Outstanding split by day / month from the unpaid records.
  const todayStr = ddmmyyyy(new Date());
  const mmYYYY   = todayStr.slice(3); // "mm/yyyy"
  let dayDue = 0, dayCount = 0, monthDue = 0, monthCount = 0;
  for (const r of dueQ.data?.records ?? []) {
    if (!r.date) continue;
    if (r.date === todayStr) { dayDue += r.balance; dayCount++; }
    if (r.date.slice(3) === mmYYYY) { monthDue += r.balance; monthCount++; }
  }

  function refresh() {
    statsQ.refetch(); recentQ.refetch(); dueQ.refetch();
  }

  return (
    <Screen
      crumb={todayLabel()}
      title={`Hello, ${firstName(auth.user?.full_name) || auth.user?.username}.`}
      refreshing={refreshing}
      onRefresh={refresh}
      onMenu={isOwner ? () => setShowMenu(true) : undefined}
    >
      {/* Hero — scrub the bars to see any day's revenue */}
      <Card>
        <RevenueScrubber series={series} reportsSentToday={s?.reports_sent_today ?? 0} />
      </Card>

      {/* KPIs */}
      <View style={styles.row}>
        <StatTile
          label="Total revenue"
          value={`₹${rupeeShortNum(monthRevenue)}`}
          hint={`this month · ${monthBookings} bills`}
        />
        <StatTile
          label="Total records"
          value={(s?.today_records ?? 0).toLocaleString("en-IN")}
          hint="today"
        />
      </View>
      <View style={styles.row}>
        <StatTile
          label="Outstanding"
          value={`₹${dayDue.toLocaleString("en-IN")}`}
          hint={`today · ${dayCount} record${dayCount === 1 ? "" : "s"}`}
          tone={dayDue > 0 ? "bad" : "good"}
        />
        <StatTile
          label="Collected"
          value={`₹${rupeeShortNum(s?.total_collected ?? 0)}`}
          hint="received so far"
        />
      </View>
      <View style={styles.row}>
        <StatTile
          label="Collection rate"
          value={`${Math.round((s?.collection_rate ?? 0) * 100)}%`}
          hint="collected ÷ payable"
          tone={s && s.collection_rate < 0.75 ? "warn" : "good"}
        />
        <StatTile
          label="Avg bill"
          value={`₹${rupeeShortNum(Math.round(s?.avg_bill_value ?? 0))}`}
          hint="payable / bill"
        />
      </View>
      {/* Month outstanding — kept at the bottom as a lower-priority summary */}
      <View style={styles.row}>
        <StatTile
          label="Outstanding"
          value={`₹${monthDue.toLocaleString("en-IN")}`}
          hint={`this month · ${monthCount} record${monthCount === 1 ? "" : "s"}`}
        />
      </View>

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

      {/* Recent activity */}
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
              <Text style={styles.recentName} numberOfLines={1}>
                {r.patient_name || "—"}
              </Text>
              <Text style={styles.recentMeta} numberOfLines={1}>
                <Text style={{ fontFamily: monoFamily }}>{r.patient_id}</Text>
                {"  ·  "}{r.date} · {relativeTime(r.updated_at)}
              </Text>
            </View>
            <View style={{ alignItems: "flex-end", gap: 4 }}>
              <Text style={styles.recentAmount}>
                ₹{(r.total_charged ?? 0).toLocaleString("en-IN")}
              </Text>
              {r.report_sent
                ? <Badge tone="info" dot>Sent</Badge>
                : r.report_ready
                  ? <Badge tone="accent" dot>Ready</Badge>
                  : <Badge tone="neutral" dot>Pending</Badge>}
            </View>
          </Pressable>
        ))}
      </Card>

      {isOwner && (
        <OwnerMenu visible={showMenu} onClose={() => setShowMenu(false)} />
      )}
    </Screen>
  );
}

// ── Revenue hero with a draggable day scrubber ───────────────────────────
// Slide a finger across the bars to select any day in the 30-day series; the
// big number, label and bookings update to that day.

function RevenueScrubber({
  series, reportsSentToday,
}: { series: RevenuePoint[]; reportsSentToday: number }) {
  const [selIdx, setSelIdx] = useState<number | null>(null); // null = follow today
  const widthRef = useRef(0);
  const lenRef = useRef(series.length);
  lenRef.current = series.length;

  function pick(x: number) {
    const w = widthRef.current, n = lenRef.current;
    if (w <= 0 || n <= 0) return;
    setSelIdx(Math.max(0, Math.min(n - 1, Math.floor((x / w) * n))));
  }

  const pan = useRef(
    PanResponder.create({
      onStartShouldSetPanResponder: () => true,
      onMoveShouldSetPanResponder: () => true,
      onPanResponderGrant: (e) => pick(e.nativeEvent.locationX),
      onPanResponderMove:  (e) => pick(e.nativeEvent.locationX),
    }),
  ).current;

  if (series.length === 0) {
    return (
      <>
        <Text style={styles.heroLabel}>Today's revenue</Text>
        <Text style={styles.hero}><Text style={styles.heroRupee}>₹</Text>0</Text>
      </>
    );
  }

  const lastIdx = series.length - 1;
  const idx = selIdx == null ? lastIdx : Math.min(selIdx, lastIdx);
  const point = series[idx];
  const isToday = idx === lastIdx;
  const max = Math.max(1, ...series.map((p) => p.revenue));

  return (
    <>
      <Text style={styles.heroLabel}>
        {isToday ? "Today's revenue" : fmtDay(point.date)}
      </Text>
      <Text style={styles.hero}>
        <Text style={styles.heroRupee}>₹</Text>
        {(point.revenue ?? 0).toLocaleString("en-IN")}
      </Text>
      <View style={styles.heroSubRow}>
        <Text style={styles.heroSub}>{point.bookings} bookings</Text>
        {isToday && (
          <>
            <Text style={styles.heroDot}>·</Text>
            <Text style={styles.heroSub}>{reportsSentToday} reports sent</Text>
          </>
        )}
      </View>

      {series.length >= 2 && (
        <View
          {...pan.panHandlers}
          onLayout={(e) => { widthRef.current = e.nativeEvent.layout.width; }}
          style={styles.scrubArea}
        >
          <View style={styles.bars}>
            {series.map((p, i) => (
              <View
                key={p.date}
                style={{
                  flex: 1,
                  height: Math.max(2, (p.revenue / max) * 34),
                  backgroundColor: colors.accent,
                  opacity: i === idx ? 1 : 0.3,
                  borderRadius: 1,
                }}
              />
            ))}
          </View>
        </View>
      )}
      {series.length >= 2 && (
        isToday
          ? <Text style={styles.scrubHint}>slide over the bars to see earlier days</Text>
          : <Pressable onPress={() => setSelIdx(null)} hitSlop={8}>
              <Text style={styles.scrubReset}>‹ back to today</Text>
            </Pressable>
      )}
    </>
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

// Records carry dd/mm/yyyy dates; the revenue series carries ISO yyyy-mm.
function ddmmyyyy(d: Date): string {
  const day = String(d.getDate()).padStart(2, "0");
  const m   = String(d.getMonth() + 1).padStart(2, "0");
  return `${day}/${m}/${d.getFullYear()}`;
}
function monthKeyISO(d: Date): string {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}`;
}
function fmtDay(iso: string): string {
  const [y, m, d] = iso.split("-").map(Number);
  const dt = new Date(y, (m || 1) - 1, d || 1);
  return dt.toLocaleDateString("en-IN", { weekday: "short", day: "numeric", month: "short" });
}

const styles = StyleSheet.create({
  row: { flexDirection: "row", gap: spacing.sm },
  sectionLabel: {
    color: colors.paperMute,
    fontSize: 11,
    letterSpacing: 1.2,
    textTransform: "uppercase",
    marginTop: spacing.sm,
    marginBottom: -spacing.xs,
  },

  // Hero
  heroLabel: {
    color: colors.paperMute, fontSize: 11,
    letterSpacing: 1.2, textTransform: "uppercase",
  },
  hero: {
    fontFamily: serifFamily,
    fontSize: 48, color: colors.paper,
    letterSpacing: -1.2,
    lineHeight: 56,
    marginTop: 6,
    fontVariant: ["tabular-nums"],
  },
  heroRupee: { color: colors.paperMute, fontSize: 30 },
  heroSubRow: { flexDirection: "row", marginTop: 10, gap: 8, alignItems: "center" },
  heroSub:    { color: colors.paperDim, fontSize: 12 },
  heroDot:    { color: colors.paperMute, fontSize: 12 },

  // 30-day revenue bars + scrubber
  scrubArea: { marginTop: spacing.md, paddingVertical: 8 },
  bars: {
    flexDirection: "row",
    alignItems: "flex-end",
    height: 34,
    gap: 1.5,
  },
  scrubHint: {
    color: colors.paperMute, fontSize: 10,
    textAlign: "center", marginTop: 6, letterSpacing: 0.4,
  },
  scrubReset: {
    color: colors.accent, fontSize: 11.5,
    textAlign: "center", marginTop: 6,
  },

  // Recent activity rows
  recentRow: {
    flexDirection: "row",
    alignItems: "center",
    padding: spacing.md,
  },
  divider: { borderTopWidth: StyleSheet.hairlineWidth, borderTopColor: colors.border },
  recentName: { color: colors.paper, fontSize: 14, fontWeight: "500" },
  recentMeta: { color: colors.paperMute, fontSize: 11, marginTop: 2 },
  recentAmount: {
    color: colors.paper, fontSize: 13,
    fontVariant: ["tabular-nums"],
  },

  dim: { color: colors.paperDim, fontSize: 13 },
});
