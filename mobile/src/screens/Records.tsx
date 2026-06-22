import { useMemo, useState } from "react";
import {
  FlatList,
  Platform,
  Pressable,
  RefreshControl,
  StyleSheet,
  Text,
  TextInput,
  View,
} from "react-native";
import { SafeAreaView } from "react-native-safe-area-context";
import DateTimePicker, {
  type DateTimePickerEvent,
} from "@react-native-community/datetimepicker";
import { useInfiniteQuery, useQuery } from "@tanstack/react-query";
import { useNavigation } from "@react-navigation/native";
import type { NativeStackNavigationProp } from "@react-navigation/native-stack";
import { relativeTime } from "@ragini/shared";
import type { RecordSummary, RecordsQuery } from "@ragini/shared";

import { recordsClient } from "@/auth/api";
import Avatar from "@/components/Avatar";
import Badge from "@/components/Badge";
import Chip from "@/components/Chip";
import { useDebounce } from "@/hooks/useDebounce";
import { colors, monoFamily, radius, serifFamily, spacing } from "@/theme";
import type { RootStackParamList } from "@/navigation/types";

const PAGE_SIZE = 100;

type PaidFilter   = "" | "paid" | "due";
type ReportFilter = "" | "pending" | "ready" | "sent";

export default function Records() {
  const nav = useNavigation<NativeStackNavigationProp<RootStackParamList>>();

  const [search,       setSearch]       = useState("");
  const [paidStatus,   setPaidStatus]   = useState<PaidFilter>("");
  const [reportStatus, setReportStatus] = useState<ReportFilter>("");
  const [date,         setDate]         = useState<Date | null>(() => new Date());
  const [showPicker,   setShowPicker]   = useState(false);

  const dSearch = useDebounce(search, 300);
  const apiDate = date ? ddmmyyyy(date) : undefined;

  // Date stepper: ◀ ▶ move one day; "All" clears; 📅 opens the picker.
  const today0 = startOfDay(new Date());
  const atToday = !!date && ddmmyyyy(date) === ddmmyyyy(today0);
  function stepDay(delta: number) {
    if (!date) { setDate(today0); return; }          // from "All" → land on today
    const d = startOfDay(date);
    d.setDate(d.getDate() + delta);
    if (d.getTime() > today0.getTime()) return;       // never go into the future
    setDate(d);
  }

  const q = useInfiniteQuery({
    queryKey: ["records", dSearch, paidStatus, reportStatus, apiDate],
    initialPageParam: 0,
    refetchInterval: 5000,            // live — pick up new bookings without a manual pull-to-refresh
    queryFn: ({ pageParam }) => {
      const params: RecordsQuery = {
        limit: PAGE_SIZE,
        offset: (pageParam as number) * PAGE_SIZE,
      };
      if (dSearch)       params.search        = dSearch;
      if (paidStatus)    params.paid_status   = paidStatus;
      if (reportStatus)  params.report_status = reportStatus;
      if (apiDate)       params.date          = apiDate;
      return recordsClient.list(params);
    },
    getNextPageParam: (lastPage, allPages) => {
      const fetched = allPages.reduce((n, p) => n + p.records.length, 0);
      return fetched < lastPage.total ? allPages.length : undefined;
    },
  });

  // For a single-day view (one page → exact) sort by serial descending. For
  // "All dates" keep the server's order (id desc) so paginated loads don't
  // reshuffle as you scroll.
  const rows: RecordSummary[] = useMemo(() => {
    const all = q.data?.pages.flatMap((p) => p.records) ?? [];
    return date ? [...all].sort((a, b) => serialNum(b) - serialNum(a)) : all;
  }, [q.data, date]);
  const total = q.data?.pages[0]?.total ?? 0;

  // Missing-serial check for the SELECTED day (or today when "All dates").
  // Uses its own query so pay/report filters don't change the serial set.
  const missDate    = date ?? new Date();
  const missDateStr = ddmmyyyy(missDate);
  const missLabel   = missDateStr === ddmmyyyy(new Date())
    ? "today"
    : missDate.toLocaleDateString("en-IN", { day: "numeric", month: "short" });
  const missQ = useQuery({
    queryKey: ["records", "serials", missDateStr],
    queryFn:  () => recordsClient.list({ date: missDateStr, limit: 500 }),
    refetchInterval: 5000,
  });
  const missing = useMemo(
    () => computeMissingSerials(missQ.data?.records ?? []),
    [missQ.data],
  );

  return (
    <SafeAreaView style={s.root} edges={["top"]}>
      {/* Header */}
      <View style={s.header}>
        <Text style={s.crumb}>
          {q.isLoading
            ? "Loading…"
            : `${total.toLocaleString("en-IN")} record${total === 1 ? "" : "s"}`}
        </Text>
        <Text style={s.title}>Records</Text>
      </View>

      {/* Missing serials for the selected day */}
      {!missQ.isLoading && <MissingToday missing={missing} label={missLabel} />}

      {/* Search */}
      <View style={{ paddingHorizontal: spacing.lg, paddingBottom: spacing.sm }}>
        <TextInput
          style={s.search}
          placeholder="Search patient name, ID or serial…"
          placeholderTextColor={colors.paperMute}
          cursorColor={colors.paper}
          value={search}
          onChangeText={setSearch}
          autoCapitalize="none"
          autoCorrect={false}
        />
      </View>

      {/* Date — stepper: All · ◀ · day (tap = calendar) · ▶ · 📅. No scroll. */}
      <Text style={s.groupLabel}>Date</Text>
      <View style={s.dateBar}>
        <Pressable style={[s.allChip, !date && s.allChipOn]} onPress={() => setDate(null)}>
          <Text style={[s.allChipTxt, !date && s.chipTxtOn]}>All</Text>
        </Pressable>
        <Pressable style={s.stepArrow} hitSlop={8} onPress={() => stepDay(-1)}>
          <Text style={s.stepArrowTxt}>‹</Text>
        </Pressable>
        <Pressable style={s.stepCenter} onPress={() => setShowPicker(true)}>
          <Text style={s.stepCenterTxt} numberOfLines={1}>
            {date ? dateLabel(date) : "All dates"}
          </Text>
        </Pressable>
        <Pressable
          style={s.stepArrow}
          hitSlop={8}
          disabled={!date || atToday}
          onPress={() => stepDay(1)}
        >
          <Text style={[s.stepArrowTxt, (!date || atToday) && s.stepArrowOff]}>›</Text>
        </Pressable>
        <Pressable style={s.calBtn} onPress={() => setShowPicker(true)}>
          <Text style={s.calIcon}>📅</Text>
        </Pressable>
      </View>
      {showPicker && (
        <DateTimePicker
          value={date ?? new Date()}
          mode="date"
          display={Platform.OS === "ios" ? "inline" : "default"}
          onChange={(event: DateTimePickerEvent, selected?: Date) => {
            if (Platform.OS !== "ios") setShowPicker(false);
            if (event.type === "set" && selected) setDate(selected);
            else if (event.type === "dismissed") setShowPicker(false);
          }}
        />
      )}
      {showPicker && Platform.OS === "ios" && (
        <Pressable style={s.doneBtn} onPress={() => setShowPicker(false)}>
          <Text style={s.doneText}>Done</Text>
        </Pressable>
      )}

      {/* Filters — Pay + Report on their own wrapping rows, never clipped */}
      <View style={s.sectionDivider} />
      <View style={s.filterRow}>
        <Text style={s.filterLabel}>Pay</Text>
        <Chip on={paidStatus === ""}     onPress={() => setPaidStatus("")}>All</Chip>
        <Chip on={paidStatus === "paid"} onPress={() => setPaidStatus("paid")}>Paid</Chip>
        <Chip on={paidStatus === "due"}  onPress={() => setPaidStatus("due")}>Has dues</Chip>
      </View>
      <View style={s.filterRow}>
        <Text style={s.filterLabel}>Report</Text>
        <Chip on={reportStatus === ""}        onPress={() => setReportStatus("")}>All</Chip>
        <Chip on={reportStatus === "pending"} onPress={() => setReportStatus("pending")}>Pending</Chip>
        <Chip on={reportStatus === "ready"}   onPress={() => setReportStatus("ready")}>Ready</Chip>
        <Chip on={reportStatus === "sent"}    onPress={() => setReportStatus("sent")}>Sent</Chip>
      </View>

      {/* List */}
      <FlatList
        data={rows}
        keyExtractor={(r) => String(r.id)}
        contentContainerStyle={{
          paddingHorizontal: spacing.lg,
          paddingTop: spacing.sm,
          paddingBottom: spacing.xxl,
        }}
        ItemSeparatorComponent={() => <View style={{ height: spacing.sm }} />}
        ListEmptyComponent={
          !q.isLoading
            ? <Text style={[s.dim, { textAlign: "center", marginTop: spacing.xl }]}>
                No records match these filters.
              </Text>
            : null
        }
        renderItem={({ item }) => (
          <RecordRow r={item} onPress={() => nav.navigate("RecordDetail", { id: item.id })} />
        )}
        refreshControl={
          <RefreshControl
            refreshing={q.isRefetching && !q.isFetchingNextPage}
            onRefresh={() => q.refetch()}
            tintColor={colors.accent}
          />
        }
        onEndReachedThreshold={0.3}
        onEndReached={() => {
          if (q.hasNextPage && !q.isFetchingNextPage) q.fetchNextPage();
        }}
        ListFooterComponent={
          q.isFetchingNextPage
            ? <Text style={[s.dim, { textAlign: "center", padding: spacing.md }]}>
                Loading more…
              </Text>
            : null
        }
      />
    </SafeAreaView>
  );
}

