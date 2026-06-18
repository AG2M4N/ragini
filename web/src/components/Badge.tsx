import type { ReactNode } from "react";

// Tone vocabulary:
//   neutral  default chrome
//   good     paid, ready, online      (sage)
//   bad      dues, errors             (terracotta)
//   warn     attention                (mustard)
//   info     sent, neutral-positive   (dusty sky)
//   accent   highlighted              (saffron)
//   ghost    transparent chip
type Tone = "neutral" | "good" | "bad" | "warn" | "info" | "accent" | "ghost"
          // backward-compat aliases used by existing pages
          | "success" | "danger" | "warning";

const map: Record<Tone, string> = {
  neutral: "",
  good:    "badge-good",
  bad:     "badge-bad",
  warn:    "badge-warn",
  info:    "badge-info",
  accent:  "badge-accent",
  ghost:   "badge-ghost",
  // aliases
  success: "badge-good",
  danger:  "badge-bad",
  warning: "badge-warn",
};

export default function Badge({
  children,
  tone = "neutral",
  dot = false,
}: {
  children: ReactNode;
  tone?: Tone;
  dot?: boolean;
}) {
  return (
    <span className={`badge ${map[tone]}`}>
      {dot && <span className="dot" />}
      {children}
    </span>
  );
}
