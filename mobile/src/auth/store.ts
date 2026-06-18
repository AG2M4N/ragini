// Observable token store backed by expo-secure-store (Keychain on iOS,
// EncryptedSharedPreferences on Android). Mirrors the web store API
// so the rest of the app code can be shared.
//
// Critical: snapshot is cached and only re-created when a field changes,
// so React's useSyncExternalStore sees stable references and doesn't loop.

import * as SecureStore from "expo-secure-store";
import type { User } from "@ragini/shared";

const KEY_ACCESS  = "ragini_access_token";
const KEY_REFRESH = "ragini_refresh_token";
const KEY_USER    = "ragini_user";

type Listener = () => void;

export interface AuthSnapshot {
  accessToken:  string | null;
  refreshToken: string | null;
  user:         User | null;
  ready:        boolean;
}

class AuthStore {
  private listeners = new Set<Listener>();
  private _snapshot: AuthSnapshot = {
    accessToken:  null,
    refreshToken: null,
    user:         null,
    ready:        false,
  };

  // Public getters (delegate to the cached snapshot for consistency)
  get accessToken()  { return this._snapshot.accessToken; }
  get refreshToken() { return this._snapshot.refreshToken; }
  get user()         { return this._snapshot.user; }
  get ready()        { return this._snapshot.ready; }

  /** Returns a referentially stable object — required by useSyncExternalStore. */
  getSnapshot = (): AuthSnapshot => this._snapshot;

  /** Load persisted tokens on startup. */
  async load(): Promise<void> {
    const [a, r, u] = await Promise.all([
      SecureStore.getItemAsync(KEY_ACCESS),
      SecureStore.getItemAsync(KEY_REFRESH),
      SecureStore.getItemAsync(KEY_USER),
    ]);
    let parsedUser: User | null = null;
    if (u) {
      try { parsedUser = JSON.parse(u) as User; } catch { /* ignore */ }
    }
    this._snapshot = {
      accessToken:  a,
      refreshToken: r,
      user:         parsedUser,
      ready:        true,
    };
    this.notify();
  }

  async set(access: string | null, refresh?: string | null, user?: User | null) {
    const next: AuthSnapshot = { ...this._snapshot, accessToken: access, ready: true };

    if (access) await SecureStore.setItemAsync(KEY_ACCESS, access);
    else        await SecureStore.deleteItemAsync(KEY_ACCESS);

    if (refresh !== undefined) {
      next.refreshToken = refresh;
      if (refresh) await SecureStore.setItemAsync(KEY_REFRESH, refresh);
      else         await SecureStore.deleteItemAsync(KEY_REFRESH);
    }
    if (user !== undefined) {
      next.user = user;
      if (user) await SecureStore.setItemAsync(KEY_USER, JSON.stringify(user));
      else      await SecureStore.deleteItemAsync(KEY_USER);
    }

    // Only swap the reference if something actually changed
    if (
      next.accessToken  !== this._snapshot.accessToken  ||
      next.refreshToken !== this._snapshot.refreshToken ||
      next.user         !== this._snapshot.user         ||
      next.ready        !== this._snapshot.ready
    ) {
      this._snapshot = next;
      this.notify();
    }
  }

  clear() { return this.set(null, null, null); }

  subscribe(fn: Listener): () => void {
    this.listeners.add(fn);
    return () => { this.listeners.delete(fn); };
  }

  private notify() { this.listeners.forEach((fn) => fn()); }
}

export const authStore = new AuthStore();