// ── Row ────────────────────────────────────────────────────────────

function RecordRow({ r, onPress }: { r: RecordSummary; onPress: () => void }) {
  const paid = r.balance === 0;
  return (
    <Pressable
      style={({ pressed }) => [
        s.row,
        pressed && { backgroundColor: colors.cardalt },
      ]}
      onPress={onPress}
    >
      <Avatar name={r.patient_name} size={36} />
      <View style={{ flex: 1, minWidth: 0, marginLeft: spacing.sm }}>
        <Text style={s.rowName} numberOfLines={1}>
          {r.patient_name || "—"}
        </Text>
        <Text style={s.rowMeta} numberOfLines={1}>
          <Text style={s.rowSerial}>Sl# {r.serial_no ?? "—"}</Text>
          {"   ·   "}
          <Text style={{ fontFamily: monoFamily }}>{r.patient_id}</Text>
          {"  ·  "}{r.date}
        </Text>
        {r.phone_number && (
          <Text style={s.rowPhone} numberOfLines={1}>📞 {r.phone_number}</Text>
        )}
      </View>
      <View style={{ alignItems: "flex-end", gap: 4, marginLeft: spacing.md }}>
        <Text style={s.rowAmount}>
          ₹{((r.total_charged ?? 0) - (r.discount ?? 0)).toLocaleString("en-IN")}
        </Text>
        {r.balance > 0 && (
          <Text style={s.rowDue}>Due ₹{r.balance.toLocaleString("en-IN")}</Text>
        )}
        <View style={{ flexDirection: "row", gap: 4 }}>
          <Badge tone={paid ? "good" : "bad"} dot>
            {paid ? "Paid" : "Due"}
          </Badge>
          {r.report_sent
            ? <Badge tone="info" dot>Sent</Badge>
            : r.report_ready
              ? <Badge tone="accent" dot>Ready</Badge>
              : <Badge tone="neutral" dot>Pending</Badge>}
        </View>
        <Text style={s.rowTime}>{relativeTime(r.updated_at)}</Text>
      </View>
    </Pressable>
  );
}

