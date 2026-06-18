import { useEffect, useState } from "react";
import {
  ActivityIndicator,
  Alert,
  Pressable,
  ScrollView,
  StyleSheet,
  Switch,
  Text,
  TextInput,
  View,
} from "react-native";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { RouteProp } from "@react-navigation/native";
import { useNavigation, useRoute } from "@react-navigation/native";
import type { RecordDetail as RecordDetailT } from "@ragini/shared";
import * as SecureStore from "expo-secure-store";

import { recordsClient } from "@/auth/api";
import Avatar from "@/components/Avatar";
import Badge from "@/components/Badge";
import Card from "@/components/Card";
import KVRow from "@/components/KVRow";
import Modal from "@/components/Modal";
import Screen from "@/components/Screen";
import { openBill, openReport } from "@/utils/report";
import { colors, monoFamily, radius, serifFamily, spacing, text } from "@/theme";
import type { RootStackParamList } from "@/navigation/types";

export default function RecordDetail() {
  const route = useRoute<RouteProp<RootStackParamList, "RecordDetail">>();
  const nav = useNavigation();
  const recordId = route.params.id;
  const qc = useQueryClient();

  const detailQ = useQuery({
    queryKey: ["record-detail", recordId],
    queryFn:  () => recordsClient.detail(recordId),
  });
  const historyQ = useQuery({
    queryKey: ["record-history", recordId],
    queryFn:  () => recordsClient.history(recordId),
  });

  if (detailQ.isLoading) {
    return (
      <Screen>
        <ActivityIndicator color={colors.accent} style={{ marginTop: spacing.xl }} />
      </Screen>
    );
  }

  if (detailQ.isError || !detailQ.data) {
    return (
      <Screen>
        <Text style={s.error}>
          Could not load record: {(detailQ.error as Error)?.message}
        </Text>
      </Screen>
    );
  }

  const d = detailQ.data;
  const refreshing = detailQ.isFetching || historyQ.isFetching;
  const onChanged = () => {
    qc.invalidateQueries({ queryKey: ["record-detail", recordId] });
    qc.invalidateQueries({ queryKey: ["records"] });
    qc.invalidateQueries({ queryKey: ["stats"] });
  };

  return (
    <Screen
      refreshing={refreshing}
      onRefresh={() => { detailQ.refetch(); historyQ.refetch(); }}
    >
      <PatientHeader d={d} />
      <TestsCard d={d} />
      <FinancialCard d={d} />
      <ContactCard recordId={recordId} d={d} onSaved={onChanged} />
      <BillCard    recordId={recordId} />
      <ReportCard  recordId={recordId} d={d} onSent={onChanged} />
      <HistoryCard history={historyQ.data ?? []} loading={historyQ.isLoading} />
      <ManageCard
        recordId={recordId}
        d={d}
        onChanged={onChanged}
        onDeleted={() => nav.goBack()}
      />
    </Screen>
  );
}

// ── Patient header ────────────────────────────────────────────────────

function PatientHeader({ d }: { d: RecordDetailT }) {
  const balance = d.balance ?? 0;
  return (
    <Card>
      <View style={s.headerRow}>
        <Avatar name={d.patient_name} size={48} />
        <View style={{ flex: 1, marginLeft: spacing.md, minWidth: 0 }}>
          <Text style={s.patientName} numberOfLines={1}>
            {d.patient_name || "—"}
          </Text>
          <Text style={s.patientMeta} numberOfLines={1}>
            <Text style={{ fontFamily: monoFamily }}>{d.patient_id || "—"}</Text>
            {"  ·  "}{d.date}  ·  Sl# {d.serial_no}
          </Text>
        </View>
      </View>

      <View style={s.badgeRow}>
        <Badge tone={balance === 0 ? "good" : "bad"} dot>
          {balance === 0 ? "Paid" : `Due ₹${balance.toLocaleString("en-IN")}`}
        </Badge>
        {d.report_sent ? (
          <Badge tone="info" dot>Report Sent</Badge>
        ) : d.report_ready ? (
          <Badge tone="accent" dot>Report Ready</Badge>
        ) : (
          <Badge tone="neutral" dot>Report Pending</Badge>
        )}
        {d.whatsapp_flag && <Badge tone="ghost">via WhatsApp</Badge>}
      </View>

      <View style={s.dotRule} />

      <View style={{ flexDirection: "row", gap: spacing.lg }}>
        <View style={{ flex: 1 }}>
          <Text style={s.kvLabel}>Age · Sex</Text>
          <Text style={s.kvValue}>{d.age || "—"} · {d.sex || "—"}</Text>
        </View>
        <View style={{ flex: 1 }}>
          <Text style={s.kvLabel}>Ref. doctor</Text>
          <Text style={s.kvValue} numberOfLines={2}>{d.ref_doctor || "—"}</Text>
        </View>
      </View>
    </Card>
  );
}

