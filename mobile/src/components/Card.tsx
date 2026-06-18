import type { ReactNode } from "react";
import { StyleSheet, View, ViewStyle } from "react-native";
import { colors, radius } from "@/theme";

export default function Card({
  children, style, padded = true, flush = false,
}: {
  children: ReactNode;
  style?: ViewStyle;
  padded?: boolean;
  /** Removes padding (children control their own) */
  flush?: boolean;
}) {
  return (
    <View style={[s.card, padded && !flush && s.padded, style]}>
      {children}
    </View>
  );
}

const s = StyleSheet.create({
  card: {
    backgroundColor: colors.card,
    borderRadius: radius.lg,
    overflow: "hidden",
    borderWidth: StyleSheet.hairlineWidth,
    borderColor: colors.border,
  },
  padded: { padding: 18 },
});
