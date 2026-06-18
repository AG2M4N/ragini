import { FormEvent, useState } from "react";
import { useMutation, useQuery } from "@tanstack/react-query";
import { useNavigate, useLocation } from "react-router-dom";
import { ApiError } from "@ragini/shared";

import { apiBaseUrl, authClient } from "@/auth/api";
import { useAuth } from "@/auth/useAuth";
import PasswordInput from "@/components/PasswordInput";

const RUPEE = "₹";

export default function Login() {
  const auth = useAuth();
  const nav = useNavigate();
  const loc = useLocation();

  const [username, setUsername] = useState("");
  const [password, setPassword] = useState("");
  const [error,    setError]    = useState<string | null>(null);
  const [busy,     setBusy]     = useState(false);
  const [showForgot, setShowForgot] = useState(false);
  const [conflict, setConflict]   = useState(false);

  const recovery = useQuery({
    queryKey: ["recovery-status"],
    queryFn:  () => authClient.recoveryStatus(),
  });

  async function doLogin(force: boolean) {
    setBusy(true); setError(null);
    try {
      await auth.login(username, password, force);
      const from = (loc.state as { from?: string } | null)?.from || "/";
      nav(from, { replace: true });
    } catch (err) {
      // 409 = account already signed in elsewhere → ask before kicking it.
      if (err instanceof ApiError && err.status === 409) {
        setConflict(true);
        return;
      }
      const msg = err instanceof Error ? err.message : String(err);
      setError(msg === "Invalid credentials"
                 ? "Incorrect username or password"
                 : `Sign in failed: ${msg}`);
    } finally {
      setBusy(false);
    }
  }

  function onSubmit(e: FormEvent) {
    e.preventDefault();
    void doLogin(false);
  }

  return (
    <div className="min-h-screen grid lg:grid-cols-2 bg-bg">
      {/* Left — visual / brand */}
      <div
        className="relative hidden lg:flex flex-col justify-between overflow-hidden"
        style={{
          background: `
            radial-gradient(ellipse at 30% 20%, rgba(230, 166, 72, 0.12), transparent 50%),
            radial-gradient(ellipse at 80% 90%, rgba(126, 167, 200, 0.06), transparent 60%),
            #15140f`,
          borderRight: "1px solid rgba(245, 238, 220, 0.07)",
          padding: 48,
        }}
      >
        <div className="flex items-center gap-3">
          <div
            className="grid place-items-center rounded-md font-serif italic"
            style={{
              width: 38, height: 38, fontSize: 20, fontWeight: 500,
              background: "linear-gradient(160deg, #2a221a, #16120c)",
              border: "1px solid rgba(245, 238, 220, 0.12)",
              color: "#e6a648",
            }}
          >
            रा
          </div>
          <div className="flex flex-col">
            <div className="font-serif text-[18px] tracking-tight">Ragini Diagnostic</div>
            <div className="text-[10.5px] text-paper-mute uppercase tracking-[0.08em]">
              Established 2007 · Sigra, Varanasi
            </div>
          </div>
        </div>

        {/* Thermal-receipt mockup, tilted as the hero visual */}
        <ReceiptMockup />

        <div className="flex flex-col gap-2">
          <div className="warmrule" />
          <div
            className="font-serif italic text-paper-2"
            style={{ fontSize: 22, lineHeight: 1.35, maxWidth: 360 }}
          >
            "Three thousand neighbours every month.<br/>One quiet ledger."
          </div>
          <div className="text-paper-mute text-[12px]">
            Internal records system · Clinic LAN + Tailscale
          </div>
        </div>
      </div>

      {/* Right — form */}
      <div className="flex items-center justify-center p-12">
        <div className="w-full max-w-[360px]">
          <div className="flex flex-col gap-2 mb-7">
            <div className="uppercase-label">Sign in</div>
            <div className="font-serif" style={{ fontSize: 28, letterSpacing: "-0.02em" }}>
              Welcome back.
            </div>
            <div className="text-paper-dim text-[13px]">
              Use your clinic account to continue.
            </div>
          </div>

          <form onSubmit={onSubmit} className="flex flex-col gap-4">
            <div className="field">
              <label className="field-label">Username</label>
              <input
                className="input-lg"
                value={username}
                onChange={(e) => setUsername(e.target.value)}
                autoComplete="username"
                autoFocus
                required
              />
            </div>
            <div className="field">
              <label className="field-label">Password</label>
              <PasswordInput
                className="input-lg"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                autoComplete="current-password"
                required
              />
            </div>

            {error && (
              <div className="callout callout-bad">
                {error}
              </div>
            )}

            <div className="flex items-center justify-between gap-2 flex-wrap">
              <div className="flex items-center gap-2 text-paper-dim text-[12px] whitespace-nowrap">
                <span className="kbd">Enter</span> to sign in
              </div>
              {recovery.data?.configured && (
                <span
                  className="lnk text-[13px]"
                  onClick={() => setShowForgot(true)}
                >
                  Forgot password?
                </span>
              )}
            </div>

            <button
              type="submit"
              className="btn-primary btn-lg"
              disabled={busy || !username || !password}
            >
              {busy ? "Signing in…" : "Sign in"}
            </button>
          </form>

          <div className="h-6" />
          <div className="dot-rule" />
          <div className="flex items-center justify-between mt-3.5">
            <div className="text-paper-mute text-[11px]">
              Internal system · Clinic LAN only
            </div>
            <div className="mono text-paper-mute text-[11px]">
              {apiBaseUrl.replace(/^https?:\/\//, "")}
            </div>
          </div>
        </div>
      </div>

      {showForgot && <ForgotModal onClose={() => setShowForgot(false)} />}

      {conflict && (
        <Scrim onClose={() => setConflict(false)}>
          <div className="card" style={{ maxWidth: 440, width: "100%" }}
               onClick={(e) => e.stopPropagation()}>
            <div className="callout callout-warn mb-3">
              ⚠ Already signed in elsewhere
            </div>
            <div className="font-serif text-[20px]">Sign out the other device?</div>
            <div className="text-paper-dim text-[13px] mt-2">
              This account is currently signed in on another device. Continue here
              and that device will be signed out immediately.
            </div>
            <div className="flex gap-2 justify-end mt-4">
              <button className="btn-ghost" onClick={() => setConflict(false)}>
                Cancel
              </button>
              <button
                className="btn-primary"
                disabled={busy}
                onClick={() => { setConflict(false); void doLogin(true); }}
              >
                {busy ? "Signing in…" : "Continue here"}
              </button>
            </div>
          </div>
        </Scrim>
      )}
    </div>
  );
}

function ReceiptMockup() {
  return (
    <div
      className="self-center mono"
      style={{
        width: 320,
        background: "#f4ecd7",
        color: "#1a1305",
        fontSize: 11,
        lineHeight: 1.55,
        padding: "18px 16px",
        borderRadius: 4,
        transform: "rotate(-3deg)",
        boxShadow: "0 30px 60px -20px rgba(0,0,0,0.6), 0 12px 24px -12px rgba(0,0,0,0.5)",
        marginTop: 40,
      }}
    >
      <div style={{ textAlign: "center", letterSpacing: "0.18em", fontWeight: 600, fontSize: 12 }}>
        RAGINI DIAGNOSTIC
      </div>
      <div style={{ textAlign: "center", fontSize: 9, color: "#73604a", marginTop: 2 }}>
        B-15, SIGRA · VARANASI
      </div>
      <Sep />
      <Row k="Patient" v="Mr. R. TIWARI" />
      <Row k="ID" v="RD118420" />
      <Row k="Date" v="05/06/2026" />
      <Row k="Sl no." v="42" />
      <Sep />
      <Row k="CBC" v="320" />
      <Row k="LIPID PROFILE" v="650" />
      <Row k="HbA1c" v="480" />
      <Sep />
      <Row k="PAYABLE" v={`${RUPEE} 1,450`} bold />
      <div style={{ textAlign: "center", marginTop: 12, fontSize: 9, color: "#73604a" }}>
        ★ ★ ★ Thank you ★ ★ ★
      </div>
    </div>
  );
}

function Row({ k, v, bold }: { k: string; v: string; bold?: boolean }) {
  return (
    <div
      style={{ display: "flex", justifyContent: "space-between", gap: 12, whiteSpace: "nowrap",
                fontWeight: bold ? 600 : 400 }}
    >
      <span>{k}</span><span>{v}</span>
    </div>
  );
}

function Sep() {
  return <div style={{ borderTop: "1px dashed #b89e6e", margin: "8px 0" }} />;
}

function ForgotModal({ onClose }: { onClose: () => void }) {
  const [username,        setUsername]        = useState("");
  const [recoveryPass,    setRecoveryPass]    = useState("");
  const [newPass,         setNewPass]         = useState("");
  const [confirmNewPass,  setConfirmNewPass]  = useState("");

  const mut = useMutation({
    mutationFn: () => authClient.recover(username, recoveryPass, newPass),
  });

  const canSubmit =
    username.length > 0 &&
    recoveryPass.length > 0 &&
    newPass.length >= 8 &&
    newPass === confirmNewPass;

  if (mut.isSuccess) {
    return (
      <Scrim onClose={onClose}>
        <div className="card" style={{ maxWidth: 420, width: "100%" }}>
          <div className="font-serif text-[18px]">✓ Password reset</div>
          <div className="text-paper-dim text-[13px] mt-2">
            Your password has been reset. Please sign in with your new password.
          </div>
          <div className="flex justify-end mt-4">
            <button className="btn-primary" onClick={onClose}>OK</button>
          </div>
        </div>
      </Scrim>
    );
  }

  return (
    <Scrim onClose={onClose}>
      <div
        className="card"
        style={{ maxWidth: 460, width: "100%" }}
        onClick={(e) => e.stopPropagation()}
      >
        <div className="font-serif text-[18px]">Reset your password</div>
        <div className="text-paper-dim text-[13px] mt-1">
          Enter your username, the recovery password from your safe, and a new password.
        </div>

        <div className="flex flex-col gap-3 mt-4">
          <div className="field">
            <label className="field-label">Your username</label>
            <input className="input" value={username}
                    onChange={(e) => setUsername(e.target.value)} autoFocus />
          </div>
          <div className="field">
            <label className="field-label">Recovery password</label>
            <PasswordInput className="input" value={recoveryPass}
                    onChange={(e) => setRecoveryPass(e.target.value)} />
          </div>
          <div className="field">
            <label className="field-label">New password (min 8 chars)</label>
            <PasswordInput className="input" value={newPass}
                    onChange={(e) => setNewPass(e.target.value)} />
          </div>
          <div className="field">
            <label className="field-label">Confirm new password</label>
            <PasswordInput className="input" value={confirmNewPass}
                    onChange={(e) => setConfirmNewPass(e.target.value)} />
          </div>

          {newPass.length > 0 && newPass !== confirmNewPass && (
            <div className="callout callout-bad">Passwords don't match.</div>
          )}
          {mut.isError && (
            <div className="callout callout-bad">{(mut.error as Error).message}</div>
          )}

          <div className="flex gap-2 justify-end pt-1">
            <button className="btn-ghost" onClick={onClose}>Cancel</button>
            <button
              className="btn-primary"
              disabled={!canSubmit || mut.isPending}
              onClick={() => mut.mutate()}
            >
              {mut.isPending ? "Resetting…" : "Reset password"}
            </button>
          </div>
        </div>
      </div>
    </Scrim>
  );
}

function Scrim({ children, onClose }: { children: React.ReactNode; onClose: () => void }) {
  return (
    <div
      className="fixed inset-0 z-50 grid place-items-center p-6"
      style={{ background: "rgba(8, 7, 5, 0.65)", backdropFilter: "blur(4px)" }}
      onClick={onClose}
    >
      {children}
    </div>
  );
}
