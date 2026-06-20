import { useEffect, useState } from "react";
import { NavLink, Outlet, useLocation, useNavigate } from "react-router-dom";
import { useQuery } from "@tanstack/react-query";

import { statsClient } from "@/auth/api";
import { useAuth } from "@/auth/useAuth";
import Badge from "@/components/Badge";

type NavItem = {
  to: string;
  label: string;
  icon: JSX.Element;
  /** Count badge to show on the right side */
  count?: number;
  /** Highlights count in saffron when there's something to act on */
  alert?: boolean;
};

// Icons matching the design's quiet line-set
const Icon = {
  Home: () => (
    <svg viewBox="0 0 16 16" fill="none" stroke="currentColor" strokeWidth="1.4" className="w-4 h-4">
      <path d="M2 7l6-5 6 5v6a1 1 0 01-1 1h-3v-4H6v4H3a1 1 0 01-1-1V7z" />
    </svg>
  ),
  Files: () => (
    <svg viewBox="0 0 16 16" fill="none" stroke="currentColor" strokeWidth="1.4" className="w-4 h-4">
      <rect x="3" y="2" width="10" height="12" rx="1.2" />
      <path d="M5.5 6h5M5.5 8.5h5M5.5 11h3" />
    </svg>
  ),
  Inbox: () => (
    <svg viewBox="0 0 16 16" fill="none" stroke="currentColor" strokeWidth="1.4" className="w-4 h-4">
      <path d="M2 9l2-6h8l2 6v4a1 1 0 01-1 1H3a1 1 0 01-1-1V9z" />
      <path d="M2 9h3l1 2h4l1-2h3" />
    </svg>
  ),
  Users: () => (
    <svg viewBox="0 0 16 16" fill="none" stroke="currentColor" strokeWidth="1.4" className="w-4 h-4">
      <circle cx="6" cy="6" r="2.4" />
      <path d="M2 14c.4-2.5 2.1-4 4-4s3.6 1.5 4 4" />
      <circle cx="11.5" cy="6.5" r="1.8" />
      <path d="M10 10.5c2.5 0 4 1.5 4.5 3.5" />
    </svg>
  ),
  Key: () => (
    <svg viewBox="0 0 16 16" fill="none" stroke="currentColor" strokeWidth="1.4" className="w-4 h-4">
      <circle cx="5.5" cy="10.5" r="3" />
      <path d="M7.5 8.5l5-5M11 4l1.5 1.5M9.5 5.5L11 7" />
    </svg>
  ),
  Audit: () => (
    <svg viewBox="0 0 16 16" fill="none" stroke="currentColor" strokeWidth="1.4" className="w-4 h-4">
      <path d="M3 2h7l3 3v9a1 1 0 01-1 1H3a1 1 0 01-1-1V3a1 1 0 011-1z" />
      <path d="M5 7h6M5 9.5h6M5 12h4" />
    </svg>
  ),
  Backup: () => (
    <svg viewBox="0 0 16 16" fill="none" stroke="currentColor" strokeWidth="1.4" className="w-4 h-4">
      <ellipse cx="8" cy="4" rx="5.5" ry="2" />
      <path d="M2.5 4v4c0 1.1 2.5 2 5.5 2s5.5-.9 5.5-2V4M2.5 8v4c0 1.1 2.5 2 5.5 2s5.5-.9 5.5-2V8" />
    </svg>
  ),
  Cog: () => (
    <svg viewBox="0 0 16 16" fill="none" stroke="currentColor" strokeWidth="1.4" className="w-4 h-4">
      <circle cx="8" cy="8" r="2" />
      <path d="M8 1.5v2M8 12.5v2M3.4 3.4l1.4 1.4M11.2 11.2l1.4 1.4M1.5 8h2M12.5 8h2M3.4 12.6l1.4-1.4M11.2 4.8l1.4-1.4" />
    </svg>
  ),
  Agents: () => (
    <svg viewBox="0 0 16 16" fill="none" stroke="currentColor" strokeWidth="1.4" className="w-4 h-4">
      <rect x="2" y="3" width="12" height="8" rx="1" />
      <path d="M6 14h4M8 11v3M5 7l1.5 1.5L9 5" />
    </svg>
  ),
  Out: () => (
    <svg viewBox="0 0 16 16" fill="none" stroke="currentColor" strokeWidth="1.4" className="w-4 h-4">
      <path d="M6 2H3a1 1 0 00-1 1v10a1 1 0 001 1h3" />
      <path d="M10 11l3-3-3-3M5 8h8" />
    </svg>
  ),
  Menu: () => (
    <svg viewBox="0 0 20 20" fill="none" stroke="currentColor" strokeWidth="1.6" className="w-5 h-5">
      <path d="M3 5h14M3 10h14M3 15h14" strokeLinecap="round" />
    </svg>
  ),
  Close: () => (
    <svg viewBox="0 0 20 20" fill="none" stroke="currentColor" strokeWidth="1.6" className="w-5 h-5">
      <path d="M5 5l10 10M15 5L5 15" strokeLinecap="round" />
    </svg>
  ),
};

function BrandMark({ size = 32 }: { size?: number }) {
  return (
    <div
      className="grid place-items-center rounded-md font-serif italic shrink-0"
      style={{
        width: size, height: size,
        background: "linear-gradient(160deg, #2a221a, #16120c)",
        border: "1px solid rgba(245, 238, 220, 0.12)",
        color: "#e6a648",
        fontSize: size * 0.56,
        fontWeight: 500,
      }}
    >
      रा
    </div>
  );
}

