import { useState } from "react";
import {
  Alert,
  Pressable,
  StyleSheet,
  Text,
  TextInput,
  View,
} from "react-native";
import * as Clipboard from "expo-clipboard";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { relativeTime } from "@ragini/shared";

import { agentKeysClient } from "@/auth/api";
import Badge from "@/components/Badge";
import Card from "@/components/Card";
import Modal from "@/components/Modal";
import Screen from "@/components/Screen";
import { colors, monoFamily, radius, serifFamily, spacing, text } from "@/theme";

export default function OwnerAgentKeys() {
  const qc = useQueryClient();
  const keysQ = useQuery({
    queryKey: ["agent-keys"],
    queryFn:  () => agentKeysClient.list(),
    refetchInterval: 30_000,
  });

  const [showNew, setShowNew] = useState(false);
  const [created, setCreated] = useState<{ agent_id: string; api_key: string } | null>(null);

  const revoke = useMutation({
    mutationFn: (id: string) => agentKeysClient.revoke(id),
    onSuccess:  () => qc.invalidateQueries({ queryKey: ["agent-keys"] }),
  });

  function isOnline(lastSeen: string | null): boolean {
    if (!lastSeen) return false;
    const d = new Date(lastSeen.replace(" ", "T"));
    return Date.now() - d.getTime() < 5 * 60 * 1000;
  }

  function confirmRevoke(id: string) {
    Alert.alert(
      "Revoke this agent key?",
      `${id} will no longer be able to POST records or reports.`,
      [
        { text: "Cancel", style: "cancel" },
        { text: "Revoke", style: "destructive", onPress: () => revoke.mutate(id) },
      ],
    );
  }

  return (
    <Screen
      title="Agent Keys"
      crumb={keysQ.data ? `${keysQ.data.length} agents` : "Loading"}
      refreshing={keysQ.isFetching}
      onRefresh={() => keysQ.refetch()}
      rightAccessory={
        <Pressable
          style={({ pressed }) => [styles.add, pressed && { opacity: 0.85 }]}
          onPress={() => setShowNew(true)}
        >
          <Text style={styles.addText}>+ New</Text>
        </Pressable>
      }
    >
      <Text style={[text.dim, { marginBottom: spacing.sm }]}>
        Plaintext keys are shown only at creation time. Copy into each
        agent's <Text style={{ fontFamily: monoFamily, color: colors.paper2 }}>config.json</Text>{" "}
        immediately.
      </Text>

      {keysQ.data?.map((k: {
          id: number; agent_id: string; description: string | null;
          active: number; last_seen_at: string | null; last_seen_ip: string | null;
        }) => {
        const online = k.active === 1 && isOnline(k.last_seen_at);
        return (
          <Card key={k.id}>
            <View style={{ flexDirection: "row", alignItems: "flex-start" }}>
              <View style={{ flex: 1 }}>
                <Text style={styles.agentId}>{k.agent_id}</Text>
                {k.description && (
                  <Text style={styles.meta}>{k.description}</Text>
                )}
                <View style={{ flexDirection: "row", gap: spacing.md, marginTop: spacing.sm }}>
                  {k.active === 0
                    ? <Badge tone="bad">Revoked</Badge>
                    : online ? <Badge tone="good" dot>Online</Badge>
                              : <Badge tone="neutral">Offline</Badge>}
                  {k.last_seen_at && (
                    <Text style={styles.meta}>seen {relativeTime(k.last_seen_at)}</Text>
                  )}
                </View>
                {k.last_seen_ip && (
                  <Text style={[styles.meta, { fontFamily: monoFamily, marginTop: 2 }]}>
                    {k.last_seen_ip}
                  </Text>
                )}
              </View>
              {k.active === 1 && (
                <Pressable
                  style={({ pressed }) => [styles.revokeBtn, pressed && { opacity: 0.7 }]}
                  onPress={() => confirmRevoke(k.agent_id)}
                >
                  <Text style={styles.revokeText}>Revoke</Text>
                </Pressable>
              )}
            </View>
          </Card>
        );
      })}

      {showNew && (
        <NewKeyModal
          onClose={() => setShowNew(false)}
          onCreated={(payload) => {
            setShowNew(false);
            setCreated(payload);
            qc.invalidateQueries({ queryKey: ["agent-keys"] });
          }}
        />
      )}
      {created && <CreatedKeyModal data={created} onClose={() => setCreated(null)} />}
    </Screen>
  );
}