// ── Tests ───────────────────────────────────────────────────────────

function TestsCard({ d }: { d: RecordDetailT }) {
  const tests = d.tests || [];
  if (tests.length === 0) return null;
  return (
    <Card>
      <Text style={text.label}>Tests · {tests.length}</Text>
      <View style={{ marginTop: spacing.md, gap: spacing.md }}>
        {tests.map((t, i) => (
          <View key={i} style={s.testRow}>
            <View style={{ flex: 1 }}>
              <Text style={text.body}>{t.name}</Text>
              {t.sub_items && t.sub_items.length > 0 && (
                <Text style={[text.mute, { marginTop: 2 }]}>
                  {t.sub_items.join("  ·  ")}
                </Text>
              )}
            </View>
            <Text style={[text.body, { fontVariant: ["tabular-nums"] }]}>
              ₹{t.charge.toLocaleString("en-IN")}
            </Text>
          </View>
        ))}
      </View>
    </Card>
  );
}

// ── Financial summary (serif total) ─────────────────────────────────

function FinancialCard({ d }: { d: RecordDetailT }) {
  const charged  = d.total_charged || 0;
  const discount = d.discount      || 0;
  const net      = charged - discount;
  const received = d.total_received || 0;
  const balance  = d.balance || 0;

  return (
    <Card>
      <Text style={text.label}>Financial summary</Text>
      <View style={{ marginTop: spacing.md }}>
        <KVRow k="Total charged" v={`₹${charged.toLocaleString("en-IN")}`} />
        {discount > 0 && (
          <>
            <KVRow k="Discount" v={`− ₹${discount.toLocaleString("en-IN")}`} tone="warn" />
            <KVRow k="Payable"  v={`₹${net.toLocaleString("en-IN")}`} />
          </>
        )}
        <KVRow k="Received" v={`₹${received.toLocaleString("en-IN")}`} />
        <KVRow
          k="Balance"
          v={`₹${balance.toLocaleString("en-IN")}`}
          total
          tone={balance > 0 ? "danger" : "good"}
        />
      </View>
    </Card>
  );
}

// ── Contact ─────────────────────────────────────────────────────────

function ContactCard({
  recordId, d, onSaved,
}: { recordId: number; d: RecordDetailT; onSaved: () => void }) {
  const [editing, setEditing]   = useState(false);
  const [phone, setPhone]       = useState("");
  const [whatsapp, setWhatsapp] = useState(true);
  const [time, setTime]         = useState("");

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
    <Card>
      <View style={s.cardHeader}>
        <Text style={text.label}>Contact</Text>
        {!editing && (
          <Pressable onPress={() => setEditing(true)}>
            <Text style={s.editLnk}>Edit</Text>
          </Pressable>
        )}
      </View>
      {!editing ? (
        <View style={{ marginTop: spacing.md }}>
          <KVRow k="Phone"        v={d.phone_number ?? "—"} />
          <KVRow k="WhatsApp"     v={d.whatsapp_flag ? "Yes" : "No"} />
          <KVRow k="Report time"  v={d.expected_report_time ?? "—"} />
        </View>
      ) : (
        <View style={{ marginTop: spacing.md, gap: spacing.md }}>
          <View>
            <Text style={s.fieldLabel}>Phone number</Text>
            <TextInput
              style={s.input}
              value={phone} onChangeText={setPhone}
              keyboardType="phone-pad"
              placeholder="+91 9876543210"
              placeholderTextColor={colors.paperMute}
            />
          </View>
          <View>
            <Text style={s.fieldLabel}>Expected report time</Text>
            <TextInput
              style={s.input}
              value={time} onChangeText={setTime}
              placeholder="e.g. 5:00 PM today"
              placeholderTextColor={colors.paperMute}
            />
          </View>
          <View style={{ flexDirection: "row", alignItems: "center", gap: spacing.md }}>
            <Switch
              value={whatsapp}
              onValueChange={setWhatsapp}
              trackColor={{ false: colors.cardalt, true: colors.accent }}
              thumbColor="#1a1305"
            />
            <Text style={text.body}>Send report via WhatsApp</Text>
          </View>
          {save.isError && <Text style={s.error}>{(save.error as Error).message}</Text>}
          <View style={{ flexDirection: "row", gap: spacing.sm }}>
            <Pressable
              style={[s.btn, s.btnPrimary, { flex: 1 }]}
              onPress={() => save.mutate()}
              disabled={save.isPending}
            >
              <Text style={s.btnPrimaryText}>
                {save.isPending ? "Saving…" : "Save"}
              </Text>
            </Pressable>
            <Pressable style={[s.btn, s.btnGhost]} onPress={() => setEditing(false)}>
              <Text style={s.btnGhostText}>Cancel</Text>
            </Pressable>
          </View>
        </View>
      )}
    </Card>
  );
}

