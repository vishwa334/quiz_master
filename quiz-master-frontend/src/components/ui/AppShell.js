import React, { useEffect, useRef, useState } from "react";
import { Link, NavLink, Outlet, useLocation } from "react-router-dom";
import AvatarMenu from "./AvatarMenu";
import cx from "./cx";
import useSession from "../../lib/useSession";
import { updateSession } from "../../lib/session";
import accountServices from "../../services/accountServices";
import VerifyEmailBanner from "../account/VerifyEmailBanner";

const QUIZ_NAV = [
  { to: "/quizzes", label: "All quizzes" },
  { to: "/quizResults", label: "Report card" },
];
const STAFF_QUIZ_NAV = [
  { to: "/manage/quizzes", label: "Manage quizzes" },
  { to: "/manage/questions", label: "Question bank" },
];
const MY_EXAMS = { to: "/my-exams", label: "My exams" };
const MY_CERTIFICATES = { to: "/my-certificates", label: "My certificates" };
const GRADE_SCALE = { to: "/settings/grade-scale", label: "Grade scale" };
const MY_PURCHASES = { to: "/my-purchases", label: "My purchases" };
const LEARNING = { to: "/learning", label: "Learning" };
const STUDIO = { to: "/studio/learning", label: "Learning studio" };
const ANALYTICS = { to: "/analytics", label: "Charts" };
const REPORTS = { to: "/reports", label: "Reports" };
const MY_EXPORTS = { to: "/exports", label: "My exports" };
const REPORTING = [ANALYTICS, REPORTS, MY_EXPORTS];
const NAV = {
  PLATFORM_ADMIN: [
    { to: "/admin/dashboard", label: "Dashboard" },
    ...REPORTING,
    { to: "/admin/colleges", label: "Colleges" },
    { to: "/admin/applications", label: "Applications" },
    { to: "/admin/creators", label: "Creators" },
    { to: "/admin/users", label: "Users" },
    { to: "/admin/departments", label: "Departments" },
    { to: "/admin/teachers", label: "Teachers" },
    { to: "/admin/students", label: "Students" },
    { to: "/admin/platform-settings", label: "Platform settings" },
    { to: "/admin/audit-log", label: "Audit log" },
    { to: "/admin/emails", label: "Email log" },
    { to: "/admin/email-settings", label: "Email settings" },
    { to: "/admin/email-templates", label: "Email templates" },
    { to: "/admin/notification-settings", label: "Notification settings" },
    { to: "/admin/contact-messages", label: "Contact messages" },
    { to: "/admin/dev-mailbox", label: "Dev mailbox" },
    { to: "/admin/website", label: "Website content" },
    { to: "/adminCategories", label: "Categories" },
    { to: "/manage/categories", label: "Subjects tree" },
    { to: "/adminQuizzes", label: "Quizzes" },
    ...STAFF_QUIZ_NAV,
    { to: "/admin/all-quizzes", label: "All quizzes (read-only)" },
    { to: "/admin/featured-quizzes", label: "Featured quizzes" },
    { to: "/admin/payments", label: "Payments" },
    { to: "/admin/refunds", label: "Refunds" },
    { to: "/admin/commission", label: "Commission" },
    { to: "/admin/finance", label: "Finance summary" },
    { to: "/admin/settlements", label: "Settlements" },
    { to: "/admin/learning/review", label: "Learning review" },
    { to: "/admin/learning", label: "All learning", end: true },
    { to: "/admin/learning/settings", label: "Learning settings" },
    STUDIO,
    LEARNING,
    { to: "/adminallResult", label: "All results" },
    GRADE_SCALE,
    { to: "/adminProfile", label: "Profile" },
  ],
  COLLEGE_ADMIN: [
    { to: "/college/dashboard", label: "Dashboard" },
    ...REPORTING,
    { to: "/college/profile", label: "College profile" },
    { to: "/college/departments", label: "Departments" },
    { to: "/college/members", label: "Members" },
    { to: "/college/imports", label: "Imports" },
    { to: "/college/emails", label: "Emails" },
    { to: "/college/audit-log", label: "Audit log" },
    GRADE_SCALE,
    ...STAFF_QUIZ_NAV,
    ...QUIZ_NAV,
    STUDIO,
    LEARNING,
    MY_PURCHASES,
    { to: "/profile", label: "My profile" },
  ],
  TEACHER: [
    { to: "/teacher/students", label: "My students" },
    { to: "/teacher/departments", label: "My departments" },
    ...REPORTING,
    ...STAFF_QUIZ_NAV,
    ...QUIZ_NAV,
    STUDIO,
    LEARNING,
    MY_PURCHASES,
    { to: "/profile", label: "My profile" },
  ],
  STUDENT: [
    { to: "/student/dashboard", label: "My college" },
    ...REPORTING,
    MY_EXAMS,
    ...QUIZ_NAV,
    MY_CERTIFICATES,
    LEARNING,
    MY_PURCHASES,
    { to: "/explore", label: "Explore" },
    { to: "/profile", label: "My profile" },
  ],
  CREATOR: [
    { to: "/creator/dashboard", label: "Dashboard" },
    ...REPORTING,
    { to: "/creator/profile", label: "Creator profile" },
    { to: "/creator/link", label: "Public link" },
    { to: "/creator/earnings", label: "Earnings" },
    GRADE_SCALE,
    ...STAFF_QUIZ_NAV,
    STUDIO,
    LEARNING,
    MY_PURCHASES,
    { to: "/profile", label: "My account" },
  ],
  OTHER: [
    { to: "/profile", label: "My profile" },
    ...REPORTING,
    MY_EXAMS,
    ...QUIZ_NAV,
    MY_CERTIFICATES,
    LEARNING,
    MY_PURCHASES,
    { to: "/explore", label: "Explore" },
  ],
};

/** Menu entries for the current role key (PLATFORM_ADMIN, COLLEGE_ADMIN, TEACHER, STUDENT; anyone else gets the basic menu). */
export const navFor = (roleKey) => NAV[roleKey] || NAV.OTHER;

const linkClass = ({ isActive }) =>
  cx(
    "block rounded-qm px-qm-3 py-qm-2 text-sm font-semibold no-underline",
    isActive ? "bg-indigo-100 text-qm-primary" : "text-qm-text hover:bg-slate-100"
  );

/**
 * Logged-in layout: top bar with the avatar menu, role-aware sidebar (drawer under 768px).
 * `forced` hides the menu (first-login password change). Renders children, or the matched child route.
 */
const AppShell = ({ children, forced = false }) => {
  const { roleKey, mustChangePassword, emailVerified } = useSession();
  const [drawer, setDrawer] = useState(false);
  const location = useLocation();
  const refreshed = useRef(false);
  const showNav = !forced && !mustChangePassword;

  useEffect(() => setDrawer(false), [location.pathname]);

  useEffect(() => {
    if (refreshed.current) return;
    refreshed.current = true;
    accountServices
      .fetchMe()
      .then((me) => updateSession({ user: me.user, memberships: me.memberships, activeOrganisationId: me.activeOrganisationId, mustChangePassword: me.mustChangePassword, emailVerified: me.emailVerified }))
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
      {navFor(roleKey).map((item) => (
        <NavLink key={item.to} to={item.to} end={item.end} className={linkClass}>{item.label}</NavLink>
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
      {showNav && !emailVerified && <VerifyEmailBanner />}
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
        <main id="qm-main" className="min-w-0 flex-1 p-qm-4 md:p-qm-6">
          {children || <Outlet />}
        </main>
      </div>
    </div>
  );
};
export default AppShell;
