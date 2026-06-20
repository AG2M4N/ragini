import { NavigationContainer, Theme } from "@react-navigation/native";
import { createNativeStackNavigator } from "@react-navigation/native-stack";
import { createBottomTabNavigator } from "@react-navigation/bottom-tabs";
import { Text } from "react-native";

import Account      from "@/screens/Account";
import Dashboard    from "@/screens/Dashboard";
import Records      from "@/screens/Records";
import RecordDetail from "@/screens/RecordDetail";
import Reports      from "@/screens/Reports";
import OwnerUsers     from "@/screens/owner/OwnerUsers";
import OwnerAgentKeys from "@/screens/owner/OwnerAgentKeys";
import OwnerAgents    from "@/screens/owner/OwnerAgents";
import OwnerAudit     from "@/screens/owner/OwnerAudit";
import OwnerBackups   from "@/screens/owner/OwnerBackups";
import OwnerConfig    from "@/screens/owner/OwnerConfig";
import { colors } from "@/theme";

import type { RootStackParamList, TabParamList } from "./types";

const Stack = createNativeStackNavigator<RootStackParamList>();
const Tab   = createBottomTabNavigator<TabParamList>();

// Dark theme so React Navigation header / safe-area backgrounds match
const navTheme: Theme = {
  dark: true,
  colors: {
    primary:    colors.accent,
    background: colors.bg,
    card:       colors.card,
    text:       colors.paper,
    border:     colors.border,
    notification: colors.accent,
  },
};

function MainTabs() {
  return (
    <Tab.Navigator
      screenOptions={{
        headerShown: false,
        tabBarStyle: {
          backgroundColor: colors.card,
          borderTopColor: colors.border,
          height: 60,
          paddingBottom: 6,
          paddingTop: 6,
        },
        tabBarActiveTintColor: colors.accent,
        tabBarInactiveTintColor: colors.paperMute,
        tabBarLabelStyle: {
          fontSize: 11, fontWeight: "600",
          letterSpacing: 0.3,
        },
      }}
    >
      <Tab.Screen
        name="DashboardTab"
        component={Dashboard}
        options={{ title: "Home",   tabBarIcon: (p) => <TabIcon glyph="◐" {...p} /> }}
      />
      <Tab.Screen
        name="RecordsTab"
        component={Records}
        options={{ title: "Records", tabBarIcon: (p) => <TabIcon glyph="≣" {...p} /> }}
      />
      <Tab.Screen
        name="ReportsTab"
        component={Reports}
        options={{ title: "Reports", tabBarIcon: (p) => <TabIcon glyph="▤" {...p} /> }}
      />
      <Tab.Screen
        name="AccountTab"
        component={Account}
        options={{ title: "Account", tabBarIcon: (p) => <TabIcon glyph="◯" {...p} /> }}
      />
    </Tab.Navigator>
  );
}

function TabIcon({ glyph, color }: { glyph: string; color: string; focused: boolean; size: number }) {
  return <Text style={{ color, fontSize: 20 }}>{glyph}</Text>;
}

export default function AppNav() {
  return (
    <NavigationContainer theme={navTheme}>
      <Stack.Navigator
        screenOptions={{
          headerStyle: { backgroundColor: colors.bg },
          headerTitleStyle: { color: colors.text },
          headerTintColor: colors.accent,
          contentStyle: { backgroundColor: colors.bg },
        }}
      >
        <Stack.Screen
          name="Main"
          component={MainTabs}
          options={{ headerShown: false }}
        />
        <Stack.Screen
          name="RecordDetail"
          component={RecordDetail}
          options={{ title: "Record" }}
        />
        <Stack.Screen
          name="OwnerUsers"
          component={OwnerUsers}
          options={{ title: "Users" }}
        />
        <Stack.Screen
          name="OwnerAgentKeys"
          component={OwnerAgentKeys}
          options={{ title: "Agent keys" }}
        />
        <Stack.Screen
          name="OwnerAgents"
          component={OwnerAgents}
          options={{ title: "Agents" }}
        />
        <Stack.Screen
          name="OwnerAudit"
          component={OwnerAudit}
          options={{ title: "Audit log" }}
        />
        <Stack.Screen
          name="OwnerBackups"
          component={OwnerBackups}
          options={{ title: "Backups" }}
        />
        <Stack.Screen
          name="OwnerConfig"
          component={OwnerConfig}
          options={{ title: "Config" }}
        />
      </Stack.Navigator>
    </NavigationContainer>
  );
}