// ── Booking bill: thermal print + view / share ──────────────────────

function BillCard({ recordId }: { recordId: number }) {
  const [opening, setOpening] = useState(false);
  const [note, setNote] = useState<{ kind: "ok" | "bad"; text: string } | null>(null);

  const print = useMutation({
    mutationFn: () => recordsClient.printBill(recordId),
    onSuccess: (res) =>
      setNote({ kind: "ok", text: `Sent to the thermal printer (${res.printer.replace(/^https?:\/\//, "")}).` }),
    onError: (e) =>
      setNote({ kind: "bad", text: e instanceof Error ? e.message : String(e) }),
  });

  async function onViewShare() {
    setOpening(true); setNote(null);
    try {
      await openBill(recordId);
    } catch (e) {
      setNote({ kind: "bad", text: e instanceof Error ? e.message : String(e) });
    } finally {
      setOpening(false);
    }
  }

  return (
    <Card>
      <View style={s.cardHeader}>
        <Text style={text.label}>Booking bill</Text>
        <Text style={text.mute}>Thermal receipt</Text>
      </View>

      <Pressable
        onPress={() => { setNote(null); print.mutate(); }}
        disabled={print.isPending}
        style={({ pressed }) => [
          s.sendBtn,
          print.isPending && { opacity: 0.5 },
          pressed && { opacity: 0.85 },
        ]}
      >
        <Text style={s.sendBtnText}>
          {print.isPending ? "Printing…" : "Print on thermal printer"}
        </Text>
      </Pressable>

      <Pressable
        onPress={onViewShare}
        disabled={opening}
        style={({ pressed }) => [
          s.btn, s.btnGhost,
          { marginTop: spacing.sm },
          opening && { opacity: 0.5 },
          pressed && { opacity: 0.85 },
        ]}
      >
        <Text style={s.btnGhostText}>
          {opening ? "Preparing…" : "View / share bill"}
        </Text>
      </Pressable>

      {note && (
        <Text style={[note.kind === "ok" ? s.okNote : s.error, { marginTop: spacing.sm }]}>
          {note.text}
        </Text>
      )}
    </Card>
  );
}

// ── Report + Send via WhatsApp ──────────────────────────────────────

