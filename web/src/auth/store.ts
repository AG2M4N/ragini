// Lightweight observable token store backed by localStorage.
//
// Critical: snapshot is cached and only re-created when a field changes,
// so React's useSyncExternalStore sees a stable reference and doesn't loop.

import type { User } from "@ragini/shared";

const KEY_ACCESS  = "ragini.access_token";
const KEY_REFRESH = "ragini.refresh_token";
const KEY_USER    = "ragini.user";

type Listener = () => void;

export interface AuthSnapshot {
  accessToken:  string | null;
  refreshToken: string | null;
  user:         User | null;
}

class AuthStore {
  private listeners = new Set<Listener>();
  private _snapshot: AuthSnapshot;

  constructor() {
    let user: User | null = null;
    const raw = localStorage.getItem(KEY_USER);
    if (raw) {
      try { user = JSON.parse(raw) as User; } catch { /* ignore */ }
    }
    this._snapshot = {
      accessToken:  localStorage.getItem(KEY_ACCESS),
      refreshToken: localStorage.getItem(KEY_REFRESH),
      user,
    };
  }

  get accessToken()  { return this._snapshot.accessToken; }
  get refreshToken() { return this._snapshot.refreshToken; }
  get user()         { return this._snapshot.user; }

  /** Stable reference for useSyncExternalStore. */
  getSnapshot = (): AuthSnapshot => this._snapshot;

  set(access: string | null, refresh?: string | null, user?: User | null) {
    const next: AuthSnapshot = { ...this._snapshot, accessToken: access };

    if (access) localStorage.setItem(KEY_ACCESS, access);
    else        localStorage.removeItem(KEY_ACCESS);

    if (refresh !== undefined) {
      next.refreshToken = refresh;
      if (refresh) localStorage.setItem(KEY_REFRESH, refresh);
      else         localStorage.removeItem(KEY_REFRESH);
    }
    if (user !== undefined) {
      next.user = user;
      if (user) localStorage.setItem(KEY_USER, JSON.stringify(user));
      else      localStorage.removeItem(KEY_USER);
    }

    if (
      next.accessToken  !== this._snapshot.accessToken  ||
      next.refreshToken !== this._snapshot.refreshToken ||
      next.user         !== this._snapshot.user
    ) {
      this._snapshot = next;
      this.notify();
    }
  }

  clear() { this.set(null, null, null); }

  subscribe(fn: Listener): () => void {
    this.listeners.add(fn);
    return () => this.listeners.delete(fn);
  }

  private notify() { this.listeners.forEach((fn) => fn()); }
}

export const authStore = new AuthStore();
