import { StyleSheet, Text, View } from "react-native";
import { colors } from "@/theme";

export default function Avatar({
  name, size = 30,
}: { name?: string | null; size?: number }) {
  const init = initials(name);
  return (
    <View
      style={[
        s.box,
        { width: size, height: size, borderRadius: size / 2 },
      ]}
    >
      <Text style={{ fontSize: size * 0.36, color: colors.paper2, fontWeight: "500" }}>
        {init}
      </Text>
    </View>
  );
}

function initials(s?: string | null): string {
  if (!s) return "—";
  return s.replace(/^(Mr\.|Mrs\.|Smt\.|Mst\.|Ms\.|Dr\.)\s*/i, "")
          .split(" ").filter(Boolean).slice(0, 2)
          .map((p) => p[0]).join("").toUpperCase();
}

const s = StyleSheet.create({
  box: {
    backgroundColor: colors.ink3,
    borderWidth: 1, borderColor: colors.border2,
    alignItems: "center", justifyContent: "center",
  },
});
