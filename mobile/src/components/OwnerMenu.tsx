// Owner menu — slides up from the bottom as a modal sheet.
// Lists the same owner-only sections the web app sidebar has,
// and pushes the corresponding mobile screen on tap.

import {
  Modal,
  Pressable,
  StyleSheet,
  Text,
  View,
} from "react-native";
import { useNavigation } from "@react-navigation/native";
import type { NativeStackNavigationProp } from "@react-navigation/native-stack";

import { colors, radius, serifFamily, spacing } from "@/theme";
import type { RootStackParamList } from "@/navigation/types";

type Dest = keyof RootStackParamList;

const ITEMS: { label: string; dest: Dest; glyph: string; sub: string }[] = [
  { label: "Users",       dest: "OwnerUsers",     glyph: "👤", sub: "Manage staff and owner accounts" },
  { label: "Agent Keys",  dest: "OwnerAgentKeys", glyph: "🔑", sub: "Reception PC API keys" },
  { label: "Audit Log",   dest: "OwnerAudit",     glyph: "📋", sub: "Every action by every actor" },
  { label: "Backups",     dest: "OwnerBackups",   glyph: "🗄️", sub: "Snapshots and restore" },
  { label: "Config",      dest: "OwnerConfig",    glyph: "⚙️", sub: "Server config + recovery password" },
];

export default function OwnerMenu({
  visible, onClose,
}: { visible: boolean; onClose: () => void }) {
  const nav = useNavigation<NativeStackNavigationProp<RootStackParamList>>();

  return (
    <Modal
      visible={visible}
      animationType="slide"
      transparent
      onRequestClose={onClose}
    >
      <Pressable style={s.backdrop} onPress={onClose}>
        <Pressable style={s.sheet} onPress={(e) => e.stopPropagation()}>
          <View style={s.grabber} />
          <Text style={s.title}>Owner tools</Text>
          <Text style={s.sub}>
            Administrative settings — only owners see this menu.
          </Text>

          <View style={{ marginTop: spacing.lg }}>
            {ITEMS.map((it, i) => (
              <Pressable
                key={it.dest}
                onPress={() => {
                  onClose();
                  nav.navigate(it.dest as never);
                }}
                style={({ pressed }) => [
                  s.row,
                  i > 0 && s.divider,
                  pressed && { backgroundColor: colors.cardalt },
                ]}
              >
                <Text style={s.glyph}>{it.glyph}</Text>
                <View style={{ flex: 1 }}>
                  <Text style={s.itemLabel}>{it.label}</Text>
                  <Text style={s.itemSub}>{it.sub}</Text>
                </View>
                <Text style={s.chevron}>›</Text>
              </Pressable>
            ))}
          </View>

          <Pressable
            style={({ pressed }) => [s.cancel, pressed && { opacity: 0.7 }]}
            onPress={onClose}
          >
            <Text style={s.cancelText}>Close</Text>
          </Pressable>
        </Pressable>
      </Pressable>
    </Modal>
  );
}

const s = StyleSheet.create({
  backdrop: { flex: 1, backgroundColor: "rgba(8, 7, 5, 0.6)", justifyContent: "flex-end" },
  sheet: {
    backgroundColor: colors.card,
    borderTopLeftRadius: radius.lg,
    borderTopRightRadius: radius.lg,
    paddingHorizontal: spacing.lg,
    paddingTop: spacing.sm,
    paddingBottom: spacing.xl,
    borderTopWidth: StyleSheet.hairlineWidth,
    borderTopColor: colors.border2,
  },
  grabber: {
    width: 36, height: 4, borderRadius: 2,
    backgroundColor: colors.border2,
    alignSelf: "center",
    marginBottom: spacing.md,
  },
  title: {
    fontFamily: serifFamily,
    fontSize: 22,
    color: colors.paper,
    letterSpacing: -0.4,
  },
  sub: { color: colors.paperDim, fontSize: 13, marginTop: 2 },

  row: {
    flexDirection: "row",
    alignItems: "center",
    paddingVertical: spacing.md,
    paddingHorizontal: spacing.sm,
  },
  divider: {
    borderTopWidth: StyleSheet.hairlineWidth,
    borderTopColor: colors.border,
  },
  glyph:     { fontSize: 22, marginRight: spacing.md, width: 28, textAlign: "center" },
  itemLabel: { color: colors.paper, fontSize: 15, fontWeight: "500" },
  itemSub:   { color: colors.paperMute, fontSize: 12, marginTop: 2 },
  chevron:   { color: colors.paperMute, fontSize: 20 },

  cancel: {
    marginTop: spacing.lg,
    backgroundColor: colors.cardalt,
    paddingVertical: 12,
    borderRadius: radius.sm,
    alignItems: "center",
  },
  cancelText: { color: colors.paper, fontSize: 14, fontWeight: "500" },
});