function ReportCard({
  recordId, d, onSent,
}: { recordId: number; d: RecordDetailT; onSent: () => void }) {
  const [showDuesModal, setShowDuesModal] = useState(false);
  const [opening, setOpening]   = useState(false);
  const [openErr, setOpenErr]   = useState<string | null>(null);

  const send = useMutation({
    mutationFn: (force: boolean) => recordsClient.sendReport(recordId, force),
    onSuccess:  () => { setShowDuesModal(false); onSent(); },
  });

  const printersQ = useQuery({
    queryKey: ["report-printers"],
    queryFn:  () => recordsClient.reportPrinters(),
    staleTime: 60_000,
  });
  const printers = printersQ.data?.printers ?? [];
  const [printer,  setPrinter]  = useState("");
  const [printing, setPrinting] = useState(false);
  const [printMsg, setPrintMsg] = useState<{ ok: boolean; text: string } | null>(null);

  // Restore the last-used printer (or default to the first) once the list loads.
  useEffect(() => {
    if (!printers.length) return;
    let cancelled = false;
    SecureStore.getItemAsync("ragini.reportPrinter").then((saved) => {
      if (cancelled) return;
      setPrinter((cur) =>
        cur && printers.includes(cur)     ? cur
        : saved && printers.includes(saved) ? saved
        : printers[0]);
    });
    return () => { cancelled = true; };
  }, [printers]); // eslint-disable-line react-hooks/exhaustive-deps

  const balance  = d.balance ?? 0;
  const hasDues  = balance > 0;
  const hasPhone = !!d.phone_number;
  const canSend  = !!d.report_ready && !d.report_sent && hasPhone;

  function onSendPress() {
    if (hasDues) setShowDuesModal(true);
    else         send.mutate(false);
  }

  async function onViewShare() {
    setOpening(true); setOpenErr(null);
    try {
      await openReport(recordId);
    } catch (e) {
      setOpenErr(e instanceof Error ? e.message : String(e));
    } finally {
      setOpening(false);
    }
  }

  async function selectPrinter(p: string) {
    setPrinter(p);
    await SecureStore.setItemAsync("ragini.reportPrinter", p);
  }

  function choosePrinter() {
    Alert.alert(
      "Report printer",
      "Choose where to print (no branding):",
      [
        ...printers.map((p: string) => ({ text: p, onPress: () => selectPrinter(p) })),
        { text: "Cancel", style: "cancel" as const },
      ],
    );
  }

  async function doPrint() {
    const target = printer || printers[0];
    if (!target) {
      setPrintMsg({ ok: false, text: "No report printer configured on the server." });
      return;
    }
    setPrinting(true); setPrintMsg(null);
    try {
      const res = await recordsClient.printReport(recordId, target);
      await SecureStore.setItemAsync("ragini.reportPrinter", target);
      setPrintMsg({ ok: true, text: `Sent to ${res.printer} — printing without branding.` });
    } catch (e) {
      setPrintMsg({ ok: false, text: e instanceof Error ? e.message : String(e) });
    } finally {
      setPrinting(false);
    }
  }

  return (
    <>
      <Card>
        <Text style={text.label}>Report</Text>
        {d.report_ready ? (
          <View style={{ marginTop: spacing.md }}>
            <KVRow k="Status"
                    v={d.report_sent
                        ? <Badge tone="info" dot>Sent</Badge>
                        : <Badge tone="accent" dot>Ready</Badge>} />
            <KVRow k="Uploaded" v={d.report_uploaded_at ?? "—"} />
            {d.report_sent && <KVRow k="Sent at" v={d.report_sent_at ?? "—"} />}

            {!d.report_sent && (
              <Pressable
                onPress={onSendPress}
                disabled={!canSend || send.isPending}
                style={({ pressed }) => [
                  s.sendBtn,
                  (!canSend || send.isPending) && { opacity: 0.5 },
                  pressed && { opacity: 0.85 },
                ]}
              >
                <Text style={s.sendBtnText}>
                  {send.isPending
                    ? "Sending…"
                    : hasPhone ? "Send via WhatsApp" : "Add contact to send"}
                </Text>
              </Pressable>
            )}

            <Pressable
              onPress={onViewShare}
              disabled={opening}
              style={({ pressed }) => [
                s.btn, s.btnGhost,
                { marginTop: spacing.sm },
                opening && { opacity: 0.5 },
                pressed && { opacity: 0.85 },
              ]}
            >
              <Text style={s.btnGhostText}>
                {opening ? "Preparing…" : "View / share branded report"}
              </Text>
            </Pressable>

            {printers.length > 1 && (
              <Pressable
                onPress={choosePrinter}
                style={({ pressed }) => [
                  s.btn, s.btnGhost,
                  { marginTop: spacing.sm, flexDirection: "row", justifyContent: "space-between" },
                  pressed && { opacity: 0.85 },
                ]}
              >
                <Text style={s.btnGhostText} numberOfLines={1}>
                  Printer: {printer || printers[0]}
                </Text>
                <Text style={[s.btnGhostText, { color: colors.paperMute }]}>Change ▾</Text>
              </Pressable>
            )}
            <Pressable
              onPress={doPrint}
              disabled={printing}
              style={({ pressed }) => [
                s.btn, s.btnGhost,
                { marginTop: spacing.sm },
                printing && { opacity: 0.5 },
                pressed && { opacity: 0.85 },
              ]}
            >
              <Text style={s.btnGhostText}>
                {printing ? "Printing…" : "Print report (no branding)"}
              </Text>
            </Pressable>
            <Text style={[text.dim, { fontSize: 11, marginTop: 4 }]}>
              Prints the un-branded report on the clinic printer (letterhead paper).
            </Text>
            {printMsg && (
              <Text style={[printMsg.ok ? s.okNote : s.error, { marginTop: spacing.sm }]}>
                {printMsg.text}
              </Text>
            )}

            {openErr && (
              <Text style={[s.error, { marginTop: spacing.sm }]}>{openErr}</Text>
            )}
            {send.isError && (
              <Text style={[s.error, { marginTop: spacing.sm }]}>
                {(send.error as Error).message}
              </Text>
            )}
          </View>
        ) : (
          <Text style={[text.dim, { marginTop: spacing.md }]}>
            Report not yet uploaded. Will appear here as soon as the lab generates it.
          </Text>
        )}
      </Card>

      <Modal
        visible={showDuesModal}
        onClose={() => setShowDuesModal(false)}
        title="Patient has outstanding dues"
      >
        <View style={s.warnCallout}>
          <Text style={s.warnCalloutText}>⚠ Confirm before sending</Text>
        </View>
        <Text style={text.body}>
          <Text style={{ color: colors.paper, fontFamily: serifFamily, fontSize: 16 }}>
            {d.patient_name}
          </Text>
        </Text>
        <Text style={text.dim}>
          Outstanding balance of{" "}
          <Text style={{ color: colors.bad, fontWeight: "600" }}>
            ₹{balance.toLocaleString("en-IN")}
          </Text>
          . The report will be sent via WhatsApp to{" "}
          <Text style={{ fontFamily: monoFamily, color: colors.paper2 }}>
            {d.phone_number}
          </Text>.
        </Text>

        {send.isError && (
          <Text style={s.error}>{(send.error as Error).message}</Text>
        )}

        <View style={{ flexDirection: "row", gap: spacing.sm }}>
          <Pressable
            style={[s.btn, s.btnGhost, { flex: 1 }]}
            onPress={() => setShowDuesModal(false)}
          >
            <Text style={s.btnGhostText}>Cancel</Text>
          </Pressable>
          <Pressable
            style={[s.btn, s.btnPrimary, { flex: 1 }]}
            disabled={send.isPending}
            onPress={() => send.mutate(true)}
          >
            <Text style={s.btnPrimaryText}>
              {send.isPending ? "Sending…" : "Send anyway"}
            </Text>
          </Pressable>
        </View>
      </Modal>
    </>
  );
}

