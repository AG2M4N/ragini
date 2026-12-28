// Embedded Tailscale for the Ragini app — JS side.
//
// The native module runs a Tailscale node inside the app (Go core in ./go) so
// the clinic server can be reached over the tailnet without the separate
// Tailscale app. See ./go/tailnet.go for how it works.

import { requireOptionalNativeModule } from "expo-modules-core";

export type TailnetState = {
  /** "Off" before start(); otherwise Tailscale's own backend state. */
  state:
    | "Off"
    | "NoState"
    | "NeedsLogin"
    | "NeedsMachineAuth"
    | "Starting"
    | "Running"
    | "Stopped";
  /** While state is "NeedsLogin": open this in a browser to sign the phone in. */
  authUrl: string;
  hostname: string;
  tailnet: string;
  ip: string;
  health: string[];
  error: string;
};

type Native = {
  start(hostname: string): Promise<void>;
  state(): Promise<string>;
  proxy(target: string): Promise<string>;
  resume(target: string): Promise<string>;
  logout(): Promise<void>;
  stop(): Promise<void>;
  logs(): Promise<string>;
};

const native = requireOptionalNativeModule<Native>("RaginiTailnet");

/** False in Expo Go and on builds made without the native library. */
export const isAvailable = native != null;

function need(): Native {
  if (!native) throw new Error("Embedded Tailscale is not part of this build.");
  return native;
}

/** Starts the node (no-op if already running). `hostname` is the name this
 *  phone gets in the Tailscale admin console. */
export const start = (hostname: string) => need().start(hostname);

export async function getState(): Promise<TailnetState> {
  return JSON.parse(await need().state()) as TailnetState;
}

/** Returns a base URL on 127.0.0.1 that forwards to `target` (the server's
 *  address inside the tailnet) through the node. */
export const proxy = (target: string) => need().proxy(target);

/** Call when the app returns to the foreground; returns the (possibly new)
 *  base URL for `target`, or "" if there is no forwarder for it. */
export const resume = (target: string) => need().resume(target);

/** Signs this phone out of the tailnet. */
export const logout = () => need().logout();

export const stop = () => need().stop();

/** Recent log lines from the node, for a diagnostics view. */
export const logs = () => need().logs();
