// Ragini Diagnostic — mobile theme
// Warm dark "ledger" — paper and ink, not tech-blue. Saffron accent.

import { Platform } from "react-native";

export const colors = {
  // surfaces — warm charcoals
  bg:        "#0e0d0b",
  card:      "#15140f",
  cardalt:   "#1c1a14",
  ink3:      "#26231b",
  ink4:      "#322e23",

  border:    "rgba(245, 238, 220, 0.07)",
  border2:   "rgba(245, 238, 220, 0.12)",

  // text — warm paper whites
  paper:     "#f3ecdb",
  paper2:    "#d9d1bd",
  paperDim:  "#a59d8a",
  paperMute: "#76705f",

  // accent — saffron / warm amber
  accent:    "#e6a648",
  accent2:   "#f0bd6e",
  accentDim: "#8a6428",
  accentSoft:"rgba(230, 166, 72, 0.13)",

  // functional — restrained, natural pigments
  good:    "#86b89c",      // sage — paid, ready, online
  goodSoft:"rgba(134, 184, 156, 0.13)",
  bad:     "#d8654a",      // terracotta — dues, errors
  badSoft: "rgba(216, 101, 74, 0.14)",
  warn:    "#d6a851",      // mustard — discount, attention
  warnSoft:"rgba(214, 168, 81, 0.13)",
  info:    "#7ea7c8",      // dusty sky — sent
  infoSoft:"rgba(126, 167, 200, 0.13)",

  // legacy aliases used by existing screens
  text:    "#f3ecdb",
  dim:     "#a59d8a",
  success: "#86b89c",
  danger:  "#d8654a",
  warning: "#d6a851",
};

export const spacing = {
  xs: 4, sm: 8, md: 12, lg: 16, xl: 24, xxl: 32,
};

export const radius = {
  sm: 6, md: 10, lg: 14, xl: 20,
};

// ── Type families ──────────────────────────────────────────────────────────
// We don't bundle web fonts on mobile — use the platform's default serif/mono.
// The visual move that matters is the serif vs sans contrast.

export const serifFamily = Platform.select({
  ios:     "Georgia",
  android: "serif",
  default: "serif",
}) as string;

export const monoFamily = Platform.select({
  ios:     "Menlo",
  android: "monospace",
  default: "monospace",
}) as string;

// ── Text presets ───────────────────────────────────────────────────────────
export const text = {
  h1:     { fontSize: 26, fontFamily: serifFamily, color: colors.paper, letterSpacing: -0.4 },
  h2:     { fontSize: 18, fontFamily: serifFamily, color: colors.paper },
  hero:   {
    fontSize: 48, fontFamily: serifFamily, color: colors.paper,
    letterSpacing: -1.2, lineHeight: 50,
  },
  label:  {
    fontSize: 11, color: colors.paperMute,
    textTransform: "uppercase" as const, letterSpacing: 1.1,
    fontWeight: "500" as const,
  },
  body:   { fontSize: 14, color: colors.paper },
  dim:    { fontSize: 12, color: colors.paperDim },
  mute:   { fontSize: 11, color: colors.paperMute },
  mono:   { fontFamily: monoFamily, fontSize: 12, color: colors.paper2 },
  serif:  { fontFamily: serifFamily, color: colors.paper },
};
