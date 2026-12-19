import React, { useState } from "react";
import { Link, NavLink } from "react-router-dom";
import Button from "./Button";
import AvatarMenu from "./AvatarMenu";
import cx from "./cx";
import useSession from "../../lib/useSession";

export const PUBLIC_LINKS = [
  { to: "/", label: "Home", end: true },
  { to: "/explore", label: "Explore quizzes" },
  { to: "/learn", label: "Learn" },
  { to: "/about", label: "About" },
  { to: "/pricing", label: "Pricing" },
  { to: "/contact", label: "Contact" },
  { to: "/verify", label: "Verify a result" },
];

const linkClass = ({ isActive }) =>
  cx("rounded-qm px-qm-3 py-qm-2 text-sm font-semibold no-underline", isActive ? "text-qm-primary bg-indigo-50" : "text-qm-text hover:bg-slate-100");

const PublicNavbar = () => {
  const { loggedIn } = useSession();
  const [open, setOpen] = useState(false);
  return (
    <header className="sticky top-0 z-30 border-b border-qm-border bg-qm-surface/95 backdrop-blur">
      <a href="#qm-main" className="qm-skip-link">Skip to content</a>
      <div className="mx-auto flex max-w-6xl items-center justify-between px-qm-4 py-qm-3">
        <Link to="/" className="font-heading text-xl font-bold text-qm-primary no-underline">Quiz Master</Link>
        <nav aria-label="Main" className="hidden items-center gap-1 md:flex">
          {PUBLIC_LINKS.map((l) => (
            <NavLink key={l.to} to={l.to} end={l.end} className={linkClass}>{l.label}</NavLink>
          ))}
        </nav>
        <div className="flex items-center gap-qm-2">
          {loggedIn ? (
            <AvatarMenu />
          ) : (
            <div className="hidden items-center gap-qm-2 md:flex">
              <Button to="/login" variant="ghost" size="sm">Log in</Button>
              <Button to="/register" size="sm">Register</Button>
            </div>
          )}
          <button
            type="button"
            className="rounded-qm p-2 hover:bg-slate-100 md:hidden"
            aria-label={open ? "Close menu" : "Open menu"}
            aria-expanded={open}
            aria-controls="qm-public-menu"
            onClick={() => setOpen((o) => !o)}
          >
            <span aria-hidden="true" className="block h-0.5 w-5 bg-qm-text shadow-[0_6px_0_var(--qm-text),0_-6px_0_var(--qm-text)]" />
          </button>
        </div>
      </div>
      {open && (
        <nav id="qm-public-menu" aria-label="Mobile" className="space-y-1 border-t border-qm-border px-qm-4 py-qm-3 md:hidden">
          {PUBLIC_LINKS.map((l) => (
            <NavLink key={l.to} to={l.to} end={l.end} className={linkClass} onClick={() => setOpen(false)}>{l.label}</NavLink>
          ))}
          {!loggedIn && (
            <div className="flex gap-qm-2 pt-qm-2">
              <Button to="/login" variant="secondary" size="sm" onClick={() => setOpen(false)}>Log in</Button>
              <Button to="/register" size="sm" onClick={() => setOpen(false)}>Register</Button>
            </div>
          )}
        </nav>
      )}
    </header>
  );
};
export default PublicNavbar;
