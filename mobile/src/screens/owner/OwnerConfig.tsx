import { useState } from "react";
import { Alert, Pressable, StyleSheet, Text, View } from "react-native";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { authClient, configClient } from "@/auth/api";
import Badge from "@/components/Badge";
import Card from "@/components/Card";
import PasswordInput from "@/components/PasswordInput";
import Screen from "@/components/Screen";
import { colors, monoFamily, radius, serifFamily, spacing, text } from "@/theme";

export default function OwnerConfig() {
  return (
    <Screen title="Config" crumb="Server settings + rescue password">
      <RecoveryCard />
      <ConfigView />
    </Screen>
  );
}

// ── Recovery password ──────────────────────────────────────────────────────

function RecoveryCard() {
  const qc = useQueryClient();
  const statusQ = useQuery({
    queryKey: ["recovery-status"],
    queryFn:  () => authClient.recoveryStatus(),
  });

  const [editing, setEditing] = useState(false);
  const [current, setCurrent] = useState("");
  const [recovery, setRecovery] = useState("");
  const [confirmRec, setConfirmRec] = useState("");

  const setRec = useMutation({
    mutationFn: () => authClient.setRecovery(current, recovery),
    onSuccess:  () => {
      Alert.alert("Saved", "Recovery password saved. Keep it somewhere safe.");
      setEditing(false); setCurrent(""); setRecovery(""); setConfirmRec("");
      qc.invalidateQueries({ queryKey: ["recovery-status"] });
    },
    onError: (e) => Alert.alert("Failed", (e as Error).message),
  });

  const canSubmit =
    current.length > 0 &&
    recovery.length >= 12 &&
    recovery === confirmRec;

  return (
    <Card>
      <View style={{ flexDirection: "row", justifyContent: "space-between", alignItems: "flex-start" }}>
        <View style={{ flex: 1, marginRight: spacing.sm }}>
          <Text style={s.cardTitle}>Recovery password</Text>
          <Text style={s.cardDesc}>
            A second "rescue" password. Any user who forgets their login can
            reset their own password using this from the Login screen. Store
            it somewhere safe — sealed envelope, password manager, etc.
          </Text>
        </View>
        {statusQ.data?.configured
          ? <Badge tone="good">✓ Set</Badge>
          : <Badge tone="warn">Not set</Badge>}
      </View>

      {!editing ? (
        <Pressable
          style={({ pressed }) => [s.btnGhost, pressed && { opacity: 0.7 }]}
          onPress={() => setEditing(true)}
        >
          <Text style={s.btnGhostText}>
            {statusQ.data?.configured ? "Change recovery password" : "Set recovery password"}
          </Text>
        </Pressable>
      ) : (
        <View style={{ gap: spacing.md, marginTop: spacing.md, paddingTop: spacing.md, borderTopWidth: StyleSheet.hairlineWidth, borderTopColor: colors.border }}>
          <View>
            <Text style={s.label}>Your current login password</Text>
            <PasswordInput inputStyle={s.input} value={current} onChangeText={setCurrent} />
          </View>
          <View>
            <Text style={s.label}>New recovery password (min 12 chars)</Text>
            <PasswordInput inputStyle={s.input} value={recovery} onChangeText={setRecovery} />
          </View>
          <View>
            <Text style={s.label}>Confirm</Text>
            <PasswordInput inputStyle={s.input} value={confirmRec} onChangeText={setConfirmRec} />
          </View>
          {recovery.length > 0 && recovery !== confirmRec && (
            <Text style={s.err}>Recovery passwords don't match.</Text>
          )}
          <View style={{ flexDirection: "row", gap: spacing.sm }}>
            <Pressable style={[s.btnGhost, { flex: 1 }]} onPress={() => setEditing(false)}>
              <Text style={s.btnGhostText}>Cancel</Text>
            </Pressable>
            <Pressable
              style={[s.btnPrimary, { flex: 1 }, (!canSubmit || setRec.isPending) && { opacity: 0.5 }]}
              disabled={!canSubmit || setRec.isPending}
              onPress={() => setRec.mutate()}
            >
              <Text style={s.btnPrimaryText}>
                {setRec.isPending ? "Saving…" : "Save"}
              </Text>
            </Pressable>
          </View>
        </View>
      )}
    </Card>
  );
}

// ── Read-only config view ──────────────────────────────────────────────────

function ConfigView() {
  const cfgQ = useQuery({
    queryKey: ["config"],
    queryFn:  () => configClient.get(),
  });

  if (cfgQ.isLoading) return <Card><Text style={text.dim}>Loading…</Text></Card>;
  if (!cfgQ.data)     return null;

  return (
    <Card>
      <Text style={s.cardTitle}>Server config</Text>
      <Text style={[s.cardDesc, { marginBottom: spacing.md }]}>
        Read-only here. Edit on the desktop web app for full controls.
      </Text>
      {Object.entries(cfgQ.data).map(([k, v]) => (
        <View key={k} style={s.cfgRow}>
          <Text style={s.cfgKey}>{k}</Text>
          <Text style={s.cfgVal} numberOfLines={2}>
            {Array.isArray(v) ? v.join(", ") : String(v)}
          </Text>
        </View>
      ))}
    </Card>
  );
}

const s = StyleSheet.create({
  cardTitle: { fontFamily: serifFamily, fontSize: 17, color: colors.paper },
  cardDesc:  { color: colors.paperDim, fontSize: 12.5, marginTop: 4, lineHeight: 18 },

  label: { color: colors.paperMute, fontSize: 11, textTransform: "uppercase",
            letterSpacing: 1.1, marginBottom: 6 },
  input: {
    backgroundColor: colors.cardalt,
    borderRadius: radius.sm,
    paddingHorizontal: spacing.md, paddingVertical: 10,
    color: colors.paper,
    borderWidth: 1, borderColor: colors.border2,
    fontSize: 13,
  },
  err: { color: colors.bad, fontSize: 12 },

  btnPrimary: {
    paddingVertical: 12, borderRadius: radius.sm, alignItems: "center",
    backgroundColor: colors.accent,
  },
  btnPrimaryText: { color: "#1a1305", fontSize: 14, fontWeight: "700" },
  btnGhost: {
    marginTop: spacing.md,
    paddingVertical: 12, borderRadius: radius.sm, alignItems: "center",
    backgroundColor: colors.cardalt,
    borderWidth: StyleSheet.hairlineWidth,
    borderColor: colors.border2,
  },
  btnGhostText: { color: colors.paper, fontSize: 14 },

  cfgRow: {
    paddingVertical: spacing.sm,
    borderTopWidth: StyleSheet.hairlineWidth,
    borderTopColor: colors.border,
  },
  cfgKey: { color: colors.paperMute, fontSize: 11, fontFamily: monoFamily },
  cfgVal: { color: colors.paper2, fontSize: 13, marginTop: 2 },
});
