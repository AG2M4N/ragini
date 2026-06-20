import { useState } from "react";
import {
  Alert,
  FlatList,
  Pressable,
  StyleSheet,
  Text,
  TextInput,
  View,
} from "react-native";
import { SafeAreaView } from "react-native-safe-area-context";
import { useMutation, useQuery, useQueryClient, keepPreviousData } from "@tanstack/react-query";
import { relativeTime } from "@ragini/shared";
import type { PendingReport, RecordSummary } from "@ragini/shared";

import { recordsClient, reportsClient } from "@/auth/api";
import Badge from "@/components/Badge";
import Modal from "@/components/Modal";
import { useDebounce } from "@/hooks/useDebounce";
import { colors, monoFamily, radius, spacing, text } from "@/theme";

type Tab = "pending" | "mismatch" | "stuck";

export default function Reports() {
  const [tab, setTab] = useState<Tab>("pending");
  const [assignTarget, setAssignTarget] = useState<PendingReport | null>(null);
  const qc = useQueryClient();

  const pendingQ = useQuery({
    queryKey: ["reports", "pending"],
    queryFn:  () => reportsClient.pending(),
    refetchInterval: 30_000,
  });
  const mismatchQ = useQuery({
    queryKey: ["reports", "mismatch"],
    queryFn:  () => reportsClient.mismatch(),
    refetchInterval: 30_000,
  });
  const stuckQ = useQuery({
    queryKey: ["reports", "stuck"],
    queryFn:  () => reportsClient.stuck(),
    refetchInterval: 30_000,
  });

  const retry = useMutation({
    mutationFn: () => reportsClient.retryPending(),
    onSuccess:  () => qc.invalidateQueries({ queryKey: ["reports"] }),
  });

  const retryOne = useMutation({
    mutationFn: (id: number) => reportsClient.retryOne(id),
    onSuccess:  () => {
      qc.invalidateQueries({ queryKey: ["reports"] });
      qc.invalidateQueries({ queryKey: ["records"] });
      qc.invalidateQueries({ queryKey: ["stats"] });
    },
  });

  const discard = useMutation({
    mutationFn: (id: number) => reportsClient.discard(id),
    onSuccess:  () => {
      qc.invalidateQueries({ queryKey: ["reports"] });
      qc.invalidateQueries({ queryKey: ["stats"] });
    },
  });

  const current = tab === "pending" ? pendingQ : tab === "mismatch" ? mismatchQ : stuckQ;
  const rows    = current.data ?? [];

  function confirmDiscard(item: PendingReport) {
    Alert.alert(
      "Discard report?",
      `Discard the report for ${item.patient_name}?\n\nThe PDF file will be deleted.`,
      [
        { text: "Cancel", style: "cancel" },
        { text: "Discard", style: "destructive",
          onPress: () => discard.mutate(item.id) },
      ],
    );
  }

  return (
    <SafeAreaView style={s.root} edges={["top"]}>
      <View style={s.header}>
        <View style={{ flex: 1 }}>
          <Text style={text.h1}>Reports</Text>
          <Text style={text.dim}>Awaiting a matching record or manual review</Text>
        </View>
        <Pressable
          style={[s.retryBtn, retry.isPending && { opacity: 0.5 }]}
          disabled={retry.isPending}
          onPress={() => retry.mutate()}
        >
          <Text style={s.retryBtnText}>
            {retry.isPending ? "Retrying…" : "↻ Retry"}
          </Text>
        </Pressable>
      </View>

      {/* Tabs */}
      <View style={s.tabs}>
        <TabBtn
          active={tab === "pending"}
          label="Pending"
          count={pendingQ.data?.length}
          onPress={() => setTab("pending")}
        />
        <TabBtn
          active={tab === "mismatch"}
          label="Mismatch"
          count={mismatchQ.data?.length}
          countTone="danger"
          onPress={() => setTab("mismatch")}
        />
        <TabBtn
          active={tab === "stuck"}
          label="Stuck"
          count={stuckQ.data?.length}
          countTone="danger"
          onPress={() => setTab("stuck")}
        />
      </View>

      <FlatList
        data={rows}
        keyExtractor={(r) => String(r.id)}
        contentContainerStyle={{ padding: spacing.lg, paddingBottom: spacing.xxl }}
        ItemSeparatorComponent={() => <View style={{ height: spacing.sm }} />}
        refreshing={current.isRefetching}
        onRefresh={() => current.refetch()}
        ListEmptyComponent={
          !current.isLoading
            ? <Text style={[text.dim, { textAlign: "center", marginTop: spacing.xl }]}>
                {tab === "pending"
                  ? "No pending reports — every incoming report has matched a record."
                  : tab === "mismatch"
                  ? "No mismatched reports."
                  : "No stuck reports — nothing is waiting on you."}
              </Text>
            : null
        }
        renderItem={({ item }) => (
          <ReportRow
            r={item}
            retrying={retryOne.isPending && retryOne.variables === item.id}
            onRetry={() => retryOne.mutate(item.id)}
            onAssign={() => setAssignTarget(item)}
            onDiscard={() => confirmDiscard(item)}
          />
        )}
      />

      {assignTarget && (
        <AssignModal
          target={assignTarget}
          onClose={() => setAssignTarget(null)}
          onAssigned={() => {
            setAssignTarget(null);
            qc.invalidateQueries({ queryKey: ["reports"] });
            qc.invalidateQueries({ queryKey: ["records"] });
            qc.invalidateQueries({ queryKey: ["stats"] });
          }}
        />
      )}
    </SafeAreaView>
  );
}

