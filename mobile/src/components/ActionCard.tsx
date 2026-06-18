import { Pressable, StyleSheet, Text, View } from "react-native";
import { colors, radius, serifFamily } from "@/theme";

export default function ActionCard({
  count, title, sub, alert, onPress,
}: {
  count: number;
  title: string;
  sub?: string;
  alert?: boolean;
  onPress: () => void;
}) {
  return (
    <Pressable
      onPress={onPress}
      style={({ pressed }) => [
        s.card,
        pressed && { backgroundColor: colors.cardalt, borderColor: colors.border2 },
      ]}
    >
      <Text style={[s.count, alert && { color: colors.accent }]}>
        {count.toLocaleString("en-IN")}
      </Text>
      <View style={{ flex: 1, minWidth: 0 }}>
        <Text style={s.title}>{title}</Text>
        {sub && <Text style={s.sub}>{sub}</Text>}
      </View>
      <Text style={s.arrow}>→</Text>
    </Pressable>
  );
}

const s = StyleSheet.create({
  card: {
    flexDirection: "row",
    alignItems: "center",
    gap: 14,
    padding: 14,
    backgroundColor: colors.card,
    borderRadius: radius.md,
    borderWidth: StyleSheet.hairlineWidth,
    borderColor: colors.border,
  },
  count: {
    fontFamily: serifFamily,
    fontSize: 30,
    color: colors.paper,
    letterSpacing: -0.6,
    minWidth: 48,
    fontVariant: ["tabular-nums"],
  },
  title: { fontSize: 13.5, color: colors.paper },
  sub:   { fontSize: 11.5, color: colors.paperMute, marginTop: 2 },
  arrow: { color: colors.paperMute, fontSize: 16, marginLeft: 4 },
});
