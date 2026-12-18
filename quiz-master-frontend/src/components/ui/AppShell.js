import React, { useEffect, useRef, useState } from "react";
import { Link, NavLink, Outlet, useLocation } from "react-router-dom";
import AvatarMenu from "./AvatarMenu";
import cx from "./cx";
import useSession from "../../lib/useSession";
import { isPlatformAdmin, updateSession } from "../../lib/session";
import accountServices from "../../services/accountServices";

const ADMIN_NAV = [
  { to: "/adminProfile", label: "Profile" },
  { to: "/adminCategories", label: "Categories" },
  { to: "/adminAddCategory", label: "Add category" },
  { to: "/adminQuizzes", label: "Quizzes" },
  { to: "/adminAddQuiz", label: "Add quiz" },
  { to: "/adminallResult", label: "All results" },
];
const MEMBER_NAV = [
  { to: "/profile", label: "Profile" },
  { to: "/quizzes", label: "All quizzes" },
  { to: "/quizResults", label: "Report card" },
  { to: "/explore", label: "Explore" },
];

/** Menu entries for the current person. Phase 3 role screens (3d-2) add their own entries here. */
export const navFor = (user) => (isPlatformAdmin(user) ? ADMIN_NAV : MEMBER_NAV);

const linkClass = ({ isActive }) =>
  cx(
    "block rounded-qm px-qm-3 py-qm-2 text-sm font-semibold no-underline",
    isActive ? "bg-indigo-100 text-qm-primary" : "text-qm-text hover:bg-slate-100"
  );

/**
 * Logged-in layout: top bar with the avatar menu, role-aware sidebar (drawer under 768px).
 * `ownSidebar` is for existing pages that still draw their own sidebar (removed when they are restyled in 3d-2).
 * `forced` hides the menu (first-login password change). Renders children, or the matched child route.
 */
const AppShell = ({ children, ownSidebar = false, forced = false }) => {
  const { user, mustChangePassword } = useSession();
  const [drawer, setDrawer] = useState(false);
  const location = useLocation();
  const refreshed = useRef(false);
  const showNav = !ownSidebar && !forced && !mustChangePassword;

  useEffect(() => setDrawer(false), [location.pathname]);

  useEffect(() => {
    if (refreshed.current) return;
    refreshed.current = true;
    accountServices
      .fetchMe()
      .then((me) => updateSession({ user: me.user, memberships: me.memberships, activeOrganisationId: me.activeOrganisationId, mustChangePassword: me.mustChangePassword }))
      .catch(() => {}); // stay with the stored session if the refresh fails; the backend enforces access anyway
  }, []);

  useEffect(() => {
    if (!drawer) return undefined;
    const onKey = (e) => e.key === "Escape" && setDrawer(false);
    document.addEventListener("keydown", onKey);
    return () => document.removeEventListener("keydown", onKey);
  }, [drawer]);

  const nav = (
    <nav aria-label="Main" className="space-y-1 p-qm-3">
      {navFor(user).map((item) => (
        <NavLink key={item.to} to={item.to} className={linkClass}>{item.label}</NavLink>
      ))}
    </nav>
  );

  return (
    <div className="min-h-screen bg-qm-bg">
      <a href="#qm-main" className="qm-skip-link">Skip to content</a>
      <header className="sticky top-0 z-30 flex items-center justify-between border-b border-qm-border bg-qm-surface px-qm-4 py-qm-2">
        <div className="flex items-center gap-qm-3">
          {showNav && (
            <button
              type="button"
              className="rounded-qm p-2 hover:bg-slate-100 md:hidden"
              aria-label="Open menu"
              aria-expanded={drawer}
              aria-controls="qm-drawer"
              onClick={() => setDrawer(true)}
            >
              <span aria-hidden="true" className="block h-0.5 w-5 bg-qm-text shadow-[0_6px_0_var(--qm-text),0_-6px_0_var(--qm-text)]" />
            </button>
          )}
          <Link to="/" className="font-heading text-lg font-bold text-qm-primary no-underline">Quiz Master</Link>
        </div>
        <AvatarMenu />
      </header>
      <div className="flex">
        {showNav && <aside className="hidden w-56 shrink-0 border-r border-qm-border bg-qm-surface md:block">{nav}</aside>}
        {showNav && drawer && (
          <div className="fixed inset-0 z-40 md:hidden">
            <button type="button" aria-label="Close menu" className="absolute inset-0 bg-slate-900/50" onClick={() => setDrawer(false)} />
            <aside id="qm-drawer" className="absolute left-0 top-0 h-full w-64 bg-qm-surface shadow-qm-md">
              <div className="flex justify-end p-qm-2">
                <button type="button" className="rounded-qm px-3 py-1 text-sm font-semibold hover:bg-slate-100" onClick={() => setDrawer(false)}>Close</button>
              </div>
              {nav}
            </aside>
          </div>
        )}
        <main id="qm-main" className={cx("min-w-0 flex-1", !ownSidebar && "p-qm-4 md:p-qm-6")}>
          {children || <Outlet />}
        </main>
      </div>
    </div>
  );
};
export default AppShell;