function NewKeyModal({
  onClose, onCreated,
}: { onClose: () => void; onCreated: (d: { agent_id: string; api_key: string }) => void }) {
  const [id, setId]     = useState("");
  const [desc, setDesc] = useState("");

  const create = useMutation({
    mutationFn: () => agentKeysClient.create(id, desc || undefined),
    onSuccess:  (data) => onCreated({ agent_id: data.agent_id, api_key: data.api_key }),
  });

  return (
    <Modal visible onClose={onClose} title="New agent key">
      <View>
        <Text style={styles.label}>Agent ID</Text>
        <TextInput
          style={styles.input}
          value={id}
          onChangeText={setId}
          placeholder="agent-pc-1"
          placeholderTextColor={colors.paperMute}
          autoCapitalize="none"
        />
      </View>
      <View>
        <Text style={styles.label}>Description (optional)</Text>
        <TextInput
          style={styles.input}
          value={desc}
          onChangeText={setDesc}
          placeholder="Reception desk 1"
          placeholderTextColor={colors.paperMute}
        />
      </View>
      {create.isError && (
        <Text style={{ color: colors.bad, fontSize: 12 }}>
          {(create.error as Error).message}
        </Text>
      )}
      <View style={{ flexDirection: "row", gap: spacing.sm }}>
        <Pressable style={[styles.btnGhost, { flex: 1 }]} onPress={onClose}>
          <Text style={styles.btnGhostText}>Cancel</Text>
        </Pressable>
        <Pressable
          style={[
            styles.btnPrimary,
            { flex: 1 },
            (id.length < 2 || create.isPending) && { opacity: 0.5 },
          ]}
          disabled={id.length < 2 || create.isPending}
          onPress={() => create.mutate()}
        >
          <Text style={styles.btnPrimaryText}>
            {create.isPending ? "Generating…" : "Generate"}
          </Text>
        </Pressable>
      </View>
    </Modal>
  );
}

function CreatedKeyModal({
  data, onClose,
}: { data: { agent_id: string; api_key: string }; onClose: () => void }) {
  const [copied, setCopied] = useState(false);

  async function copy() {
    await Clipboard.setStringAsync(data.api_key);
    setCopied(true);
    setTimeout(() => setCopied(false), 2000);
  }

  return (
    <Modal visible onClose={onClose} title="Key generated — save it now">
      <View style={styles.warnBox}>
        <Text style={styles.warnText}>
          ⚠ This is the only time the plaintext key will be shown. Copy it now.
        </Text>
      </View>
      <View>
        <Text style={styles.label}>Agent ID</Text>
        <View style={styles.codeBox}>
          <Text style={styles.codeText}>{data.agent_id}</Text>
        </View>
      </View>
      <View>
        <Text style={styles.label}>API Key</Text>
        <View style={styles.codeBox}>
          <Text style={styles.codeText}>{data.api_key}</Text>
        </View>
        <Pressable
          style={[styles.btnPrimary, { marginTop: spacing.sm }]}
          onPress={copy}
        >
          <Text style={styles.btnPrimaryText}>
            {copied ? "✓ Copied" : "Copy API key"}
          </Text>
        </Pressable>
      </View>
      <Pressable style={styles.btnGhost} onPress={onClose}>
        <Text style={styles.btnGhostText}>I've saved it</Text>
      </Pressable>
    </Modal>
  );
}

const styles = StyleSheet.create({
  add: {
    backgroundColor: colors.accent,
    paddingHorizontal: 12,
    paddingVertical: 6,
    borderRadius: 6,
  },
  addText: { color: "#1a1305", fontSize: 13, fontWeight: "700" },

  agentId: { fontFamily: serifFamily, fontSize: 16, color: colors.paper },
  meta:    { color: colors.paperMute, fontSize: 12, marginTop: 2 },

  revokeBtn: {
    backgroundColor: colors.badSoft,
    paddingHorizontal: 12, paddingVertical: 6,
    borderRadius: 6,
  },
  revokeText: { color: colors.bad, fontSize: 12, fontWeight: "600" },

  label: { color: colors.paperMute, fontSize: 11, textTransform: "uppercase",
            letterSpacing: 1.1, marginBottom: 6 },
  input: {
    backgroundColor: colors.cardalt,
    borderRadius: radius.sm,
    paddingHorizontal: spacing.md, paddingVertical: 10,
    color: colors.paper,
    borderWidth: 1, borderColor: colors.border2,
    fontSize: 13,
  },
  codeBox: {
    backgroundColor: "#07060a",
    borderRadius: radius.sm,
    padding: spacing.md,
    borderWidth: 1, borderColor: colors.border2,
  },
  codeText: {
    fontFamily: monoFamily,
    fontSize: 12,
    color: colors.accent2,
  },
  warnBox: {
    backgroundColor: colors.warnSoft,
    borderRadius: radius.sm,
    padding: spacing.md,
    borderWidth: 1, borderColor: "rgba(214,168,81,0.25)",
  },
  warnText: { color: "#e6c884", fontSize: 12.5 },

  btnPrimary: {
    paddingVertical: 12, borderRadius: radius.sm, alignItems: "center",
    backgroundColor: colors.accent,
  },
  btnPrimaryText: { color: "#1a1305", fontSize: 14, fontWeight: "700" },
  btnGhost: {
    paddingVertical: 12, borderRadius: radius.sm, alignItems: "center",
    backgroundColor: colors.cardalt,
  },
  btnGhostText: { color: colors.paper, fontSize: 14 },
});
