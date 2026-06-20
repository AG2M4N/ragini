import { BrowserRouter, Navigate, Route, Routes } from "react-router-dom";

import AppShell from "@/components/AppShell";
import RequireAuth from "@/components/RequireAuth";
import RequireRole from "@/components/RequireRole";

import AgentKeys    from "@/pages/AgentKeys";
import Agents       from "@/pages/Agents";
import Audit        from "@/pages/Audit";
import Backups      from "@/pages/Backups";
import Config       from "@/pages/Config";
import Dashboard    from "@/pages/Dashboard";
import Login        from "@/pages/Login";
import Records      from "@/pages/Records";
import RecordDetail from "@/pages/RecordDetail";
import Reports      from "@/pages/Reports";
import Users        from "@/pages/Users";

const ownerOnly = (page: React.ReactNode) => (
  <RequireRole roles={["owner"]}>{page}</RequireRole>
);

export default function App() {
  return (
    <BrowserRouter>
      <Routes>
        <Route path="/login" element={<Login />} />

        <Route
          element={
            <RequireAuth>
              <AppShell />
            </RequireAuth>
          }
        >
          <Route index               element={<Dashboard />} />
          <Route path="records"      element={<Records />} />
          <Route path="records/:id"  element={<RecordDetail />} />
          <Route path="reports"      element={<Reports />} />

          <Route path="users"        element={ownerOnly(<Users />)} />
          <Route path="agent-keys"   element={ownerOnly(<AgentKeys />)} />
          <Route path="agents"       element={ownerOnly(<Agents />)} />
          <Route path="audit"        element={ownerOnly(<Audit />)} />
          <Route path="config"       element={ownerOnly(<Config />)} />
          <Route path="backups"      element={ownerOnly(<Backups />)} />
        </Route>

        <Route path="*" element={<Navigate to="/" replace />} />
      </Routes>
    </BrowserRouter>
  );
}
