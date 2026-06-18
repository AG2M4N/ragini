import { useState } from "react";
import { FlatList, StyleSheet, Text, View } from "react-native";
import { useQuery } from "@tanstack/react-query";

import { auditClient } from "@/auth/api";
import Badge from "@/components/Badge";
import Screen from "@/components/Screen";
import { colors, monoFamily, spacing, text } from "@/theme";

const PAGE = 50;

const tone: Record<string, "good" | "bad" | "warn" | "info" | "neutral" | "accent"> = {
  login:                  "good",
  login_failed:           "bad",
  logout:                 "neutral",
  ingest_inserted:        "info",
  ingest_updated:         "info",
  ingest_stale:           "neutral",
  contact_added:          "info",
  contact_updated:        "info",
  report_pending:         "warn",
  report_mismatch:        "bad",
  report_matched:         "good",
  report_assigned_manual: "good",
  report_discarded:       "neutral",
  report_sent:            "accent",
  create_user:            "good",
  update_user:            "info",
  create_agent_key:       "good",
  revoke_agent_key:       "bad",
  change_password:        "info",
  set_recovery_password:  "info",
  password_recovered:     "warn",
  recovery_failed:        "bad",
};

export default function OwnerAudit() {
  const [page, setPage] = useState(0);
  const q = useQuery({
    queryKey: ["audit", page],
    queryFn:  () => auditClient.list({ limit: PAGE, offset: page * PAGE }),
  });

  return (
    <Screen
      title="Audit log"
      crumb="Every action is recorded"
      refreshing={q.isFetching}
      onRefresh={() => q.refetch()}
    >
      {q.isLoading && <Text style={text.dim}>Loading…</Text>}

      {q.data?.length === 0 && <Text style={text.dim}>No entries.</Text>}

      <FlatList
        data={q.data ?? []}
        scrollEnabled={false}
        keyExtractor={(e) => String(e.id)}
        ItemSeparatorComponent={() => <View style={{ height: 1, backgroundColor: colors.border }} />}
        renderItem={({ item }) => (
          <View style={s.row}>
            <View style={{ flexDirection: "row", alignItems: "center", gap: 8, flexWrap: "wrap" }}>
              <Badge tone={tone[item.action] ?? "neutral"}>{item.action}</Badge>
              <Text style={[text.dim, { fontFamily: monoFamily, fontSize: 11 }]}>
                {item.timestamp}
              </Text>
            </View>
            <Text style={s.actor}>{item.actor_name}</Text>
            {item.entity_type && (
              <Text style={s.entity}>
                {item.entity_type}/{item.entity_id}
              </Text>
            )}
            {item.details && (
              <Text style={s.details} numberOfLines={3}>
                {item.details}
              </Text>
            )}
            {item.ip_address && (
              <Text style={[text.dim, { fontFamily: monoFamily, fontSize: 11, marginTop: 4 }]}>
                {item.ip_address}
              </Text>
            )}
          </View>
        )}
        ListFooterComponent={
          q.data && q.data.length === PAGE ? (
            <View style={s.footer}>
              <Text
                style={s.footerBtn}
                onPress={() => setPage(0)}
              >Back to top</Text>
              <Text
                style={s.footerBtn}
                onPress={() => setPage((p) => p + 1)}
              >Older →</Text>
            </View>
          ) : null
        }
      />
    </Screen>
  );
}

const s = StyleSheet.create({
  row: {
    paddingVertical: spacing.md,
  },
  actor: { color: colors.paper, fontSize: 13, fontWeight: "500", marginTop: 6 },
  entity: { color: colors.paperMute, fontSize: 12, marginTop: 2, fontFamily: monoFamily },
  details: { color: colors.paperDim, fontSize: 12, marginTop: 4 },
  footer: {
    flexDirection: "row",
    justifyContent: "space-between",
    paddingVertical: spacing.lg,
  },
  footerBtn: {
    color: colors.accent2,
    fontSize: 13,
  },
});
