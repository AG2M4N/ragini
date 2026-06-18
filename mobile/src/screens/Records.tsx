import { useMemo, useState } from "react";
import {
  FlatList,
  Platform,
  Pressable,
  RefreshControl,
  ScrollView,
  StyleSheet,
  Text,
  TextInput,
  View,
} from "react-native";
import { SafeAreaView } from "react-native-safe-area-context";
import DateTimePicker, {
  type DateTimePickerEvent,
} from "@react-native-community/datetimepicker";
import { useInfiniteQuery } from "@tanstack/react-query";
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

  // Past 7 days as quick-pick pills (today first).
  const week = useMemo(() => {
    const base = new Date();
    base.setHours(0, 0, 0, 0);
    return Array.from({ length: 7 }, (_, i) => {
      const d = new Date(base);
      d.setDate(base.getDate() - i);
      return {
        d,
        key:   ddmmyyyy(d),
        label: i === 0 ? "Today" : i === 1 ? "Yesterday"
                       : d.toLocaleDateString("en-IN", { weekday: "short" }),
        sub:   d.toLocaleDateString("en-IN", { day: "numeric", month: "short" }),
      };
    });
  }, []);
  const dateKey     = date ? ddmmyyyy(date) : null;
  const dateIsOther = !!date && !week.some((w) => w.key === dateKey);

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

  const rows: RecordSummary[] = q.data?.pages.flatMap((p) => p.records) ?? [];
  const total = q.data?.pages[0]?.total ?? 0;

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

      {/* Day selector — quick access to the past week */}
      <ScrollView
        horizontal
        showsHorizontalScrollIndicator={false}
        contentContainerStyle={s.dayRow}
      >
        <DayPill label="All" sub="dates" on={!date} onPress={() => setDate(null)} />
        {week.map((w) => (
          <DayPill
            key={w.key}
            label={w.label}
            sub={w.sub}
            on={dateKey === w.key}
            onPress={() => setDate(w.d)}
          />
        ))}
      </ScrollView>

      {/* Any other date via the native picker */}
      <View style={s.otherDateRow}>
        <Pressable
          style={[s.dateBtn, dateIsOther && s.dateBtnOn]}
          onPress={() => setShowPicker(true)}
        >
          <Text style={s.dateBtnLabel}>
            {dateIsOther && date ? ddmmyyyy(date) : "Pick another date"}
          </Text>
          <Text style={s.dateChevron}>▾</Text>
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

      {/* Filter chips */}
      <ScrollView
        horizontal
        showsHorizontalScrollIndicator={false}
        contentContainerStyle={s.chipsRow}
      >
        <Text style={s.chipLabel}>Pay</Text>
        <Chip on={paidStatus === ""}     onPress={() => setPaidStatus("")}>All</Chip>
        <Chip on={paidStatus === "paid"} onPress={() => setPaidStatus("paid")}>Paid</Chip>
        <Chip on={paidStatus === "due"}  onPress={() => setPaidStatus("due")}>Has dues</Chip>
        <View style={s.chipDivider} />
        <Text style={s.chipLabel}>Report</Text>
        <Chip on={reportStatus === ""}         onPress={() => setReportStatus("")}>All</Chip>
        <Chip on={reportStatus === "pending"}  onPress={() => setReportStatus("pending")}>Pending</Chip>
        <Chip on={reportStatus === "ready"}    onPress={() => setReportStatus("ready")}>Ready</Chip>
        <Chip on={reportStatus === "sent"}     onPress={() => setReportStatus("sent")}>Sent</Chip>
      </ScrollView>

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
          <Text style={{ fontFamily: monoFamily }}>{r.patient_id}</Text>
          {"  ·  "}{r.date} · Sl# {r.serial_no}
        </Text>
        {r.phone_number && (
          <Text style={s.rowPhone} numberOfLines={1}>📞 {r.phone_number}</Text>
        )}
      </View>
      <View style={{ alignItems: "flex-end", gap: 4, marginLeft: spacing.md }}>
        <Text style={s.rowAmount}>
          ₹{(r.total_charged ?? 0).toLocaleString("en-IN")}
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

// ── Day pill ───────────────────────────────────────────────────────────

function DayPill({
  label, sub, on, onPress,
}: { label: string; sub?: string; on: boolean; onPress: () => void }) {
  return (
    <Pressable
      onPress={onPress}
      style={({ pressed }) => [s.dayPill, on && s.dayPillOn, pressed && { opacity: 0.7 }]}
    >
      <Text style={[s.dayPillLabel, on && s.dayPillTextOn]}>{label}</Text>
      {sub ? <Text style={[s.dayPillSub, on && s.dayPillTextOn]}>{sub}</Text> : null}
    </Pressable>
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

  dayRow: {
    flexDirection: "row",
    alignItems: "center",
    gap: 6,
    paddingHorizontal: spacing.lg,
    paddingBottom: spacing.sm,
  },
  dayPill: {
    alignItems: "center",
    justifyContent: "center",
    minWidth: 56,
    paddingHorizontal: 10,
    paddingVertical: 6,
    borderRadius: 10,
    backgroundColor: colors.cardalt,
    borderWidth: 1,
    borderColor: colors.border2,
  },
  dayPillOn:     { backgroundColor: "rgba(230, 166, 72, 0.13)", borderColor: "transparent" },
  dayPillLabel:  { color: colors.paper, fontSize: 12.5, fontWeight: "500" },
  dayPillSub:    { color: colors.paperMute, fontSize: 10, marginTop: 1, fontVariant: ["tabular-nums"] },
  dayPillTextOn: { color: colors.accent },

  otherDateRow: { paddingHorizontal: spacing.lg, paddingBottom: spacing.sm },
  dateBtn: {
    flexDirection: "row",
    alignItems: "center",
    alignSelf: "flex-start",
    gap: 8,
    backgroundColor: colors.cardalt,
    borderRadius: radius.sm,
    paddingHorizontal: spacing.md,
    paddingVertical: 9,
    borderWidth: 1,
    borderColor: colors.border2,
  },
  dateBtnOn:    { borderColor: colors.accent },
  dateBtnLabel: { color: colors.paper, fontSize: 13 },
  dateChevron:  { color: colors.paperMute, fontSize: 12 },

  doneBtn: { alignSelf: "flex-end", paddingHorizontal: spacing.lg, paddingVertical: spacing.sm },
  doneText: { color: colors.accent, fontSize: 14, fontWeight: "600" },

  chipsRow: {
    paddingHorizontal: spacing.lg,
    paddingBottom: spacing.sm,
    gap: 6,
    alignItems: "center",
  },
  chipLabel: {
    color: colors.paperMute, fontSize: 10.5,
    textTransform: "uppercase", letterSpacing: 1.2,
    marginRight: 6,
  },
  chipDivider: {
    width: StyleSheet.hairlineWidth,
    height: 18,
    backgroundColor: colors.border2,
    marginHorizontal: 8,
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
