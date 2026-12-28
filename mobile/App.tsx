import { useEffect, useState } from "react";
import { ActivityIndicator, StyleSheet, View } from "react-native";
import { SafeAreaProvider } from "react-native-safe-area-context";
import { StatusBar } from "expo-status-bar";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";

import { authStore } from "@/auth/store";
import { useAuth } from "@/auth/useAuth";
import AppNav from "@/navigation/AppNav";
import Login from "@/screens/Login";
import TailnetGate from "@/tailnet/TailnetGate";
import { colors } from "@/theme";

const queryClient = new QueryClient({
  defaultOptions: {
    queries: { retry: 1, refetchOnWindowFocus: false, staleTime: 30_000 },
  },
});

export default function App() {
  const [loaded, setLoaded] = useState(false);

  useEffect(() => {
    authStore.load().finally(() => setLoaded(true));
  }, []);

  if (!loaded) {
    return (
      <View style={[styles.center, { backgroundColor: colors.bg }]}>
        <ActivityIndicator color={colors.accent} />
      </View>
    );
  }

  return (
    <SafeAreaProvider>
      <QueryClientProvider client={queryClient}>
        <StatusBar style="light" />
        <TailnetGate>
          <Gate />
        </TailnetGate>
      </QueryClientProvider>
    </SafeAreaProvider>
  );
}

function Gate() {
  const auth = useAuth();
  if (!auth.isAuthed) return <Login />;
  return <AppNav />;
}

const styles = StyleSheet.create({
  center: { flex: 1, alignItems: "center", justifyContent: "center" },
});
