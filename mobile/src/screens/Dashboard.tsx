import { useState } from "react";
import { Pressable, StyleSheet, Text, View } from "react-native";
import { useNavigation } from "@react-navigation/native";
import type { NativeStackNavigationProp } from "@react-navigation/native-stack";
import { useQuery } from "@tanstack/react-query";
import { relativeTime } from "@ragini/shared";
import type { RevenuePoint, Stats } from "@ragini/shared";

import { recordsClient, statsClient } from "@/auth/api";
import { useAuth } from "@/auth/useAuth";
import ActionCard from "@/components/ActionCard";
import Avatar from "@/components/Avatar";
import Badge from "@/components/Badge";
import Card from "@/components/Card";
import OwnerMenu from "@/components/OwnerMenu";
import Screen from "@/components/Screen";
import StatTile from "@/components/StatTile";
import { colors, monoFamily, serifFamily, spacing, text } from "@/theme";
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

  const s = statsQ.data;
  const refreshing = statsQ.isFetching || recentQ.isFetching;
  const pendingReview = (s?.reports_pending ?? 0) + (s?.reports_mismatch ?? 0) + (s?.reports_stuck ?? 0);

  function refresh() {
    statsQ.refetch(); recentQ.refetch();
  }

  return (
    <Screen
      crumb={todayLabel()}
      title={`Hello, ${firstName(auth.user?.full_name) || auth.user?.username}.`}
      refreshing={refreshing}
      onRefresh={refresh}
      onMenu={isOwner ? () => setShowMenu(true) : undefined}
    >
      {/* Hero — today's revenue + 30-day trend */}
      <Card>
        <Text style={styles.heroLabel}>Today's revenue</Text>
        <Text style={styles.hero}>
          <Text style={styles.heroRupee}>₹</Text>
          {(s?.today_revenue ?? 0).toLocaleString("en-IN")}
        </Text>
        <View style={styles.heroSubRow}>
          <Text style={styles.heroSub}>{s?.today_records ?? "—"} bookings</Text>
          <Text style={styles.heroDot}>·</Text>
          <Text style={styles.heroSub}>{s?.reports_sent_today ?? "—"} reports sent</Text>
        </View>
        <RevenueBars series={s?.revenue_series ?? []} />
      </Card>

      {/* KPIs */}
      <View style={styles.row}>
        <StatTile
          label="Total revenue"
          value={`₹${rupeeShortNum(s?.total_revenue ?? 0)}`}
          hint="payable · all-time"
        />
        <StatTile
          label="Collected"
          value={`₹${rupeeShortNum(s?.total_collected ?? 0)}`}
          hint="received so far"
        />
      </View>
      <View style={styles.row}>
        <StatTile
          label="Outstanding"
          value={`₹${(s?.total_due ?? 0).toLocaleString("en-IN")}`}
          hint={s ? `${s.due_count} record${s.due_count === 1 ? "" : "s"}` : ""}
          tone={s && s.total_due > 0 ? "bad" : "good"}
        />
        <StatTile
          label="Discounts"
          value={`₹${rupeeShortNum(s?.total_discount ?? 0)}`}
          hint="all-time"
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
      <View style={styles.row}>
        <StatTile
          label="Total records"
          value={(s?.total_records ?? 0).toLocaleString("en-IN")}
          hint="all-time"
        />
        <StatTile
          label="Reports ready"
          value={(s?.reports_ready ?? 0).toLocaleString("en-IN")}
          hint="awaiting send"
          tone={s && s.reports_ready > 0 ? "accent" : "neutral"}
        />
      </View>

      {/* Dues aging */}
      <DuesAging s={s} />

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

// ── 30-day revenue sparkline (View-based bars, no SVG dep) ───────────────

function RevenueBars({ series }: { series: RevenuePoint[] }) {
  if (series.length < 2) return null;
  const max = Math.max(1, ...series.map((p) => p.revenue));
  return (
    <View style={styles.bars}>
      {series.map((p, i) => (
        <View
          key={p.date}
          style={{
            flex: 1,
            height: Math.max(2, (p.revenue / max) * 34),
            backgroundColor: colors.accent,
            opacity: i === series.length - 1 ? 1 : 0.45,
            borderRadius: 1,
          }}
        />
      ))}
    </View>
  );
}

// ── Dues aging (stacked bar + buckets) ───────────────────────────────────

function DuesAging({ s }: { s?: Stats }) {
  if (!s) return null;
  const b0 = s.dues_0_7, b1 = s.dues_8_30, b2 = s.dues_30_plus;
  const total = b0 + b1 + b2;
  return (
    <Card>
      <View style={styles.agingHead}>
        <Text style={text.label}>Outstanding dues by age</Text>
        <Text style={styles.agingTotal}>₹{total.toLocaleString("en-IN")} total</Text>
      </View>
      {total === 0 ? (
        <Text style={[styles.dim, { marginTop: spacing.sm }]}>No outstanding dues.</Text>
      ) : (
        <>
          <View style={styles.agingBar}>
            {b0 > 0 && <View style={{ flex: b0, backgroundColor: colors.good }} />}
            {b1 > 0 && <View style={{ flex: b1, backgroundColor: colors.warn }} />}
            {b2 > 0 && <View style={{ flex: b2, backgroundColor: colors.bad }} />}
          </View>
          <View style={styles.agingBuckets}>
            <AgeBucket label="0–7 days"  amount={b0} color={colors.good} total={total} />
            <AgeBucket label="8–30 days" amount={b1} color={colors.warn} total={total} />
            <AgeBucket label="30+ days"  amount={b2} color={colors.bad}  total={total} />
          </View>
        </>
      )}
    </Card>
  );
}

function AgeBucket({
  label, amount, color, total,
}: { label: string; amount: number; color: string; total: number }) {
  const pct = total > 0 ? Math.round((amount / total) * 100) : 0;
  return (
    <View style={{ flex: 1 }}>
      <View style={styles.agingDotRow}>
        <View style={[styles.agingDot, { backgroundColor: color }]} />
        <Text style={styles.agingBucketLabel}>{label}</Text>
      </View>
      <Text style={styles.agingAmount}>₹{rupeeShortNum(amount)}</Text>
      <Text style={styles.agingPct}>{pct}% of dues</Text>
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

  // 30-day revenue bars
  bars: {
    flexDirection: "row",
    alignItems: "flex-end",
    height: 34,
    gap: 1.5,
    marginTop: spacing.md,
  },

  // Dues aging
  agingHead: {
    flexDirection: "row",
    justifyContent: "space-between",
    alignItems: "center",
  },
  agingTotal: { color: colors.paperDim, fontSize: 12 },
  agingBar: {
    flexDirection: "row",
    height: 10,
    borderRadius: 5,
    overflow: "hidden",
    backgroundColor: colors.cardalt,
    marginTop: spacing.md,
  },
  agingBuckets: { flexDirection: "row", gap: spacing.md, marginTop: spacing.md },
  agingDotRow:  { flexDirection: "row", alignItems: "center", gap: 5 },
  agingDot:     { width: 8, height: 8, borderRadius: 4 },
  agingBucketLabel: {
    color: colors.paperMute, fontSize: 10,
    textTransform: "uppercase", letterSpacing: 0.8,
  },
  agingAmount: {
    color: colors.paper, fontSize: 16,
    fontVariant: ["tabular-nums"], marginTop: 4,
  },
  agingPct: { color: colors.paperMute, fontSize: 10.5, marginTop: 1 },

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
