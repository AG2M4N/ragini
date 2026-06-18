import type { ReactNode } from "react";
import { StyleSheet, Text, View } from "react-native";

import { colors } from "@/theme";

// New tone vocabulary plus aliases that match the web app.
type Tone =
  | "neutral" | "good" | "bad" | "warn" | "info" | "accent" | "ghost"
  | "success" | "danger" | "warning";

const bg: Record<Tone, string> = {
  neutral: colors.cardalt,
  ghost:   "transparent",
  good:    colors.goodSoft,
  bad:     colors.badSoft,
  warn:    colors.warnSoft,
  info:    colors.infoSoft,
  accent:  colors.accentSoft,
  success: colors.goodSoft,
  danger:  colors.badSoft,
  warning: colors.warnSoft,
};
const fg: Record<Tone, string> = {
  neutral: colors.paper2,
  ghost:   colors.paperDim,
  good:    colors.good,
  bad:     colors.bad,
  warn:    colors.warn,
  info:    colors.info,
  accent:  colors.accent,
  success: colors.good,
  danger:  colors.bad,
  warning: colors.warn,
};

export default function Badge({
  children, tone = "neutral", dot = false,
}: { children: ReactNode; tone?: Tone; dot?: boolean }) {
  return (
    <View style={[s.box, { backgroundColor: bg[tone] }]}>
      {dot && <View style={[s.dot, { backgroundColor: fg[tone] }]} />}
      <Text style={[s.text, { color: fg[tone] }]}>{children}</Text>
    </View>
  );
}

const s = StyleSheet.create({
  box: {
    paddingHorizontal: 8,
    paddingVertical: 3,
    borderRadius: 999,
    alignSelf: "flex-start",
    flexDirection: "row",
    alignItems: "center",
    gap: 6,
  },
  dot:  { width: 6, height: 6, borderRadius: 3, opacity: 0.9 },
  text: { fontSize: 11.5, fontWeight: "500", letterSpacing: 0.2 },
});
