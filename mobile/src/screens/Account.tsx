import { useState } from "react";
import {
  Alert,
  Pressable,
  StyleSheet,
  Text,
  View,
} from "react-native";
import { useMutation } from "@tanstack/react-query";
import { useNavigation } from "@react-navigation/native";
import type { NativeStackNavigationProp } from "@react-navigation/native-stack";

import type { RootStackParamList } from "@/navigation/types";
import { apiBaseUrl, authClient, backupClient } from "@/auth/api";
import { useAuth } from "@/auth/useAuth";
import Card from "@/components/Card";
import Modal from "@/components/Modal";
import PasswordInput from "@/components/PasswordInput";
import Screen from "@/components/Screen";
import { colors, monoFamily, radius, spacing, text } from "@/theme";

export default function Account() {
  const auth = useAuth();
  const nav = useNavigation<NativeStackNavigationProp<RootStackParamList>>();
  const [showPasswordModal, setShowPasswordModal] = useState(false);

  const backup = useMutation({
    mutationFn: () => backupClient.run(),
    onSuccess:  () => Alert.alert("Backup", "Backup completed."),
    onError:    (e) => Alert.alert("Backup failed", (e as Error).message),
  });

  function confirmLogout() {
    Alert.alert("Sign out?", "You'll need to sign back in to use the app.", [
      { text: "Cancel", style: "cancel" },
      { text: "Sign out", style: "destructive", onPress: () => auth.logout() },
    ]);
  }

  return (
    <Screen title="Account">
      <Card>
        <Text style={text.label}>Signed in as</Text>
        <Text style={[text.h2, { marginTop: spacing.sm }]}>
          {auth.user?.full_name || auth.user?.username}
        </Text>
        <Text style={[text.dim, { marginTop: 2 }]}>
          @{auth.user?.username}  ·  {auth.user?.role}
        </Text>
        {auth.user?.last_login_at && (
          <Text style={[text.dim, { marginTop: 6, fontSize: 11 }]}>
            Last login: {auth.user.last_login_at}
          </Text>
        )}
      </Card>

      <Card>
        <Text style={text.label}>Server</Text>
        <Text style={[text.body, { marginTop: spacing.sm, fontFamily: monoFamily, fontSize: 13 }]}>
          {apiBaseUrl}
        </Text>
        <Text style={[text.dim, { marginTop: 4, fontSize: 11 }]}>
          Configured in app.json → extra.apiBaseUrl
        </Text>
      </Card>

      {auth.hasRole("owner") && (
        <Card>
          <Text style={text.label}>Owner actions</Text>
          <View style={{ marginTop: spacing.md, gap: spacing.sm }}>
            <Pressable
              style={[s.btn, s.btnGhost]}
              disabled={backup.isPending}
              onPress={() => backup.mutate()}
            >
              <Text style={s.btnGhostText}>
                {backup.isPending ? "Backing up…" : "↓ Backup database now"}
              </Text>
            </Pressable>
            <Pressable
              style={[s.btn, s.btnGhost]}
              onPress={() => nav.navigate("OwnerAgents")}
            >
              <Text style={s.btnGhostText}>⚠ Agent sync &amp; failures</Text>
            </Pressable>
            <Text style={[text.dim, { fontSize: 11 }]}>
              Restore + user management + audit log live in the web app for now.
            </Text>
          </View>
        </Card>
      )}

      <Card>
        <Text style={text.label}>Security</Text>
        <View style={{ marginTop: spacing.md, gap: spacing.sm }}>
          <Pressable style={[s.btn, s.btnGhost]} onPress={() => setShowPasswordModal(true)}>
            <Text style={s.btnGhostText}>Change password</Text>
          </Pressable>
          <Pressable style={[s.btn, s.btnDanger]} onPress={confirmLogout}>
            <Text style={s.btnDangerText}>Sign out</Text>
          </Pressable>
        </View>
      </Card>

      <Text style={[text.dim, { textAlign: "center", fontSize: 11 }]}>
        Ragini Diagnostic · v0.1.0
      </Text>

      <ChangePasswordModal
        visible={showPasswordModal}
        onClose={() => setShowPasswordModal(false)}
      />
    </Screen>
  );
}

// ── Change password modal ─────────────────────────────────────────────────

function ChangePasswordModal({
  visible, onClose,
}: { visible: boolean; onClose: () => void }) {
  const auth = useAuth();
  const [current, setCurrent] = useState("");
  const [next,    setNext]    = useState("");
  const [confirm, setConfirm] = useState("");

  const change = useMutation({
    mutationFn: () => authClient.changePassword(current, next),
    onSuccess:  async () => {
      Alert.alert("Password changed", "Sign back in with your new password.");
      setCurrent(""); setNext(""); setConfirm("");
      onClose();
      // Server revokes all refresh tokens — log out locally too
      await auth.logout();
    },
  });

  const canSubmit = current.length > 0 && next.length >= 8 && next === confirm;

  return (
    <Modal visible={visible} onClose={onClose} title="Change password">
      <View style={{ gap: spacing.sm }}>
        <Text style={text.dim}>Current password</Text>
        <PasswordInput
          inputStyle={s.input}
          value={current}
          onChangeText={setCurrent}
          placeholder="••••••••"
        />
        <Text style={text.dim}>New password (min 8 chars)</Text>
        <PasswordInput
          inputStyle={s.input}
          value={next}
          onChangeText={setNext}
        />
        <Text style={text.dim}>Confirm new password</Text>
        <PasswordInput
          inputStyle={s.input}
          value={confirm}
          onChangeText={setConfirm}
        />
        {change.isError && (
          <Text style={s.error}>{(change.error as Error).message}</Text>
        )}
        {next.length > 0 && next !== confirm && (
          <Text style={s.error}>Passwords don't match.</Text>
        )}
        <View style={{ flexDirection: "row", gap: spacing.sm, marginTop: spacing.sm }}>
          <Pressable style={[s.btn, s.btnGhost, { flex: 1 }]} onPress={onClose}>
            <Text style={s.btnGhostText}>Cancel</Text>
          </Pressable>
          <Pressable
            style={[s.btn, s.btnPrimary, { flex: 1 }, (!canSubmit || change.isPending) && { opacity: 0.5 }]}
            disabled={!canSubmit || change.isPending}
            onPress={() => change.mutate()}
          >
            <Text style={s.btnPrimaryText}>
              {change.isPending ? "Changing…" : "Change password"}
            </Text>
          </Pressable>
        </View>
      </View>
    </Modal>
  );
}

const s = StyleSheet.create({
  btn: {
    paddingVertical: 12, paddingHorizontal: spacing.md,
    borderRadius: radius.sm, alignItems: "center",
  },
  btnPrimary:      { backgroundColor: colors.accent },
  btnPrimaryText:  { color: "#1a1305", fontSize: 14, fontWeight: "700" },
  btnGhost:        { backgroundColor: colors.cardalt },
  btnGhostText:    { color: colors.paper, fontSize: 14 },
  btnDanger:       { backgroundColor: colors.badSoft },
  btnDangerText:   { color: colors.bad, fontSize: 14, fontWeight: "600" },

  input: {
    backgroundColor: colors.cardalt, borderRadius: radius.sm,
    paddingHorizontal: spacing.md, paddingVertical: 10,
    color: colors.text,
    borderWidth: 1, borderColor: colors.border,
  },
  error: { color: colors.danger, fontSize: 12 },
});
