// Navigation types — used across screens for type-safe nav.

import type { NavigatorScreenParams } from "@react-navigation/native";

export type TabParamList = {
  DashboardTab: undefined;
  RecordsTab:   undefined;
  ReportsTab:   undefined;
  AccountTab:   undefined;
};

export type RootStackParamList = {
  Main:         NavigatorScreenParams<TabParamList>;
  RecordDetail: { id: number };

  // Owner-only screens, pushed from the hamburger menu
  OwnerUsers:     undefined;
  OwnerAgentKeys: undefined;
  OwnerAgents:    undefined;
  OwnerAudit:     undefined;
  OwnerBackups:   undefined;
  OwnerConfig:    undefined;
};

declare global {
  // eslint-disable-next-line @typescript-eslint/no-namespace
  namespace ReactNavigation {
    interface RootParamList extends RootStackParamList {}
  }
}
