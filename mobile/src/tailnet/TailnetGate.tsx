// Brings the embedded Tailscale node up before the rest of the app renders.
//
// Only active in the Tailscale build (extra.variant === "tailscale") when the
// native module is present. Everywhere else — the LAN build, Expo Go, dev —
// it renders its children untouched and the app talks to the server directly.
//
// Flow: start the node → if the phone has never been signed in, show a screen
// with a "Sign in" button that opens Tailscale's login page in the browser →
// once the node is running, start the local forwarder to the clinic server and
// point the API client at it.

import { useCallback, useEffect, useRef, useState, type ReactNode } from "react";
import {
  ActivityIndicator,
  AppState,
  Linking,
  Platform,
  Pressable,
  ScrollView,
  StyleSheet,
  Text,
} from "react-native";
import { SafeAreaView } from "react-native-safe-area-context";
import Constants from "expo-constants";

import * as Tailnet from "../../modules/ragini-tailnet";
import { apiBaseUrl, setRequestBaseUrl } from "@/auth/api";
import { colors, monoFamily, radius, serifFamily, spacing } from "@/theme";

const extra = Constants.expoConfig?.extra as
  | { variant?: string; followMetroHost?: boolean }
  | undefined;

/** True when this build reaches the server through the embedded node. */
export const tailnetEnabled =
  Tailnet.isAvailable && extra?.variant === "tailscale" && !extra?.followMetroHost;

// The name this phone gets in the Tailscale admin console, e.g.
// "ragini-ios-akshats-iphone".
function deviceHostname(): string {
  const device = (Constants.deviceName ?? "phone")
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, "-")
    .replace(/^-+|-+$/g, "")
    .slice(0, 30);
  return `ragini-${Platform.OS}-${device || "phone"}`;
}

type Phase =
  | { kind: "connecting" }
  | { kind: "login"; authUrl: string }
  | { kind: "approval" }
  | { kind: "ready" }
  | { kind: "error"; message: string };

export default function TailnetGate({ children }: { children: ReactNode }) {
  if (!tailnetEnabled) return <>{children}</>;
  return <Connect>{children}</Connect>;
}

function Connect({ children }: { children: ReactNode }) {
  const [phase, setPhase] = useState<Phase>({ kind: "connecting" });
  const [attempt, setAttempt] = useState(0);
  const forwarding = useRef(false);

  // Start the node, then follow its state until it is running and forwarding.
  useEffect(() => {
    let cancelled = false;
    let timer: ReturnType<typeof setTimeout> | undefined;
    forwarding.current = false;

    const tick = async () => {
      if (cancelled) return;
      let delay = 1500;
      try {
        const st = await Tailnet.getState();
        if (cancelled) return;
        if (st.state === "Running") {
          if (!forwarding.current) {
            setRequestBaseUrl(await Tailnet.proxy(apiBaseUrl));
            forwarding.current = true;
          }
          setPhase({ kind: "ready" });
          delay = 5000; // keep watching: the sign-in can expire or be revoked
        } else {
          forwarding.current = false;
          if (st.state === "NeedsLogin" && st.authUrl) {
            setPhase({ kind: "login", authUrl: st.authUrl });
          } else if (st.state === "NeedsMachineAuth") {
            setPhase({ kind: "approval" });
          } else {
            setPhase({ kind: "connecting" });
          }
        }
      } catch (e) {
        if (cancelled) return;
        setPhase({ kind: "error", message: e instanceof Error ? e.message : String(e) });
        return; // stop polling; "Try again" restarts
      }
      timer = setTimeout(tick, delay);
    };

    setPhase({ kind: "connecting" });
    Tailnet.start(deviceHostname()).then(tick, (e) => {
      if (!cancelled) {
        setPhase({ kind: "error", message: e instanceof Error ? e.message : String(e) });
      }
    });

    return () => {
      cancelled = true;
      if (timer) clearTimeout(timer);
    };
  }, [attempt]);

  // iOS takes the forwarder's listening socket away while the app is in the
  // background; reopen it whenever the app comes back.
  useEffect(() => {
    const sub = AppState.addEventListener("change", (next) => {
      if (next !== "active" || !forwarding.current) return;
      Tailnet.resume(apiBaseUrl).then(
        (url) => { if (url) setRequestBaseUrl(url); },
        () => { /* the state poll above will surface a real failure */ },
      );
    });
    return () => sub.remove();
  }, []);

  const retry = useCallback(() => setAttempt((n) => n + 1), []);

  if (phase.kind === "ready") return <>{children}</>;
  return <Status phase={phase} onRetry={retry} />;
}

