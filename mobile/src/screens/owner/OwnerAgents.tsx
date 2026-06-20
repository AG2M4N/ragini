import { useState } from "react";
import { Alert, Pressable, StyleSheet, Text, View } from "react-native";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { relativeTime } from "@ragini/shared";
import type { AgentHealth, AgentFailureType } from "@ragini/shared";

import { agentHealthClient } from "@/auth/api";
import Badge from "@/components/Badge";
import Card from "@/components/Card";
import Screen from "@/components/Screen";
import { colors, serifFamily, spacing, text } from "@/theme";

type Row = {
  type: AgentFailureType;
  id: string;
  key: string;
  primary: string;
  secondary?: string;
  attempts?: number;
  ageSeconds?: number;
};

function rowsFor(a: AgentHealth): Row[] {
  const out: Row[] = [];
  for (const it of a.queue_failed ?? [])
    out.push({
      type: "queue", id: String(it.id), key: `queue:${it.id}`,
      primary: it.label || it.endpoint || "Stuck sync",
      secondary: it.last_error, attempts: it.attempts,
    });
  for (const it of a.booking_failed ?? [])
    out.push({
      type: "booking_failed", id: it.name!, key: `booking_failed:${it.name}`,
      primary: it.name!, secondary: it.reason || "Could not be read",
      ageSeconds: it.age_seconds,
    });
  for (const it of a.report_failed ?? [])
    out.push({
      type: "report_failed", id: it.name!, key: `report_failed:${it.name}`,
      primary: it.name!, secondary: it.reason || "Could not be read",
      ageSeconds: it.age_seconds,
    });
  return out;
}

function age(s?: number): string {
  if (s == null) return "";
  if (s < 90) return `${s}s`;
  if (s < 5400) return `${Math.round(s / 60)}m`;
  if (s < 172800) return `${Math.round(s / 3600)}h`;
  return `${Math.round(s / 86400)}d`;
}

function isOnline(lastSeen: string | null): boolean {
  if (!lastSeen) return false;
  return Date.now() - new Date(lastSeen.replace(" ", "T")).getTime() < 5 * 60 * 1000;
}

export default function OwnerAgents() {
  const qc = useQueryClient();
  const q = useQuery({
    queryKey: ["agents-health"],
    queryFn:  () => agentHealthClient.list(),
    refetchInterval: 15_000,
  });

  const [pending, setPending] = useState<Set<string>>(new Set());

  const cancel = useMutation({
    mutationFn: (v: { agentId: string; type: AgentFailureType; id: string }) =>
      agentHealthClient.cancel(v.agentId, v.type, v.id),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["agents-health"] }),
  });

  function del(agentId: string, r: Row) {
    Alert.alert("Delete this stuck item?", `${r.primary}\n\nThe agent will stop retrying it.`, [
      { text: "Cancel", style: "cancel" },
      {
        text: "Delete", style: "destructive",
        onPress: () => {
          setPending((p) => new Set(p).add(`${agentId}|${r.key}`));
          cancel.mutate({ agentId, type: r.type, id: r.id });
        },
      },
    ]);
  }

  return (
    <Screen
      title="Agents"
      crumb={q.data ? `${q.data.length} agents` : "Loading"}
      refreshing={q.isFetching}
      onRefresh={() => q.refetch()}
    >
      <Text style={[text.dim, { marginBottom: spacing.sm }]}>
        Items stuck on each reception PC — uploads still retrying to the server,
        or files the agent couldn't read. Delete one to stop it retrying.
      </Text>

      {q.data?.map((a: AgentHealth) => {
        const all = rowsFor(a);
        const rows = all.filter((r) => !pending.has(`${a.agent_id}|${r.key}`));
        const pend = all.filter((r) => pending.has(`${a.agent_id}|${r.key}`));
        return (
          <Card key={a.agent_id}>
            <View style={styles.head}>
              <Text style={styles.agentId}>{a.agent_id}</Text>
              {isOnline(a.last_seen_at)
                ? <Badge tone="good" dot>Online</Badge>
                : <Badge tone="neutral">Offline</Badge>}
            </View>
            {a.description && <Text style={styles.meta}>{a.description}</Text>}

            {all.length === 0 ? (
              <Text style={styles.clear}>✓ All clear — everything is syncing</Text>
            ) : (
              <View style={{ marginTop: spacing.sm, gap: spacing.sm }}>
                {rows.map((r) => (
                  <View key={r.key} style={styles.row}>
                    <View style={{ flex: 1 }}>
                      <View style={styles.rowTop}>
                        <Badge tone={r.type === "queue" ? "warn" : "bad"}>
                          {r.type === "queue" ? "Retrying" : "Unreadable"}
                        </Badge>
                        <Text style={styles.primary} numberOfLines={1}>{r.primary}</Text>
                      </View>
                      {r.secondary ? (
                        <Text style={styles.secondary} numberOfLines={2}>{r.secondary}</Text>
                      ) : null}
                      <Text style={styles.metaSm}>
                        {r.attempts != null ? `retried ${r.attempts}×` : ""}
                        {r.ageSeconds != null ? `waiting ${age(r.ageSeconds)}` : ""}
                      </Text>
                    </View>
                    <Pressable
                      style={({ pressed }) => [styles.delBtn, pressed && { opacity: 0.7 }]}
                      onPress={() => del(a.agent_id, r)}
                    >
                      <Text style={styles.delText}>Delete</Text>
                    </Pressable>
                  </View>
                ))}
                {pend.map((r) => (
                  <View key={r.key} style={[styles.row, { opacity: 0.5 }]}>
                    <Text style={[styles.primary, { flex: 1 }]} numberOfLines={1}>{r.primary}</Text>
                    <Text style={styles.metaSm}>Deleting…</Text>
                  </View>
                ))}
              </View>
            )}

            {a.reported_at && (
              <Text style={[styles.metaSm, { marginTop: spacing.sm }]}>
                reported {relativeTime(a.reported_at)}
              </Text>
            )}
          </Card>
        );
      })}
    </Screen>
  );
}

const styles = StyleSheet.create({
  head: { flexDirection: "row", alignItems: "center", justifyContent: "space-between", gap: spacing.sm },
  agentId: { fontFamily: serifFamily, fontSize: 16, color: colors.paper, flexShrink: 1 },
  meta:    { color: colors.paperMute, fontSize: 12, marginTop: 2 },
  metaSm:  { color: colors.paperMute, fontSize: 11, marginTop: 2 },
  clear:   { color: colors.good, fontSize: 13, marginTop: spacing.sm },
  row: {
    flexDirection: "row", alignItems: "flex-start", gap: spacing.sm,
    borderTopWidth: 1, borderTopColor: colors.border2, paddingTop: spacing.sm,
  },
  rowTop:  { flexDirection: "row", alignItems: "center", gap: spacing.sm },
  primary: { color: colors.paper, fontSize: 13, flexShrink: 1 },
  secondary: { color: colors.paperMute, fontSize: 12, marginTop: 3 },
  delBtn: {
    backgroundColor: colors.badSoft, paddingHorizontal: 12, paddingVertical: 6, borderRadius: 6,
  },
  delText: { color: colors.bad, fontSize: 12, fontWeight: "600" },
});