export default function AppShell() {
  const auth = useAuth();
  const nav = useNavigate();
  const loc = useLocation();
  const isOwner = auth.hasRole("owner");
  const [drawerOpen, setDrawerOpen] = useState(false);

  // Close the mobile drawer whenever the route changes.
  useEffect(() => { setDrawerOpen(false); }, [loc.pathname, loc.search]);

  // Lock body scroll while the drawer is open on mobile.
  useEffect(() => {
    document.body.style.overflow = drawerOpen ? "hidden" : "";
    return () => { document.body.style.overflow = ""; };
  }, [drawerOpen]);

  // Pull stats so Records / Reports nav items can show counts
  const statsQ = useQuery({
    queryKey: ["stats"],
    queryFn:  () => statsClient.get(),
    refetchInterval: 30_000,
  });
  const s = statsQ.data;

  const pendingReview = (s?.reports_pending ?? 0) + (s?.reports_mismatch ?? 0) + (s?.reports_stuck ?? 0);

  const main: NavItem[] = [
    { to: "/",        label: "Dashboard", icon: <Icon.Home /> },
    { to: "/records", label: "Records",   icon: <Icon.Files />,
      count: s?.total_records },
    { to: "/reports", label: "Reports",   icon: <Icon.Inbox />,
      count: pendingReview, alert: pendingReview > 0 },
  ];
  const owner: NavItem[] = [
    { to: "/users",      label: "Users",      icon: <Icon.Users /> },
    { to: "/agent-keys", label: "Agent Keys", icon: <Icon.Key /> },
    { to: "/agents",     label: "Agents",     icon: <Icon.Agents /> },
    { to: "/audit",      label: "Audit Log",  icon: <Icon.Audit /> },
    { to: "/backups",    label: "Backups",    icon: <Icon.Backup /> },
    { to: "/config",     label: "Config",     icon: <Icon.Cog /> },
  ];

  async function onLogout() {
    await auth.logout();
    nav("/login", { replace: true });
  }

  return (
    <div className="min-h-screen lg:grid lg:grid-cols-[248px_1fr]">
      {/* Mobile top bar */}
      <header className="lg:hidden sticky top-0 z-30 flex items-center gap-3 h-14 px-4
                          bg-card border-b border-line">
        <button
          className="nav-icon-btn"
          aria-label="Open menu"
          onClick={() => setDrawerOpen(true)}
        >
          <Icon.Menu />
        </button>
        <BrandMark size={28} />
        <div className="font-serif text-[15px] tracking-tight">Ragini Diagnostic</div>
        {pendingReview > 0 && (
          <span className="ml-auto"><Badge tone="accent" dot>{pendingReview}</Badge></span>
        )}
      </header>

      {/* Backdrop (mobile only, when drawer open) */}
      {drawerOpen && (
        <div
          className="fixed inset-0 z-40 bg-black/55 lg:hidden"
          onClick={() => setDrawerOpen(false)}
        />
      )}

      {/* Sidebar — static on desktop, slide-in drawer on mobile */}
      <aside
        className={`bg-card border-r border-line flex flex-col gap-1.5 p-[18px_14px]
                    w-[270px] max-w-[85vw] z-50 fixed inset-y-0 left-0
                    overflow-y-auto transition-transform duration-200 ease-out
                    ${drawerOpen ? "translate-x-0" : "-translate-x-full"}
                    lg:static lg:w-auto lg:max-w-none lg:translate-x-0 lg:z-auto`}
      >
        {/* Brand + close (close only on mobile) */}
        <div className="flex items-center gap-2.5 px-2 pt-1 pb-[18px]">
          <BrandMark />
          <div className="flex flex-col" style={{ gap: 0 }}>
            <div className="font-serif text-[15px] tracking-tight whitespace-nowrap">
              Ragini Diagnostic
            </div>
            <div className="text-[10.5px] text-paper-mute uppercase tracking-[0.08em]">
              Varanasi
            </div>
          </div>
          <button
            className="nav-icon-btn ml-auto lg:hidden"
            aria-label="Close menu"
            onClick={() => setDrawerOpen(false)}
          >
            <Icon.Close />
          </button>
        </div>

        {/* Who */}
        <div className="rounded-md border border-line bg-cardalt p-2.5 mb-2.5">
          <div className="flex flex-col gap-1">
            <div className="text-[13px] font-medium truncate">
              {auth.user?.full_name || auth.user?.username}
            </div>
            <div className="flex items-center justify-between gap-2">
              <div className="text-[11px] text-paper-mute">@{auth.user?.username}</div>
              {auth.user?.role && (
                <Badge tone={auth.user.role === "owner" ? "accent" : "neutral"}>
                  {auth.user.role}
                </Badge>
              )}
            </div>
          </div>
        </div>

        <NavSection label="Main" items={main} />
        {isOwner && <NavSection label="Owner" items={owner} />}

        <div className="flex-1 min-h-[12px]" />

        <button onClick={onLogout} className="nav-item text-left">
          <Icon.Out />
          <span>Sign out</span>
        </button>
      </aside>

      <main className="overflow-auto bg-bg min-w-0">
        <Outlet />
      </main>
    </div>
  );
}

function NavSection({ label, items }: { label: string; items: NavItem[] }) {
  return (
    <>
      <div className="px-2.5 pt-3.5 pb-1.5 text-[10.5px] text-paper-mute uppercase tracking-[0.1em]">
        {label}
      </div>
      {items.map((n) => (
        <NavLink
          key={n.to}
          to={n.to}
          end={n.to === "/"}
          className={({ isActive }) =>
            `nav-item ${isActive ? "nav-item--active" : ""} ${n.alert ? "nav-item--alert" : ""}`
          }
        >
          {n.icon}
          <span className="flex-1">{n.label}</span>
          {n.count !== undefined && (
            <span className="nav-count">
              {n.count.toLocaleString("en-IN")}
            </span>
          )}
        </NavLink>
      ))}
    </>
  );
}
