// API client — handles auth, automatic refresh on 401, and JSON parsing.
//
// Usage:
//   const client = createApiClient({
//     baseUrl: "http://192.168.1.10:8000",
//     getAccessToken: () => store.accessToken,
//     getRefreshToken: () => store.refreshToken,
//     onAuthUpdate: (access, refresh) => store.set(access, refresh),
//     onAuthExpired: () => navigate("/login"),
//   });

export interface ApiClientConfig {
  /** The server address. Pass a function when it can change while the app is
   *  running (the mobile app's embedded-Tailscale forwarder can move ports). */
  baseUrl: string | (() => string);
  getAccessToken: () => string | null;
  getRefreshToken: () => string | null;
  onAuthUpdate: (accessToken: string, refreshToken?: string | null) => void;
  onAuthExpired: () => void;
}

export interface ApiClient {
  get<T>(path: string, init?: RequestInit): Promise<T>;
  post<T>(path: string, body?: unknown, init?: RequestInit): Promise<T>;
  put<T>(path: string, body?: unknown, init?: RequestInit): Promise<T>;
  patch<T>(path: string, body?: unknown, init?: RequestInit): Promise<T>;
  del<T>(path: string, init?: RequestInit): Promise<T>;
  // Raw response (for binary downloads like PDFs)
  raw(path: string, init?: RequestInit): Promise<Response>;
}

export class ApiError extends Error {
  status: number;
  body: unknown;
  constructor(status: number, message: string, body: unknown) {
    super(message);
    this.status = status;
    this.body = body;
  }
}

export function createApiClient(cfg: ApiClientConfig): ApiClient {
  const baseUrl = () =>
    typeof cfg.baseUrl === "function" ? cfg.baseUrl() : cfg.baseUrl;

  // Single in-flight refresh so concurrent 401s share one refresh call.
  let refreshInFlight: Promise<string | null> | null = null;

  const tryRefresh = async (): Promise<string | null> => {
    if (refreshInFlight) return refreshInFlight;
    const rt = cfg.getRefreshToken();
    if (!rt) return null;

    refreshInFlight = (async () => {
      try {
        const r = await fetch(`${baseUrl()}/auth/refresh`, {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ refresh_token: rt }),
        });
        if (!r.ok) return null;
        const data = (await r.json()) as { access_token: string };
        cfg.onAuthUpdate(data.access_token);
        return data.access_token;
      } catch {
        return null;
      } finally {
        refreshInFlight = null;
      }
    })();
    return refreshInFlight;
  };

  const fire = async (
    path: string,
    init: RequestInit = {},
    retried = false,
  ): Promise<Response> => {
    const headers = new Headers(init.headers);
    if (!headers.has("Accept")) headers.set("Accept", "application/json");
    const token = cfg.getAccessToken();
    if (token) headers.set("Authorization", `Bearer ${token}`);

    const r = await fetch(`${baseUrl()}${path}`, { ...init, headers });

    if (r.status === 401 && !retried && cfg.getRefreshToken()) {
      const fresh = await tryRefresh();
      if (fresh) return fire(path, init, true);
      cfg.onAuthExpired();
    }
    return r;
  };

  const parseOrThrow = async <T>(r: Response): Promise<T> => {
    if (r.status === 204) return undefined as unknown as T;
    const text = await r.text();
    let body: unknown = text;
    if (text) {
      try { body = JSON.parse(text); } catch { /* keep text */ }
    }
    if (!r.ok) {
      const msg =
        (typeof body === "object" && body && "detail" in body
          ? String((body as { detail: unknown }).detail)
          : `HTTP ${r.status}`);
      throw new ApiError(r.status, msg, body);
    }
    return body as T;
  };

  const jsonInit = (method: string, body?: unknown, init: RequestInit = {}) => ({
    ...init,
    method,
    headers: {
      ...(init.headers || {}),
      "Content-Type": "application/json",
    },
    body: body === undefined ? undefined : JSON.stringify(body),
  });

  return {
    async get<T>(path: string, init?: RequestInit): Promise<T> {
      return parseOrThrow<T>(await fire(path, { ...init, method: "GET" }));
    },
    async post<T>(path: string, body?: unknown, init?: RequestInit): Promise<T> {
      return parseOrThrow<T>(await fire(path, jsonInit("POST", body, init)));
    },
    async put<T>(path: string, body?: unknown, init?: RequestInit): Promise<T> {
      return parseOrThrow<T>(await fire(path, jsonInit("PUT", body, init)));
    },
    async patch<T>(path: string, body?: unknown, init?: RequestInit): Promise<T> {
      return parseOrThrow<T>(await fire(path, jsonInit("PATCH", body, init)));
    },
    async del<T>(path: string, init?: RequestInit): Promise<T> {
      return parseOrThrow<T>(await fire(path, { ...init, method: "DELETE" }));
    },
    async raw(path: string, init?: RequestInit): Promise<Response> {
      return fire(path, init);
    },
  };
}