// ── Missing-serials banner ─────────────────────────────────────────────

function MissingToday({ missing, label }: { missing: number[]; label: string }) {
  const none = missing.length === 0;
  const shown = missing.slice(0, 20);
  const extra = missing.length - shown.length;
  return (
    <View style={[s.missCard, { borderColor: none ? colors.border : colors.bad }]}>
      <Text style={s.missLabel}>
        Missing serials · {label}{none ? "" : ` (${missing.length})`}
      </Text>
      <Text
        style={[s.missValue, { color: none ? colors.paperMute : colors.bad }]}
        numberOfLines={2}
      >
        {none
          ? "None — all serials accounted for ✓"
          : shown.join(",  ") + (extra > 0 ? `  +${extra} more` : "")}
      </Text>
    </View>
  );
}

// ── Styles ─────────────────────────────────────────────────────────────

const s = StyleSheet.create({
  root: { flex: 1, backgroundColor: colors.bg },

  header: {
    paddingHorizontal: spacing.lg,
    paddingTop: spacing.lg,
    paddingBottom: spacing.sm,
  },
  crumb: {
    color: colors.paperMute,
    fontSize: 11,
    letterSpacing: 1.2,
    textTransform: "uppercase",
    marginBottom: 4,
  },
  title: {
    fontFamily: serifFamily,
    fontSize: 26,
    color: colors.paper,
    letterSpacing: -0.5,
  },

  search: {
    backgroundColor: colors.cardalt,
    borderRadius: radius.sm,
    paddingHorizontal: spacing.md,
    paddingVertical: 10,
    color: colors.paper,
    borderWidth: 1,
    borderColor: colors.border2,
    fontSize: 13,
  },

  groupLabel: {
    color: colors.paperMute, fontSize: 10,
    textTransform: "uppercase", letterSpacing: 1.2,
    paddingHorizontal: spacing.lg, marginBottom: 6,
  },
  // Date stepper row — fixed layout, no horizontal scroll → nothing clipped.
  dateBar: {
    flexDirection: "row",
    alignItems: "center",
    gap: 6,
    paddingHorizontal: spacing.lg,
    paddingBottom: spacing.md,
  },
  allChip: {
    height: 34, paddingHorizontal: 14, borderRadius: 999,
    backgroundColor: colors.cardalt, borderWidth: 1, borderColor: colors.border2,
    alignItems: "center", justifyContent: "center",
  },
  allChipOn:  { backgroundColor: colors.accentSoft, borderColor: "transparent" },
  allChipTxt: { fontSize: 13, color: colors.paper2 },
  chipTxtOn:  { color: colors.accent2, fontWeight: "600" },
  stepArrow: {
    width: 34, height: 34, borderRadius: 999,
    backgroundColor: colors.cardalt, borderWidth: 1, borderColor: colors.border2,
    alignItems: "center", justifyContent: "center",
  },
  stepArrowTxt: { color: colors.accent, fontSize: 20, fontWeight: "700", lineHeight: 22 },
  stepArrowOff: { color: colors.border2 },
  stepCenter: {
    flex: 1, height: 34, borderRadius: 999, paddingHorizontal: 10,
    backgroundColor: colors.cardalt, borderWidth: 1, borderColor: colors.border2,
    alignItems: "center", justifyContent: "center",
  },
  stepCenterTxt: { fontSize: 13, color: colors.paper, fontWeight: "500" },
  calBtn: {
    width: 34, height: 34, borderRadius: 999,
    backgroundColor: colors.cardalt, borderWidth: 1, borderColor: colors.border2,
    alignItems: "center", justifyContent: "center",
  },
  calIcon: { fontSize: 15 },

  sectionDivider: {
    height: StyleSheet.hairlineWidth,
    backgroundColor: colors.border2,
    marginHorizontal: spacing.lg,
    marginBottom: spacing.sm,
  },

  missCard: {
    marginHorizontal: spacing.lg,
    marginBottom: spacing.sm,
    backgroundColor: colors.card,
    borderRadius: radius.sm,
    borderWidth: 1,
    paddingHorizontal: spacing.md,
    paddingVertical: 8,
  },
  missLabel: {
    color: colors.paperMute, fontSize: 10,
    textTransform: "uppercase", letterSpacing: 1,
  },
  missValue: {
    fontSize: 13, marginTop: 2, fontWeight: "600", fontVariant: ["tabular-nums"],
  },

  doneBtn: { alignSelf: "flex-end", paddingHorizontal: spacing.lg, paddingVertical: spacing.sm },
  doneText: { color: colors.accent, fontSize: 14, fontWeight: "600" },

  // Pay / Report filters — wrap to the next line instead of clipping.
  filterRow: {
    flexDirection: "row",
    flexWrap: "wrap",
    alignItems: "center",
    gap: 6,
    paddingHorizontal: spacing.lg,
    paddingBottom: spacing.sm,
  },
  filterLabel: {
    color: colors.paperMute, fontSize: 10.5,
    textTransform: "uppercase", letterSpacing: 1.2,
    marginRight: 6,
  },

  row: {
    flexDirection: "row",
    alignItems: "center",
    backgroundColor: colors.card,
    borderRadius: radius.md,
    padding: spacing.md,
    borderWidth: StyleSheet.hairlineWidth,
    borderColor: colors.border,
  },
  rowName:   { color: colors.paper, fontSize: 14, fontWeight: "500" },
  rowMeta:   { color: colors.paperMute, fontSize: 11, marginTop: 2 },
  rowSerial: { color: colors.paper, fontSize: 11.5, fontWeight: "700" },
  rowPhone:  { color: colors.paperMute, fontSize: 11, marginTop: 2 },
  rowAmount: { color: colors.paper, fontSize: 13, fontVariant: ["tabular-nums"] },
  rowDue:    { color: colors.bad, fontSize: 11, fontVariant: ["tabular-nums"] },
  rowTime:   { color: colors.paperMute, fontSize: 10 },

  dim: { color: colors.paperDim, fontSize: 13 },
});

