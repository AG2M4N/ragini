import type { ReactNode } from "react";
import { StyleSheet, Text, View } from "react-native";
import { colors, serifFamily } from "@/theme";

export default function KVRow({
  k, v, total, tone,
}: {
  k: string;
  v: ReactNode;
  total?: boolean;
  tone?: "danger" | "good" | "warn" | "neutral";
}) {
  const valColor =
    tone === "danger" ? colors.bad :
    tone === "good"   ? colors.good :
    tone === "warn"   ? colors.warn :
    colors.paper;

  return (
    <View style={[s.row, total && s.totalRow]}>
      <Text style={s.k}>{k}</Text>
      {typeof v === "string" || typeof v === "number" ? (
        <Text style={[s.v, total && s.vTotal, { color: valColor }]}>{v}</Text>
      ) : (
        <View>{v}</View>
      )}
    </View>
  );
}

const s = StyleSheet.create({
  row: {
    flexDirection: "row",
    justifyContent: "space-between",
    alignItems: "baseline",
    paddingVertical: 6,
  },
  totalRow: {
    paddingTop: 12,
    marginTop: 6,
    borderTopWidth: StyleSheet.hairlineWidth,
    borderTopColor: colors.border,
  },
  k: { color: colors.paperMute, fontSize: 13 },
  v: { color: colors.paper, fontSize: 13, fontVariant: ["tabular-nums"] },
  vTotal: { fontFamily: serifFamily, fontSize: 18 },
});
