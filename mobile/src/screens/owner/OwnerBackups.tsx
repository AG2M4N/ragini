import { Alert, Pressable, StyleSheet, Text, View } from "react-native";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { backupClient } from "@/auth/api";
import Badge from "@/components/Badge";
import Card from "@/components/Card";
import Screen from "@/components/Screen";
import { colors, radius, serifFamily, spacing, text } from "@/theme";

export default function OwnerBackups() {
  const qc = useQueryClient();
  const backupsQ = useQuery({
    queryKey: ["backups"],
    queryFn:  () => backupClient.list(),
  });

  const run = useMutation({
    mutationFn: () => backupClient.run(),
    onSuccess:  () => {
      Alert.alert("Backup", "Backup completed.");
      qc.invalidateQueries({ queryKey: ["backups"] });
    },
    onError: (e) => Alert.alert("Backup failed", (e as Error).message),
  });

  const restore = useMutation({
    mutationFn: (ts: string) => backupClient.restore(ts),
    onSuccess:  (data) => {
      Alert.alert("Restored", `From ${data.restored_from}`);
      qc.invalidateQueries({ queryKey: ["backups"] });
    },
    onError: (e) => Alert.alert("Restore failed", (e as Error).message),
  });

  function confirmRestore(ts: string, label: string) {
    Alert.alert(
      "Restore from this snapshot?",
      `${label}\n\nThe current database will be saved as a pre-restore safety snapshot first.\n\nRecords added after this backup point will no longer be active (but remain in the backup folder).`,
      [
        { text: "Cancel", style: "cancel" },
        { text: "Restore", style: "destructive", onPress: () => restore.mutate(ts) },
      ],
    );
  }

  return (
    <Screen
      title="Backups"
      crumb={backupsQ.data ? `${backupsQ.data.length} snapshots` : "Loading"}
      refreshing={backupsQ.isFetching}
      onRefresh={() => backupsQ.refetch()}
      rightAccessory={
        <Pressable
          style={({ pressed }) => [styles.runBtn, pressed && { opacity: 0.85 }]}
          disabled={run.isPending}
          onPress={() => run.mutate()}
        >
          <Text style={styles.runBtnText}>
            {run.isPending ? "…" : "↓ Backup now"}
          </Text>
        </Pressable>
      }
    >
      <Text style={[text.dim, { marginBottom: spacing.sm }]}>
        Automatic daily backups + the ability to take one now or restore from any snapshot.
      </Text>

      {backupsQ.data?.length === 0 && (
        <Text style={[text.dim, { textAlign: "center", padding: spacing.xl }]}>
          No backups yet. Tap "Backup now" to create the first one.
        </Text>
      )}

      {backupsQ.data?.map((b: {
          timestamp: string; label: string; db_size_kb: number; has_salt: boolean;
        }) => (
        <Card key={b.timestamp}>
          <View style={{ flexDirection: "row", alignItems: "center" }}>
            <View style={{ flex: 1 }}>
              <Text style={styles.label}>{b.label}</Text>
              <View style={{ flexDirection: "row", gap: spacing.md, marginTop: 4, alignItems: "center" }}>
                <Text style={text.dim}>{b.db_size_kb} KB</Text>
                {b.has_salt
                  ? <Badge tone="good">✓ pair</Badge>
                  : <Badge tone="warn">⚠ no salt</Badge>}
              </View>
            </View>
            <Pressable
              style={({ pressed }) => [styles.restoreBtn, pressed && { opacity: 0.7 }]}
              onPress={() => confirmRestore(b.timestamp, b.label)}
              disabled={restore.isPending}
            >
              <Text style={styles.restoreText}>Restore</Text>
            </Pressable>
          </View>
        </Card>
      ))}
    </Screen>
  );
}

const styles = StyleSheet.create({
  runBtn: {
    backgroundColor: colors.accent,
    paddingHorizontal: 12, paddingVertical: 6,
    borderRadius: 6,
  },
  runBtnText: { color: "#1a1305", fontSize: 12, fontWeight: "700" },

  label: { fontFamily: serifFamily, fontSize: 16, color: colors.paper },

  restoreBtn: {
    backgroundColor: colors.badSoft,
    paddingHorizontal: 12, paddingVertical: 8,
    borderRadius: radius.sm,
  },
  restoreText: { color: colors.bad, fontSize: 12, fontWeight: "600" },
});