// The records API filters dates as dd/mm/yyyy.
function ddmmyyyy(d: Date): string {
  const day = String(d.getDate()).padStart(2, "0");
  const m   = String(d.getMonth() + 1).padStart(2, "0");
  return `${day}/${m}/${d.getFullYear()}`;
}
function startOfDay(d: Date): Date {
  const x = new Date(d);
  x.setHours(0, 0, 0, 0);
  return x;
}
function dateLabel(d: Date): string {
  const today = ddmmyyyy(new Date());
  const y = new Date(); y.setDate(y.getDate() - 1);
  const dm = d.toLocaleDateString("en-IN", { day: "numeric", month: "short" });
  if (ddmmyyyy(d) === today)        return `Today, ${dm}`;
  if (ddmmyyyy(d) === ddmmyyyy(y))  return `Yesterday, ${dm}`;
  return d.toLocaleDateString("en-IN", { weekday: "short", day: "numeric", month: "short" });
}

// Numeric serial for descending sort; non-numeric serials sink to the bottom.
function serialNum(r: RecordSummary): number {
  const n = parseInt((r.serial_no ?? "").trim(), 10);
  return Number.isFinite(n) ? n : -Infinity;
}

// Serials missing from TODAY's bookings. Each thousands-band (0–999, 1xxx,
// 2xxx, 3xxx, 4xxx, …) is its own independent series, so the jump from one
// band to another (e.g. 26 → 2001) never flags the whole range between them —
// only true gaps WITHIN a band are reported.
function computeMissingSerials(records: RecordSummary[]): number[] {
  const bands = new Map<number, number[]>();
  for (const r of records) {
    const sv = (r.serial_no ?? "").trim();
    if (!/^\d+$/.test(sv)) continue;            // ignore non-numeric serials
    const n = parseInt(sv, 10);
    const band = Math.floor(n / 1000);          // 25→0, 2001→2, 3001→3, 4500→4
    (bands.get(band) ?? bands.set(band, []).get(band)!).push(n);
  }
  const gaps = (arr: number[]): number[] => {
    if (arr.length < 2) return [];
    const set = new Set(arr);
    const out: number[] = [];
    for (let i = Math.min(...arr) + 1; i < Math.max(...arr); i++) {
      if (!set.has(i)) out.push(i);
    }
    return out;
  };
  const missing: number[] = [];
  for (const arr of bands.values()) missing.push(...gaps(arr));
  return missing.sort((a, b) => a - b);
}
