import type { ReactNode } from "react";
import {
  Modal as RNModal,
  Pressable,
  StyleSheet,
  Text,
  View,
} from "react-native";

import { colors, radius, serifFamily, spacing } from "@/theme";

export default function Modal({
  visible, onClose, title, subtitle, children,
}: {
  visible: boolean;
  onClose: () => void;
  title?: string;
  subtitle?: string;
  children: ReactNode;
}) {
  return (
    <RNModal
      visible={visible}
      transparent
      animationType="fade"
      onRequestClose={onClose}
    >
      <Pressable style={s.backdrop} onPress={onClose}>
        <Pressable style={s.card} onPress={(e) => e.stopPropagation()}>
          {(title || subtitle) && (
            <View style={s.header}>
              {title && <Text style={s.title}>{title}</Text>}
              {subtitle && <Text style={s.subtitle}>{subtitle}</Text>}
            </View>
          )}
          <View style={s.body}>{children}</View>
        </Pressable>
      </Pressable>
    </RNModal>
  );
}

const s = StyleSheet.create({
  backdrop: {
    flex: 1,
    backgroundColor: "rgba(8, 7, 5, 0.65)",
    alignItems: "center",
    justifyContent: "center",
    padding: spacing.lg,
  },
  card: {
    width: "100%",
    maxWidth: 420,
    backgroundColor: colors.card,
    borderRadius: radius.lg,
    borderWidth: StyleSheet.hairlineWidth,
    borderColor: colors.border2,
  },
  header: {
    padding: spacing.lg,
    borderBottomWidth: StyleSheet.hairlineWidth,
    borderBottomColor: colors.border,
  },
  title: { fontFamily: serifFamily, fontSize: 18, color: colors.paper },
  subtitle: { color: colors.paperDim, fontSize: 13, marginTop: 6 },
  body: { padding: spacing.lg, gap: spacing.md },
});
