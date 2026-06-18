import { useState } from "react";
import { Pressable, StyleSheet, Text, TextInput, View } from "react-native";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { usersClient } from "@/auth/api";
import Badge from "@/components/Badge";
import Card from "@/components/Card";
import Modal from "@/components/Modal";
import PasswordInput from "@/components/PasswordInput";
import Screen from "@/components/Screen";
import { colors, radius, serifFamily, spacing, text } from "@/theme";

export default function OwnerUsers() {
  const qc = useQueryClient();
  const usersQ = useQuery({
    queryKey: ["users"],
    queryFn:  () => usersClient.list(),
  });

  const [showNew, setShowNew] = useState(false);

  return (
    <Screen
      title="Users"
      crumb={usersQ.data ? `${usersQ.data.length} accounts` : "Loading"}
      refreshing={usersQ.isFetching}
      onRefresh={() => usersQ.refetch()}
      rightAccessory={
        <Pressable
          style={({ pressed }) => [styles.add, pressed && { opacity: 0.85 }]}
          onPress={() => setShowNew(true)}
        >
          <Text style={styles.addText}>+ New</Text>
        </Pressable>
      }
    >
      {usersQ.isLoading && <Text style={text.dim}>Loading…</Text>}

      {usersQ.data?.map((u: import("@ragini/shared").User & { active?: number }) => (
        <Card key={u.id}>
          <View style={{ flexDirection: "row", alignItems: "center" }}>
            <View style={{ flex: 1 }}>
              <Text style={styles.name}>{u.full_name || u.username}</Text>
              <Text style={styles.meta}>@{u.username}</Text>
            </View>
            <View style={{ alignItems: "flex-end", gap: 4 }}>
              <Badge tone={u.role === "owner" ? "accent" : "neutral"}>{u.role}</Badge>
              {(u as { active?: number }).active === 0 && (
                <Badge tone="bad">inactive</Badge>
              )}
            </View>
          </View>
          {u.last_login_at && (
            <Text style={[styles.meta, { marginTop: spacing.sm }]}>
              Last login: {u.last_login_at}
            </Text>
          )}
        </Card>
      ))}

      {showNew && (
        <NewUserModal
          onClose={() => setShowNew(false)}
          onCreated={() => {
            setShowNew(false);
            qc.invalidateQueries({ queryKey: ["users"] });
          }}
        />
      )}
    </Screen>
  );
}

function NewUserModal({ onClose, onCreated }: { onClose: () => void; onCreated: () => void }) {
  const [u, setU] = useState("");
  const [n, setN] = useState("");
  const [p, setP] = useState("");
  const [role, setRole] = useState<"owner" | "staff">("staff");

  const create = useMutation({
    mutationFn: () => usersClient.create({ username: u, password: p, role, full_name: n || undefined }),
    onSuccess:  () => onCreated(),
  });

  return (
    <Modal visible onClose={onClose} title="New user">
      <Field label="Username">
        <TextInput style={styles.input} value={u} onChangeText={setU}
                    autoCapitalize="none" autoCorrect={false} />
      </Field>
      <Field label="Full name">
        <TextInput style={styles.input} value={n} onChangeText={setN} />
      </Field>
      <Field label="Password (min 8 chars)">
        <PasswordInput inputStyle={styles.input} value={p} onChangeText={setP} />
      </Field>
      <Field label="Role">
        <View style={{ flexDirection: "row", gap: spacing.sm }}>
          <RolePill on={role === "staff"} onPress={() => setRole("staff")}>Staff</RolePill>
          <RolePill on={role === "owner"} onPress={() => setRole("owner")}>Owner</RolePill>
        </View>
      </Field>
      {create.isError && (
        <Text style={styles.error}>{(create.error as Error).message}</Text>
      )}
      <View style={{ flexDirection: "row", gap: spacing.sm }}>
        <Pressable
          style={({ pressed }) => [styles.btnGhost, { flex: 1 }, pressed && { opacity: 0.7 }]}
          onPress={onClose}
        >
          <Text style={styles.btnGhostText}>Cancel</Text>
        </Pressable>
        <Pressable
          style={({ pressed }) => [
            styles.btnPrimary, { flex: 1 },
            (!u || p.length < 8 || create.isPending) && { opacity: 0.5 },
            pressed && { opacity: 0.85 },
          ]}
          disabled={!u || p.length < 8 || create.isPending}
          onPress={() => create.mutate()}
        >
          <Text style={styles.btnPrimaryText}>
            {create.isPending ? "Creating…" : "Create"}
          </Text>
        </Pressable>
      </View>
    </Modal>
  );
}

function Field({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <View>
      <Text style={styles.label}>{label}</Text>
      {children}
    </View>
  );
}

function RolePill({ on, onPress, children }: { on: boolean; onPress: () => void; children: string }) {
  return (
    <Pressable
      onPress={onPress}
      style={[styles.pill, on && styles.pillOn]}
    >
      <Text style={[styles.pillText, on && styles.pillTextOn]}>{children}</Text>
    </Pressable>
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

  name: { fontFamily: serifFamily, fontSize: 17, color: colors.paper },
  meta: { color: colors.paperMute, fontSize: 12, marginTop: 2 },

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

  pill: {
    flex: 1,
    paddingVertical: 10,
    backgroundColor: colors.cardalt,
    borderRadius: radius.sm,
    alignItems: "center",
    borderWidth: 1, borderColor: colors.border2,
  },
  pillOn: { backgroundColor: colors.accentSoft, borderColor: "transparent" },
  pillText: { color: colors.paper2, fontSize: 13 },
  pillTextOn: { color: colors.accent2, fontWeight: "600" },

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

  error: { color: colors.bad, fontSize: 12 },
});
