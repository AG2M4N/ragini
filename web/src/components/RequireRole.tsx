import type { ReactNode } from "react";
import type { UserRole } from "@ragini/shared";

import { useAuth } from "@/auth/useAuth";

export default function RequireRole({
  roles, children,
}: { roles: UserRole[]; children: ReactNode }) {
  const auth = useAuth();
  if (!auth.user) return null;
  if (!roles.includes(auth.user.role)) {
    return (
      <div className="p-8 max-w-md mx-auto text-center">
        <div className="card">
          <h2 className="text-lg font-bold text-warning">Restricted</h2>
          <p className="text-dim text-sm mt-2">
            This page is only available to {roles.join(" / ")} accounts.
          </p>
        </div>
      </div>
    );
  }
  return <>{children}</>;
}