// ── Version history timeline ────────────────────────────────────────

function HistoryCard({
  history, loading,
}: { history: RecordDetailT[]; loading: boolean }) {
  if (loading) {
    return <Card><Text style={text.dim}>Loading history…</Text></Card>;
  }
  if (history.length === 0) {
    return (
      <Card>
        <Text style={text.dim}>
          No prior versions — this record has never been updated.
        </Text>
      </Card>
    );
  }
  const sorted = [...history].sort((a, b) => (b._version ?? 0) - (a._version ?? 0));
  return (
    <Card>
      <Text style={text.label}>Version history</Text>
      <View style={{ marginTop: spacing.md, gap: spacing.md }}>
        {sorted.map((v) => (
          <View key={v._version} style={s.histRow}>
            <View style={s.histDot} />
            <View style={{ flex: 1 }}>
              <Text style={text.mute}>
                v{v._version} · superseded {v._recorded_at}
              </Text>
              <Text style={[text.body, { marginTop: 2, fontSize: 13 }]}>
                charged ₹{(v.total_charged || 0).toLocaleString("en-IN")} · balance{" "}
                <Text style={{ color: (v.balance || 0) > 0 ? colors.bad : colors.good }}>
                  ₹{(v.balance || 0).toLocaleString("en-IN")}
                </Text>
              </Text>
              <Text style={text.mute}>{v.paid_status}</Text>
            </View>
          </View>
        ))}
      </View>
    </Card>
  );
}

// ── Manage: owner-gated manual edit / delete ─────────────────────────

function LabeledInput({
  label, value, onChangeText, keyboardType, secureTextEntry, placeholder,
}: {
  label: string; value: string; onChangeText: (t: string) => void;
  keyboardType?: "numeric"; secureTextEntry?: boolean; placeholder?: string;
}) {
  return (
    <View style={{ marginBottom: spacing.sm }}>
      <Text style={s.fieldLabel}>{label}</Text>
      <TextInput
        style={s.input}
        value={value}
        onChangeText={onChangeText}
        keyboardType={keyboardType}
        secureTextEntry={secureTextEntry}
        placeholder={placeholder}
        placeholderTextColor={colors.paperMute}
        cursorColor={colors.paper}
        autoCapitalize="none"
        autoCorrect={false}
      />
    </View>
  );
}