function Status({ phase, onRetry }: { phase: Exclude<Phase, { kind: "ready" }>; onRetry: () => void }) {
  const [details, setDetails] = useState<string | null>(null);

  const showDetails = () => {
    Tailnet.logs().then(
      (l) => setDetails(l.split("\n").slice(-40).join("\n") || "No log lines yet."),
      (e) => setDetails(String(e)),
    );
  };

  return (
    <SafeAreaView style={s.root}>
      <ScrollView contentContainerStyle={s.body}>
        <Text style={s.crumb}>CLINIC NETWORK</Text>

        {phase.kind === "connecting" && (
          <>
            <Text style={s.title}>Connecting…</Text>
            <Text style={s.copy}>Reaching the clinic server over Tailscale.</Text>
            <ActivityIndicator color={colors.accent} style={s.spinner} />
          </>
        )}

        {phase.kind === "login" && (
          <>
            <Text style={s.title}>Sign this phone in</Text>
            <Text style={s.copy}>
              This phone has to be added to the clinic&apos;s Tailscale network once.
              Sign in with the clinic&apos;s Tailscale account, then come back to this app.
            </Text>
            <Pressable
              style={s.button}
              onPress={() => { void Linking.openURL(phase.authUrl); }}
            >
              <Text style={s.buttonText}>Sign in with Tailscale</Text>
            </Pressable>
            <Text style={s.hint}>Waiting for the sign-in to finish…</Text>
          </>
        )}

        {phase.kind === "approval" && (
          <>
            <Text style={s.title}>Waiting for approval</Text>
            <Text style={s.copy}>
              This phone is signed in, but an admin still has to approve it on the
              Machines page of the Tailscale admin console.
            </Text>
            <ActivityIndicator color={colors.accent} style={s.spinner} />
          </>
        )}

        {phase.kind === "error" && (
          <>
            <Text style={s.title}>Could not connect</Text>
            <Text style={[s.copy, { color: colors.bad }]}>{phase.message}</Text>
            <Pressable style={s.button} onPress={onRetry}>
              <Text style={s.buttonText}>Try again</Text>
            </Pressable>
          </>
        )}

        <Pressable onPress={showDetails} style={s.detailsLink}>
          <Text style={s.hint}>Show connection details</Text>
        </Pressable>
        {details != null && <Text style={s.details}>{details}</Text>}
      </ScrollView>
    </SafeAreaView>
  );
}

const s = StyleSheet.create({
  root: { flex: 1, backgroundColor: colors.bg },
  body: { flexGrow: 1, justifyContent: "center", padding: spacing.xl },
  crumb: { color: colors.accent, fontSize: 11, letterSpacing: 2, marginBottom: spacing.sm },
  title: { color: colors.paper, fontFamily: serifFamily, fontSize: 28, marginBottom: spacing.md },
  copy: { color: colors.paper2, fontSize: 15, lineHeight: 22 },
  spinner: { marginTop: spacing.xl, alignSelf: "flex-start" },
  button: {
    marginTop: spacing.xl,
    backgroundColor: colors.accent,
    borderRadius: radius.md,
    paddingVertical: 14,
    alignItems: "center",
  },
  buttonText: { color: colors.bg, fontSize: 16, fontWeight: "600" },
  hint: { color: colors.paperMute, fontSize: 13, marginTop: spacing.md },
  detailsLink: { marginTop: spacing.xl },
  details: {
    marginTop: spacing.sm,
    color: colors.paperDim,
    fontFamily: monoFamily,
    fontSize: 10,
    lineHeight: 14,
  },
});
