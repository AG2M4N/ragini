// Configured API client + endpoint groups, shared across the app.

import {
  agentHealthApi, agentKeysApi, auditApi, authApi, backupApi, configApi,
  createApiClient, recordsApi, reportsApi, statsApi, usersApi,
} from "@ragini/shared";

import { authStore } from "./store";

// In dev: requests go to /api/* which Vite proxies to FastAPI.
// In prod: set VITE_API_BASE_URL to the real server origin.
const BASE_URL = import.meta.env.VITE_API_BASE_URL || "/api";

export const api = createApiClient({
  baseUrl: BASE_URL,
  getAccessToken:  () => authStore.accessToken,
  getRefreshToken: () => authStore.refreshToken,
  onAuthUpdate:    (a) => authStore.set(a),
  onAuthExpired:   () => {
    authStore.clear();
    if (window.location.pathname !== "/login") {
      window.location.href = "/login";
    }
  },
});

export const apiBaseUrl = BASE_URL;

// Endpoint groups, ready to call: authClient.login(...)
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
