import { Pressable, StyleSheet, Text } from "react-native";
import { colors } from "@/theme";

export default function Chip({
  on, onPress, children,
}: {
  on: boolean;
  onPress: () => void;
  children: string;
}) {
  return (
    <Pressable
      onPress={onPress}
      style={[s.chip, on && s.chipOn]}
    >
      <Text style={[s.text, on && s.textOn]}>{children}</Text>
    </Pressable>
  );
}

const s = StyleSheet.create({
  chip: {
    height: 30,
    paddingHorizontal: 12,
    borderRadius: 999,
    backgroundColor: colors.cardalt,
    borderWidth: 1,
    borderColor: colors.border2,
    alignItems: "center",
    justifyContent: "center",
  },
  chipOn: {
    backgroundColor: colors.accentSoft,
    borderColor: "transparent",
  },
  text:   { fontSize: 12, color: colors.paper2 },
  textOn: { color: colors.accent2, fontWeight: "600" },
});