// ── Sub-components ─────────────────────────────────────────────────────────

function TabBtn({
  active, label, count, countTone = "info", onPress,
}: {
  active: boolean;
  label: string;
  count?: number;
  countTone?: "info" | "danger";
  onPress: () => void;
}) {
  return (
    <Pressable
      onPress={onPress}
      style={[s.tabBtn, active && s.tabBtnActive]}
    >
      <Text style={[s.tabBtnText, active && s.tabBtnTextActive]}>{label}</Text>
      {count !== undefined && count > 0 && (
        <View style={{ marginLeft: 6 }}>
          <Badge tone={active ? countTone : "neutral"}>{count}</Badge>
        </View>
      )}
    </Pressable>
  );
}

function ReportRow({
  r, retrying, onRetry, onAssign, onDiscard,
}: {
  r: PendingReport;
  retrying: boolean;
  onRetry: () => void;
  onAssign: () => void;
  onDiscard: () => void;
}) {
  return (
    <View style={s.row}>
      <View style={{ flex: 1 }}>
        <Text style={s.rowName}>{r.patient_name || "—"}</Text>
        <Text style={s.rowMeta}>
          <Text style={{ fontFamily: monoFamily }}>{r.patient_id}</Text>
          {"  ·  "}{r.age || "—"} · {r.gender || "—"}
        </Text>
        <Text style={s.rowMeta}>
          received {relativeTime(r.first_received)}
          {r.last_attempt && `  ·  last try ${relativeTime(r.last_attempt)}`}
          {"  ·  "}attempts: {r.attempts}
        </Text>
      </View>

      <View style={{ flexDirection: "row", gap: spacing.xs, marginTop: spacing.sm }}>
        <Pressable
          style={[s.actionBtn, s.actionBtnGhost, retrying && { opacity: 0.5 }]}
          disabled={retrying}
          onPress={onRetry}
        >
          <Text style={s.actionBtnGhostText}>{retrying ? "Retrying…" : "↻ Retry"}</Text>
        </Pressable>
        <Pressable style={[s.actionBtn, s.actionBtnPrimary]} onPress={onAssign}>
          <Text style={s.actionBtnPrimaryText}>Assign…</Text>
        </Pressable>
        <Pressable style={[s.actionBtn, s.actionBtnDanger]} onPress={onDiscard}>
          <Text style={s.actionBtnDangerText}>Discard</Text>
        </Pressable>
      </View>
    </View>
  );
}

// ── Assign modal — search records and pick one ─────────────────────────────