function ManageCard({
  recordId, d, onChanged, onDeleted,
}: { recordId: number; d: RecordDetailT; onChanged: () => void; onDeleted: () => void }) {
  const [mode, setMode] = useState<null | "edit" | "delete">(null);
  return (
    <Card>
      <Text style={text.label}>Manage record</Text>
      <Text style={[text.mute, { marginTop: 4, marginBottom: spacing.md }]}>
        Editing or deleting requires the owner’s password.
      </Text>
      <View style={{ flexDirection: "row", gap: spacing.sm }}>
        <Pressable
          style={({ pressed }) => [s.btn, s.btnGhost, { flex: 1 }, pressed && { opacity: 0.85 }]}
          onPress={() => setMode("edit")}
        >
          <Text style={s.btnGhostText}>Edit details</Text>
        </Pressable>
        <Pressable
          style={({ pressed }) => [s.btn, s.btnDanger, { flex: 1 }, pressed && { opacity: 0.85 }]}
          onPress={() => setMode("delete")}
        >
          <Text style={s.btnDangerText}>Delete</Text>
        </Pressable>
      </View>

      <EditRecordModal
        visible={mode === "edit"} recordId={recordId} d={d}
        onClose={() => setMode(null)}
        onSaved={() => { setMode(null); onChanged(); }}
      />
      <DeleteRecordModal
        visible={mode === "delete"} recordId={recordId} d={d}
        onClose={() => setMode(null)}
        onDeleted={() => { setMode(null); onDeleted(); }}
      />
    </Card>
  );
}

type TestRow = { name: string; charge: string; sub: string };

function EditRecordModal({
  visible, recordId, d, onClose, onSaved,
}: { visible: boolean; recordId: number; d: RecordDetailT; onClose: () => void; onSaved: () => void }) {
  const [name,     setName]     = useState("");
  const [age,      setAge]      = useState("");
  const [sex,      setSex]      = useState("");
  const [ref,      setRef]      = useState("");
  const [date,     setDate]     = useState("");
  const [serial,   setSerial]   = useState("");
  const [discount, setDiscount] = useState("");
  const [received, setReceived] = useState("");
  const [tests,    setTests]    = useState<TestRow[]>([]);
  const [pw,       setPw]       = useState("");

  useEffect(() => {
    if (!visible) return;
    setName(d.patient_name ?? ""); setAge(d.age ?? ""); setSex(d.sex ?? "");
    setRef(d.ref_doctor ?? ""); setDate(d.date ?? ""); setSerial(String(d.serial_no ?? ""));
    setDiscount(String(d.discount ?? 0)); setReceived(String(d.total_received ?? 0));
    setTests((d.tests ?? []).map((t) => ({
      name: t.name ?? "", charge: String(t.charge ?? 0), sub: (t.sub_items ?? []).join(", "),
    })));
    setPw("");
  }, [visible, d]);

  const num = (v: string) => Number(v) || 0;
  const charged = tests.reduce((s, t) => s + num(t.charge), 0);
  const balance = Math.max(0, charged - num(discount) - num(received));

  const patchTest = (i: number, patch: Partial<TestRow>) =>
    setTests((ts) => ts.map((t, j) => (j === i ? { ...t, ...patch } : t)));
  const addTest = () => setTests((ts) => [...ts, { name: "", charge: "0", sub: "" }]);
  const removeTest = (i: number) => setTests((ts) => ts.filter((_, j) => j !== i));

  const save = useMutation({
    mutationFn: () => recordsClient.editRecord(recordId, {
      owner_password: pw, patient_name: name, age, sex, ref_doctor: ref,
      date, serial_no: serial, discount: num(discount), total_received: num(received),
      tests: tests.filter((t) => t.name.trim()).map((t) => ({
        name: t.name.trim(), charge: num(t.charge),
        sub_items: t.sub.split(",").map((x) => x.trim()).filter(Boolean),
      })),
    }),
    onSuccess: onSaved,
  });

  return (
    <Modal visible={visible} onClose={onClose} title="Edit record"
           subtitle="Total = sum of test costs; balance recomputes automatically.">
      <ScrollView style={{ maxHeight: 420 }} keyboardShouldPersistTaps="handled">
        <LabeledInput label="Patient name" value={name} onChangeText={setName} />
        <LabeledInput label="Ref. doctor"  value={ref}  onChangeText={setRef} />
        <View style={{ flexDirection: "row", gap: spacing.sm }}>
          <View style={{ flex: 1 }}><LabeledInput label="Age" value={age} onChangeText={setAge} /></View>
          <View style={{ flex: 1 }}><LabeledInput label="Sex" value={sex} onChangeText={setSex} /></View>
        </View>
        <View style={{ flexDirection: "row", gap: spacing.sm }}>
          <View style={{ flex: 1 }}><LabeledInput label="Date" value={date} onChangeText={setDate} /></View>
          <View style={{ flex: 1 }}><LabeledInput label="Serial no" value={serial} onChangeText={setSerial} /></View>
        </View>

        <Text style={s.fieldLabel}>Tests &amp; charges</Text>
        {tests.map((t, i) => (
          <View key={i} style={s.testEditRow}>
            <View style={{ flexDirection: "row", gap: spacing.sm, alignItems: "center" }}>
              <TextInput style={[s.input, { flex: 1 }]} value={t.name} placeholder="Test name"
                         placeholderTextColor={colors.paperMute} cursorColor={colors.paper}
                         onChangeText={(v) => patchTest(i, { name: v })} />
              <TextInput style={[s.input, { width: 74 }]} value={t.charge} placeholder="₹" keyboardType="numeric"
                         placeholderTextColor={colors.paperMute} cursorColor={colors.paper}
                         onChangeText={(v) => patchTest(i, { charge: v })} />
              <Pressable onPress={() => removeTest(i)} hitSlop={6}
                         style={({ pressed }) => [s.testRemove, pressed && { opacity: 0.7 }]}>
                <Text style={s.testRemoveText}>✕</Text>
              </Pressable>
            </View>
            <TextInput style={[s.input, { marginTop: 6, fontSize: 12 }]} value={t.sub}
                       placeholder="sub-items (comma separated, optional)"
                       placeholderTextColor={colors.paperMute} cursorColor={colors.paper}
                       onChangeText={(v) => patchTest(i, { sub: v })} />
          </View>
        ))}
        <Pressable onPress={addTest}
                   style={({ pressed }) => [s.btn, s.btnGhost, { marginBottom: spacing.sm }, pressed && { opacity: 0.85 }]}>
          <Text style={s.btnGhostText}>+ Add test</Text>
        </Pressable>

        <View style={{ flexDirection: "row", gap: spacing.sm }}>
          <View style={{ flex: 1 }}><LabeledInput label="Discount" value={discount} onChangeText={setDiscount} keyboardType="numeric" /></View>
          <View style={{ flex: 1 }}><LabeledInput label="Received" value={received} onChangeText={setReceived} keyboardType="numeric" /></View>
        </View>
        <Text style={[text.mute, { marginBottom: spacing.sm }]}>
          Total ₹{charged.toLocaleString("en-IN")}   ·   Balance{" "}
          <Text style={{ color: balance > 0 ? colors.bad : colors.good, fontVariant: ["tabular-nums"] }}>
            ₹{balance.toLocaleString("en-IN")}
          </Text>
        </Text>
      </ScrollView>

      <View style={s.dotRule} />
      <LabeledInput label="Owner password" value={pw} onChangeText={setPw}
                    secureTextEntry placeholder="Required to save" />
      {save.isError && (
        <Text style={[s.error, { marginBottom: spacing.sm }]}>{(save.error as Error).message}</Text>
      )}
      <View style={{ flexDirection: "row", gap: spacing.sm }}>
        <Pressable style={[s.btn, s.btnGhost, { flex: 1 }]} onPress={onClose}>
          <Text style={s.btnGhostText}>Cancel</Text>
        </Pressable>
        <Pressable
          style={[s.btn, s.btnPrimary, { flex: 1 }, (!pw || save.isPending) && { opacity: 0.5 }]}
          disabled={!pw || save.isPending} onPress={() => save.mutate()}
        >
          <Text style={s.btnPrimaryText}>{save.isPending ? "Saving…" : "Save"}</Text>
        </Pressable>
      </View>
    </Modal>
  );
}

