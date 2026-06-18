import { useSyncExternalStore } from "react";
import type { User, UserRole } from "@ragini/shared";

import { authClient } from "./api";
import { authStore } from "./store";

export function useAuth() {
  // getSnapshot returns the SAME object reference until store fields change,
  // which is what useSyncExternalStore needs to avoid infinite re-renders.
  const snapshot = useSyncExternalStore(
    (cb) => authStore.subscribe(cb),
    authStore.getSnapshot,
  );

  return {
    ready:    snapshot.ready,
    user:     snapshot.user,
    isAuthed: !!snapshot.accessToken && !!snapshot.user,
    hasRole:  (...allowed: UserRole[]) =>
                !!snapshot.user && allowed.includes(snapshot.user.role),

    async login(username: string, password: string, force = false): Promise<User> {
      const res = await authClient.login(username, password, force);
      await authStore.set(res.access_token, res.refresh_token, res.user);
      return res.user;
    },

    async logout() {
      const rt = authStore.refreshToken;
      await authStore.clear();
      if (rt) {
        try { await authClient.logout(rt); } catch { /* best-effort */ }
      }
    },
  };
}
