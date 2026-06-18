// KPI tile — compact metric card with serif number, mustard label.

import type { ReactNode } from "react";
import { StyleSheet, Text, View } from "react-native";
import { colors, radius, serifFamily, spacing } from "@/theme";

type Tone = "neutral" | "good" | "bad" | "warn" | "info" | "accent";
const valColor: Record<Tone, string> = {
  neutral: colors.paper,
  good:    colors.good,
  bad:     colors.bad,
  warn:    colors.warn,
  info:    colors.info,
  accent:  colors.accent,
};

export default function StatTile({
  label, value, hint, tone = "neutral",
}: {
  label: string;
  value: ReactNode;
  hint?: ReactNode;
  tone?: Tone;
}) {
  return (
    <View style={s.tile}>
      <Text style={s.label}>{label}</Text>
      <Text style={[s.value, { color: valColor[tone] }]}>{value}</Text>
      {hint && <Text style={s.hint}>{hint}</Text>}
    </View>
  );
}

const s = StyleSheet.create({
  tile: {
    flex: 1,
    backgroundColor: colors.card,
    borderRadius: radius.md,
    padding: spacing.md,
    borderWidth: StyleSheet.hairlineWidth,
    borderColor: colors.border,
  },
  label: {
    fontSize: 10.5,
    color: colors.paperMute,
    textTransform: "uppercase",
    letterSpacing: 1.1,
  },
  value: {
    fontFamily: serifFamily,
    fontSize: 26,
    letterSpacing: -0.5,
    marginTop: 6,
  },
  hint: {
    fontSize: 11,
    color: colors.paperMute,
    marginTop: 2,
  },
});