function DeleteRecordModal({
  visible, recordId, d, onClose, onDeleted,
}: { visible: boolean; recordId: number; d: RecordDetailT; onClose: () => void; onDeleted: () => void }) {
  const [pw, setPw] = useState("");
  useEffect(() => { if (visible) setPw(""); }, [visible]);

  const del = useMutation({
    mutationFn: () => recordsClient.deleteRecord(recordId, pw),
    onSuccess: onDeleted,
  });

  return (
    <Modal visible={visible} onClose={onClose} title="Delete record"
           subtitle="This permanently removes the record.">
      <Text style={text.body}>{d.patient_name || "—"}</Text>
      <Text style={[text.mute, { marginTop: 4 }]}>
        {d.patient_id} · {d.date} · ₹{(d.total_charged ?? 0).toLocaleString("en-IN")}
      </Text>
      <Text style={[text.mute, { marginTop: spacing.sm }]}>
        Removes the record, its history and stored report files. (Backups still retain it.)
      </Text>

      <View style={s.dotRule} />
      <LabeledInput label="Owner password" value={pw} onChangeText={setPw}
                    secureTextEntry placeholder="Required to delete" />
      {del.isError && (
        <Text style={[s.error, { marginBottom: spacing.sm }]}>{(del.error as Error).message}</Text>
      )}
      <View style={{ flexDirection: "row", gap: spacing.sm }}>
        <Pressable style={[s.btn, s.btnGhost, { flex: 1 }]} onPress={onClose}>
          <Text style={s.btnGhostText}>Cancel</Text>
        </Pressable>
        <Pressable
          style={[s.btn, s.btnDanger, { flex: 1 }, (!pw || del.isPending) && { opacity: 0.5 }]}
          disabled={!pw || del.isPending} onPress={() => del.mutate()}
        >
          <Text style={s.btnDangerText}>{del.isPending ? "Deleting…" : "Delete"}</Text>
        </Pressable>
      </View>
    </Modal>
  );
}

