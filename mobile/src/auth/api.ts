// API client wired to the mobile app's SecureStore-backed auth store.

import Constants from "expo-constants";
import {
  agentHealthApi, agentKeysApi, auditApi, authApi, backupApi, configApi,
  createApiClient, recordsApi, reportsApi, statsApi, usersApi,
} from "@ragini/shared";

import { authStore } from "./store";

// Last-resort only — extra.apiBaseUrl (from app.config.js) is normally always set.
const FALLBACK_URL = "http://192.168.1.64:8000";

// Resolves the backend URL from app.json → expo.extra.
//
//   apiBaseUrl       the server URL the app talks to. This is the ONLY thing
//                    that differs between the LAN build and the Tailscale build:
//                      LAN       → "http://<fixed-lan-ip>:8000"
//                      Tailscale → "http://<server>.tailxxxx.ts.net:8000"
//   followMetroHost  optional dev convenience (default false). When true and
//                    running under Expo Go, the host is taken from whatever IP
//                    Metro is served from (keeping the configured port), so the
//                    app auto-follows the dev PC's IP. Leave false for the LAN
//                    and Tailscale builds so apiBaseUrl is used verbatim.
function resolveBaseUrl(): string {
  const extra = Constants.expoConfig?.extra as
    | { apiBaseUrl?: string; followMetroHost?: boolean }
    | undefined;
  const configured = extra?.apiBaseUrl || FALLBACK_URL;

  if (extra?.followMetroHost) {
    const c = Constants as unknown as {
      expoConfig?: { hostUri?: string };
      expoGoConfig?: { debuggerHost?: string };
      manifest2?: { extra?: { expoGo?: { debuggerHost?: string } } };
    };
    const hostUri =
      c.expoConfig?.hostUri ||
      c.expoGoConfig?.debuggerHost ||
      c.manifest2?.extra?.expoGo?.debuggerHost;
    const metroHost = hostUri ? hostUri.split(":")[0] : "";
    if (metroHost) {
      const scheme = configured.startsWith("https") ? "https" : "http";
      const port = configured.match(/:(\d+)(?:\/|$)/)?.[1] ?? "8000";
      return `${scheme}://${metroHost}:${port}`;
    }
  }
  return configured;
}

let _onAuthExpired: () => void = () => {
  // Replaced by AppNav so it can navigate to Login when the refresh fails.
};
export function setOnAuthExpired(fn: () => void) { _onAuthExpired = fn; }

/** The server's address as configured for this build (what the user sees). */
export const apiBaseUrl = resolveBaseUrl();

// Where requests are actually sent. The same as apiBaseUrl, except in the
// Tailscale build, where TailnetGate points it at the in-app forwarder
// (http://127.0.0.1:<port>/<token>) that reaches apiBaseUrl over the tailnet.
let requestBaseUrl = apiBaseUrl;
export function setRequestBaseUrl(url: string) { requestBaseUrl = url; }

export const api = createApiClient({
  baseUrl: () => requestBaseUrl,
  getAccessToken:  () => authStore.accessToken,
  getRefreshToken: () => authStore.refreshToken,
  onAuthUpdate:    (a) => { void authStore.set(a); },
  onAuthExpired:   () => {
    void authStore.clear();
    _onAuthExpired();
  },
});

export const authClient      = authApi(api);
export const recordsClient   = recordsApi(api);
export const statsClient     = statsApi(api);
export const auditClient     = auditApi(api);
export const reportsClient   = reportsApi(api);
export const usersClient     = usersApi(api);
export const agentKeysClient = agentKeysApi(api);
export const agentHealthClient = agentHealthApi(api);
export const backupClient    = backupApi(api);
export const configClient    = configApi(api);