function AssignModal({
  target, onClose, onAssigned,
}: {
  target: PendingReport;
  onClose: () => void;
  onAssigned: () => void;
}) {
  const [search, setSearch] = useState(target.patient_id);
  const dSearch = useDebounce(search, 250);

  const records = useQuery({
    queryKey: ["assign-search", dSearch],
    placeholderData: keepPreviousData,
    enabled: !!dSearch,
    queryFn: () => recordsClient.list({ search: dSearch, limit: 20 }),
  });

  const assign = useMutation({
    mutationFn: (recordId: number) => reportsClient.assign(target.id, recordId),
    onSuccess:  () => onAssigned(),
  });

  return (
    <Modal visible onClose={onClose} title="Assign report to a record">
      <Text style={[text.dim, { fontSize: 12 }]}>
        From filename: <Text style={{ fontFamily: monoFamily, color: colors.text }}>
          {target.patient_id}
        </Text>
        {"  ·  "}{target.patient_name}{"  ·  "}{target.age}{" · "}{target.gender}
      </Text>

      <TextInput
        style={s.input}
        value={search}
        onChangeText={setSearch}
        autoCapitalize="none"
        autoCorrect={false}
        placeholder="Search name, patient ID, or serial…"
        placeholderTextColor={colors.dim}
      />

      <FlatList
        data={records.data?.records ?? []}
        keyExtractor={(r: RecordSummary) => String(r.id)}
        style={{ maxHeight: 280 }}
        ItemSeparatorComponent={() => <View style={{ height: 4 }} />}
        ListEmptyComponent={
          records.isLoading
            ? <Text style={[text.dim, { padding: spacing.md }]}>Searching…</Text>
            : <Text style={[text.dim, { padding: spacing.md }]}>No matches.</Text>
        }
        renderItem={({ item }) => (
          <View style={s.searchRow}>
            <View style={{ flex: 1 }}>
              <Text style={text.body}>{item.patient_name || "—"}</Text>
              <Text style={[text.dim, { fontSize: 11 }]}>
                <Text style={{ fontFamily: monoFamily }}>{item.patient_id}</Text>
                {"  ·  "}{item.date} · Sl# {item.serial_no}
              </Text>
            </View>
            <Pressable
              style={[s.actionBtn, s.actionBtnPrimary]}
              disabled={assign.isPending}
              onPress={() => assign.mutate(item.id)}
            >
              <Text style={s.actionBtnPrimaryText}>Assign</Text>
            </Pressable>
          </View>
        )}
      />

      {assign.isError && (
        <Text style={s.error}>{(assign.error as Error).message}</Text>
      )}

      <Pressable style={[s.actionBtn, s.actionBtnGhost, { alignSelf: "flex-end" }]}
                 onPress={onClose}>
        <Text style={s.actionBtnGhostText}>Cancel</Text>
      </Pressable>
    </Modal>
  );
}

// ── Styles ────────────────────────────────────────────────────────────────

const s = StyleSheet.create({
  root: { flex: 1, backgroundColor: colors.bg },
  header: {
    flexDirection: "row", alignItems: "center",
    paddingHorizontal: spacing.lg,
    paddingTop: spacing.md, paddingBottom: spacing.sm,
  },
  retryBtn: {
    backgroundColor: colors.cardalt,
    paddingVertical: 8, paddingHorizontal: spacing.md,
    borderRadius: radius.sm,
  },
  retryBtnText: { color: colors.text, fontSize: 12, fontWeight: "500" },

  tabs: {
    flexDirection: "row",
    paddingHorizontal: spacing.lg, paddingBottom: spacing.sm,
    borderBottomWidth: 1, borderBottomColor: colors.border,
  },
  tabBtn: {
    flexDirection: "row", alignItems: "center",
    paddingHorizontal: spacing.md, paddingVertical: 8,
    borderBottomWidth: 2, borderBottomColor: "transparent",
    marginBottom: -1,  // overlap divider
  },
  tabBtnActive:     { borderBottomColor: colors.accent },
  tabBtnText:       { color: colors.dim, fontSize: 13, fontWeight: "500" },
  tabBtnTextActive: { color: colors.text },

  row: {
    backgroundColor: colors.card,
    borderRadius: radius.md,
    padding: spacing.md,
  },
  rowName: { color: colors.text, fontSize: 14, fontWeight: "600" },
  rowMeta: { color: colors.dim, fontSize: 11, marginTop: 2 },

  actionBtn: {
    paddingVertical: 6, paddingHorizontal: spacing.md,
    borderRadius: radius.sm,
  },
  actionBtnPrimary:     { backgroundColor: colors.accent },
  actionBtnPrimaryText: { color: "#fff", fontSize: 12, fontWeight: "600" },
  actionBtnDanger:      { backgroundColor: "rgba(239,68,68,0.15)" },
  actionBtnDangerText:  { color: colors.danger, fontSize: 12, fontWeight: "600" },
  actionBtnGhost:       { backgroundColor: colors.cardalt },
  actionBtnGhostText:   { color: colors.text, fontSize: 12 },

  searchRow: {
    flexDirection: "row", alignItems: "center",
    paddingVertical: spacing.sm, gap: spacing.md,
    backgroundColor: colors.cardalt, borderRadius: radius.sm,
    paddingHorizontal: spacing.md,
  },

  input: {
    backgroundColor: colors.cardalt, borderRadius: radius.sm,
    paddingHorizontal: spacing.md, paddingVertical: 10,
    color: colors.text,
    borderWidth: 1, borderColor: colors.border,
  },
  error: { color: colors.danger, fontSize: 12 },
});