const s = StyleSheet.create({
  // Patient header
  headerRow: { flexDirection: "row", alignItems: "center" },
  patientName: {
    fontFamily: serifFamily,
    fontSize: 20,
    color: colors.paper,
    letterSpacing: -0.4,
  },
  patientMeta: { color: colors.paperMute, fontSize: 11, marginTop: 4 },
  badgeRow: { flexDirection: "row", gap: 6, marginTop: spacing.md, flexWrap: "wrap" },
  dotRule: {
    height: 1,
    backgroundColor: colors.border2,
    opacity: 0.5,
    marginVertical: spacing.md,
  },
  kvLabel: {
    color: colors.paperMute, fontSize: 11,
    textTransform: "uppercase", letterSpacing: 1.1,
  },
  kvValue: { color: colors.paper, fontSize: 13, marginTop: 2 },

  // shared
  cardHeader: { flexDirection: "row", justifyContent: "space-between", alignItems: "center" },
  testRow: { flexDirection: "row", justifyContent: "space-between", gap: spacing.md },
  editLnk: { color: colors.accent2, fontSize: 12 },
  fieldLabel: {
    color: colors.paperMute, fontSize: 11,
    textTransform: "uppercase", letterSpacing: 1.1,
    marginBottom: 6,
  },
  input: {
    backgroundColor: colors.cardalt,
    borderRadius: radius.sm,
    paddingHorizontal: spacing.md,
    paddingVertical: 10,
    color: colors.paper,
    borderWidth: 1, borderColor: colors.border2,
    fontSize: 13,
  },
  error: { color: colors.bad, fontSize: 12 },
  okNote: { color: colors.good, fontSize: 12 },

  // buttons
  btn: {
    paddingVertical: 12,
    paddingHorizontal: spacing.md,
    borderRadius: radius.sm,
    alignItems: "center",
  },
  btnPrimary:     { backgroundColor: colors.accent },
  btnPrimaryText: { color: "#1a1305", fontWeight: "600", fontSize: 14 },
  btnGhost:       { backgroundColor: colors.cardalt },
  btnGhostText:   { color: colors.paper, fontSize: 14 },
  btnDanger:      { backgroundColor: "rgba(216, 101, 74, 0.16)" },
  btnDangerText:  { color: colors.bad, fontWeight: "600", fontSize: 14 },

  testEditRow: {
    borderWidth: StyleSheet.hairlineWidth,
    borderColor: colors.border2,
    borderRadius: radius.sm,
    padding: spacing.sm,
    marginBottom: spacing.sm,
  },
  testRemove: {
    width: 34, height: 38,
    alignItems: "center", justifyContent: "center",
    borderRadius: radius.sm,
    backgroundColor: "rgba(216, 101, 74, 0.16)",
  },
  testRemoveText: { color: colors.bad, fontSize: 14, fontWeight: "600" },

  sendBtn: {
    marginTop: spacing.md,
    backgroundColor: colors.accent,
    paddingVertical: 14,
    borderRadius: radius.sm,
    alignItems: "center",
  },
  sendBtnText: { color: "#1a1305", fontWeight: "700", fontSize: 15 },

  // dues warning callout in modal
  warnCallout: {
    backgroundColor: colors.warnSoft,
    borderColor:     "rgba(214,168,81,0.25)",
    borderWidth: 1,
    borderRadius: radius.sm,
    padding: spacing.md,
  },
  warnCalloutText: { color: "#e6c884", fontSize: 12.5 },

  // history
  histRow: { flexDirection: "row", gap: spacing.md, alignItems: "flex-start" },
  histDot: {
    width: 9, height: 9, borderRadius: 5,
    backgroundColor: colors.bg,
    borderWidth: 2, borderColor: colors.accent,
    marginTop: 6,
  },
});
