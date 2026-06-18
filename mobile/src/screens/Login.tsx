import { useState } from "react";
import {
  ActivityIndicator,
  KeyboardAvoidingView,
  Platform,
  Pressable,
  StyleSheet,
  Text,
  TextInput,
  View,
} from "react-native";
import { SafeAreaView } from "react-native-safe-area-context";

import { ApiError } from "@ragini/shared";

import { apiBaseUrl } from "@/auth/api";
import { useAuth } from "@/auth/useAuth";
import Modal from "@/components/Modal";
import PasswordInput from "@/components/PasswordInput";
import { colors, monoFamily, radius, serifFamily, spacing, text } from "@/theme";

export default function Login() {
  const auth = useAuth();
  const [username, setUsername] = useState("");
  const [password, setPassword] = useState("");
  const [error, setError]       = useState<string | null>(null);
  const [busy, setBusy]         = useState(false);
  const [conflict, setConflict] = useState(false);

  async function doLogin(force: boolean) {
    if (!username || !password) return;
    setBusy(true); setError(null);
    try {
      await auth.login(username, password, force);
    } catch (e) {
      // 409 = account already signed in elsewhere → ask before kicking it.
      if (e instanceof ApiError && e.status === 409) {
        setConflict(true);
        return;
      }
      const msg = e instanceof Error ? e.message : String(e);
      setError(msg === "Invalid credentials"
                 ? "Incorrect username or password"
                 : `Sign in failed: ${msg}`);
    } finally {
      setBusy(false);
    }
  }

  function onSubmit() {
    void doLogin(false);
  }

  return (
    <SafeAreaView style={s.root} edges={["top", "bottom"]}>
      <KeyboardAvoidingView
        behavior={Platform.OS === "ios" ? "padding" : undefined}
        style={s.kav}
      >
        {/* Brand */}
        <View style={s.brandRow}>
          <View style={s.mark}>
            <Text style={s.markText}>रा</Text>
          </View>
          <View>
            <Text style={s.brandName}>Ragini Diagnostic</Text>
            <Text style={s.brandSub}>Established 2007 · Sigra, Varanasi</Text>
          </View>
        </View>

        {/* Card */}
        <View style={s.card}>
          <Text style={s.label}>Sign in</Text>
          <Text style={s.welcome}>Welcome back.</Text>
          <Text style={s.note}>Use your clinic account to continue.</Text>

          <Field label="Username">
            <TextInput
              style={s.input}
              value={username}
              onChangeText={setUsername}
              autoCapitalize="none"
              autoCorrect={false}
              placeholder="admin"
              placeholderTextColor={colors.paperMute}
            />
          </Field>

          <Field label="Password">
            <PasswordInput
              inputStyle={s.input}
              value={password}
              onChangeText={setPassword}
              placeholder="••••••••"
              onSubmitEditing={onSubmit}
              returnKeyType="go"
            />
          </Field>

          {error && (
            <View style={s.errorBox}>
              <Text style={s.errorText}>{error}</Text>
            </View>
          )}

          <Pressable
            style={({ pressed }) => [
              s.button,
              (busy || !username || !password) && s.buttonDisabled,
              pressed && { opacity: 0.85 },
            ]}
            disabled={busy || !username || !password}
            onPress={onSubmit}
          >
            {busy
              ? <ActivityIndicator color="#1a1305" />
              : <Text style={s.buttonText}>Sign in</Text>}
          </Pressable>
        </View>

        {/* Footer */}
        <View style={s.footer}>
          <Text style={s.footerText}>Internal system · Clinic LAN only</Text>
          <Text style={[s.footerText, { fontFamily: monoFamily }]}>
            {apiBaseUrl.replace(/^https?:\/\//, "")}
          </Text>
        </View>
      </KeyboardAvoidingView>

      <Modal
        visible={conflict}
        onClose={() => setConflict(false)}
        title="Already signed in elsewhere"
      >
        <Text style={s.note}>
          This account is currently signed in on another device. Continue here
          and that device will be signed out immediately.
        </Text>
        <View style={s.modalRow}>
          <Pressable style={s.modalCancel} onPress={() => setConflict(false)}>
            <Text style={s.modalCancelText}>Cancel</Text>
          </Pressable>
          <Pressable
            style={s.modalConfirm}
            disabled={busy}
            onPress={() => { setConflict(false); void doLogin(true); }}
          >
            <Text style={s.buttonText}>Continue here</Text>
          </Pressable>
        </View>
      </Modal>
    </SafeAreaView>
  );
}

function Field({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <View style={{ marginTop: spacing.md }}>
      <Text style={s.fieldLabel}>{label}</Text>
      {children}
    </View>
  );
}

const s = StyleSheet.create({
  root: { flex: 1, backgroundColor: colors.bg },
  kav:  { flex: 1, justifyContent: "center", padding: spacing.lg },

  // Brand
  brandRow: {
    flexDirection: "row", alignItems: "center", gap: 12,
    marginBottom: spacing.xl,
  },
  mark: {
    width: 40, height: 40, borderRadius: 10,
    alignItems: "center", justifyContent: "center",
    backgroundColor: "#1f1a12",
    borderWidth: StyleSheet.hairlineWidth, borderColor: colors.border2,
  },
  markText: { fontFamily: serifFamily, fontStyle: "italic", color: colors.accent, fontSize: 20 },
  brandName: { fontFamily: serifFamily, fontSize: 17, color: colors.paper, letterSpacing: -0.2 },
  brandSub:  { ...text.label, fontSize: 10.5, marginTop: 2 },

  // Card
  card: {
    backgroundColor: colors.card,
    borderRadius: radius.lg,
    borderWidth: StyleSheet.hairlineWidth,
    borderColor: colors.border,
    padding: spacing.xl,
  },
  label:   { ...text.label, marginBottom: spacing.xs },
  welcome: { fontFamily: serifFamily, fontSize: 26, letterSpacing: -0.6, color: colors.paper },
  note:    { color: colors.paperDim, fontSize: 13, marginTop: 4 },
  fieldLabel: { ...text.label, marginBottom: 6 },
  input: {
    backgroundColor: colors.cardalt,
    borderRadius: radius.sm,
    paddingHorizontal: spacing.md,
    paddingVertical: 12,
    color: colors.paper,
    borderWidth: 1, borderColor: colors.border2,
    fontSize: 14,
  },
  errorBox: {
    backgroundColor: colors.badSoft,
    borderColor:     "rgba(216,101,74,0.25)",
    borderWidth: 1,
    borderRadius: radius.sm,
    padding: spacing.md,
    marginTop: spacing.md,
  },
  errorText: { color: "#ea8b73", fontSize: 13 },
  button: {
    backgroundColor: colors.accent,
    borderRadius: radius.sm,
    paddingVertical: 13,
    alignItems: "center",
    marginTop: spacing.lg,
  },
  buttonDisabled: { opacity: 0.4 },
  buttonText: { color: "#1a1305", fontSize: 15, fontWeight: "600" },

  // Session-conflict modal
  modalRow: {
    flexDirection: "row", justifyContent: "flex-end",
    gap: spacing.sm, marginTop: spacing.sm,
  },
  modalCancel:     { paddingVertical: 11, paddingHorizontal: 16, borderRadius: radius.sm },
  modalCancelText: { color: colors.paperDim, fontSize: 14 },
  modalConfirm: {
    backgroundColor: colors.accent,
    paddingVertical: 11, paddingHorizontal: 18, borderRadius: radius.sm,
  },

  // Footer
  footer: { marginTop: spacing.xxl, alignItems: "center", gap: 4 },
  footerText: { color: colors.paperMute, fontSize: 11 },
});
