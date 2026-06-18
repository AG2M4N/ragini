import type { ReactNode } from "react";
import {
  Pressable,
  RefreshControl,
  ScrollView,
  StyleSheet,
  Text,
  View,
} from "react-native";
import { SafeAreaView } from "react-native-safe-area-context";

import { colors, serifFamily, spacing } from "@/theme";

export default function Screen({
  title,
  crumb,
  subtitle,
  children,
  refreshing = false,
  onRefresh,
  rightAccessory,
  onMenu,
}: {
  title?: string;
  crumb?: string;
  subtitle?: string;
  children: ReactNode;
  refreshing?: boolean;
  onRefresh?: () => void;
  rightAccessory?: ReactNode;
  /** If provided, a three-line hamburger button appears in the top-right
   *  and calls this when tapped. */
  onMenu?: () => void;
}) {
  return (
    <SafeAreaView style={s.root} edges={["top"]}>
      <ScrollView
        contentContainerStyle={s.scroll}
        refreshControl={
          onRefresh ? (
            <RefreshControl
              refreshing={refreshing}
              onRefresh={onRefresh}
              tintColor={colors.accent}
            />
          ) : undefined
        }
      >
        {(title || crumb) && (
          <View style={s.header}>
            <View style={{ flex: 1 }}>
              {crumb && <Text style={s.crumb}>{crumb}</Text>}
              {title && <Text style={s.title}>{title}</Text>}
              {subtitle && <Text style={s.subtitle}>{subtitle}</Text>}
            </View>
            <View style={{ flexDirection: "row", alignItems: "center", gap: 8 }}>
              {rightAccessory}
              {onMenu && <HamburgerBtn onPress={onMenu} />}
            </View>
          </View>
        )}
        <View style={s.content}>{children}</View>
      </ScrollView>
    </SafeAreaView>
  );
}

function HamburgerBtn({ onPress }: { onPress: () => void }) {
  return (
    <Pressable
      onPress={onPress}
      hitSlop={10}
      style={({ pressed }) => [s.menuBtn, pressed && { backgroundColor: colors.ink3 }]}
    >
      <View style={s.line} />
      <View style={s.line} />
      <View style={s.line} />
    </Pressable>
  );
}

const s = StyleSheet.create({
  root: { flex: 1, backgroundColor: colors.bg },
  scroll: { paddingBottom: spacing.xxl },
  header: {
    paddingHorizontal: spacing.lg,
    paddingTop: spacing.lg,
    paddingBottom: spacing.md,
    flexDirection: "row",
    alignItems: "flex-end",
  },
  crumb: {
    color: colors.paperMute,
    fontSize: 11,
    letterSpacing: 1.2,
    textTransform: "uppercase",
    marginBottom: 4,
  },
  title: {
    fontFamily: serifFamily,
    fontSize: 26,
    color: colors.paper,
    letterSpacing: -0.5,
  },
  subtitle: { color: colors.paperDim, fontSize: 13, marginTop: 2 },
  content: { paddingHorizontal: spacing.lg, gap: spacing.md },

  menuBtn: {
    width: 36, height: 36, borderRadius: 8,
    backgroundColor: colors.cardalt,
    justifyContent: "center",
    alignItems: "center",
    gap: 4,
    borderWidth: StyleSheet.hairlineWidth,
    borderColor: colors.border2,
  },
  line: {
    width: 16, height: 1.5,
    backgroundColor: colors.paper2,
    borderRadius: 1,
  },
});
