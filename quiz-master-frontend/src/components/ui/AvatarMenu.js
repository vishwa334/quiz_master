import React, { useCallback, useEffect, useRef, useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import { useDispatch } from "react-redux";
import { toast } from "react-toastify";
import Avatar from "./Avatar";
import Badge from "./Badge";
import useSession from "../../lib/useSession";
import { onSignOut as securityOnSignOut } from "../../security/hooks";
import useSecurityActive from "../../lib/useSecurityActive";
import { ROLE_LABELS, clearSession, currentRoleKey, dashboardPath, fullName, isCreatorWorkspace, switchableMemberships, updateSession, workspaceTypeLabel } from "../../lib/session";
import accountServices, { readApiError } from "../../services/accountServices";
import { USER_LOGOUT } from "../../constants/authConstants";

const roleKeyAfterSwitch = (memberships, organisationId, user) => currentRoleKey(user, memberships, organisationId);

const ITEM = "block w-full px-qm-4 py-qm-2 text-left text-sm text-qm-text hover:bg-slate-100 focus:bg-slate-100 no-underline";

/** Top-right account menu on every logged-in page. Esc closes, arrows move, Tab leaves. */
const AvatarMenu = ({ onSwitched }) => {
  const { user, memberships, activeOrganisationId, roleKey } = useSession();
  const securityOn = useSecurityActive();
  const [open, setOpen] = useState(false);
  const [switching, setSwitching] = useState(false);
  const wrapRef = useRef(null);
  const buttonRef = useRef(null);
  const menuRef = useRef(null);
  const navigate = useNavigate();
  const dispatch = useDispatch();

  const close = useCallback((returnFocus = true) => {
    setOpen(false);
    if (returnFocus && buttonRef.current) buttonRef.current.focus();
  }, []);

  const items = () => (menuRef.current ? Array.from(menuRef.current.querySelectorAll('[role^="menuitem"]')) : []);

  useEffect(() => {
    if (!open) return undefined;
    const first = items()[0];
    if (first) first.focus();
    const onDown = (e) => {
      if (wrapRef.current && !wrapRef.current.contains(e.target)) setOpen(false);
    };
    document.addEventListener("mousedown", onDown);
    return () => document.removeEventListener("mousedown", onDown);
  }, [open]);

  if (!user) return null;

  const orgs = switchableMemberships(memberships);
  const showSwitcher = orgs.length > 1;
  const switcherTitle = orgs.every((m) => !isCreatorWorkspace(m)) ? "Switch college" : "Switch workspace";
  const name = fullName(user);

  const onMenuKey = (e) => {
    const list = items();
    const i = list.indexOf(document.activeElement);
    if (e.key === "Escape") {
      e.preventDefault();
      close();
    } else if (e.key === "ArrowDown") {
      e.preventDefault();
      list[(i + 1) % list.length].focus();
    } else if (e.key === "ArrowUp") {
      e.preventDefault();
      list[(i - 1 + list.length) % list.length].focus();
    } else if (e.key === "Home") {
      e.preventDefault();
      list[0].focus();
    } else if (e.key === "End") {
      e.preventDefault();
      list[list.length - 1].focus();
    } else if (e.key === "Tab") {
      close(false);
    }
  };

  const onButtonKey = (e) => {
    if (e.key === "ArrowDown" && !open) {
      e.preventDefault();
      setOpen(true);
    }
  };

  const logout = () => {
    securityOnSignOut(); // Phase 16.5: revokes this browser's device key; does nothing while the security layer is off
    clearSession();
    dispatch({ type: USER_LOGOUT });
    setOpen(false);
    navigate("/login");
  };

  const switchTo = async (organisationId) => {
    if (organisationId === activeOrganisationId || switching) return;
    setSwitching(true);
    try {
      const data = await accountServices.switchOrganisation(organisationId);
      updateSession({ jwtToken: data.jwtToken, activeOrganisationId: data.activeOrganisationId });
      setOpen(false);
      if (onSwitched) onSwitched(data);
      else window.location.assign(dashboardPath(user, roleKeyAfterSwitch(memberships, organisationId, user))); // full reload so every screen loads the new college's data
    } catch (err) {
      toast.error(readApiError(err, "Could not switch workspace.").message, { position: "top-center" });
    } finally {
      setSwitching(false);
    }
  };

  return (
    <div className="relative" ref={wrapRef}>
      <button
        ref={buttonRef}
        type="button"
        aria-haspopup="menu"
        aria-expanded={open}
        aria-label={`Account menu for ${name}`}
        onClick={() => setOpen((o) => !o)}
        onKeyDown={onButtonKey}
        className="flex items-center gap-qm-2 rounded-full p-1 hover:bg-slate-100"
      >
        <Avatar user={user} />
        <span className="hidden text-left leading-tight md:block">
          <span className="block text-sm font-semibold text-qm-text">{name}</span>
          <span className="block text-xs text-qm-muted-text">{ROLE_LABELS[roleKey]}</span>
        </span>
      </button>
      {open && (
        <div
          ref={menuRef}
          role="menu"
          aria-label="Account"
          onKeyDown={onMenuKey}
          className="absolute right-0 z-40 mt-2 w-72 overflow-hidden rounded-qm border border-qm-border bg-qm-surface shadow-qm-md"
        >
          <div className="flex items-center gap-qm-3 border-b border-qm-border p-qm-4">
            <Avatar user={user} size="lg" />
            <div className="min-w-0">
              <p className="truncate font-semibold text-qm-text">{name}</p>
              {user.email && <p className="truncate text-xs text-qm-muted-text">{user.email}</p>}
              <Badge tone="primary" className="mt-1">{ROLE_LABELS[roleKey]}</Badge>
            </div>
          </div>
          {showSwitcher && (
            <div className="border-b border-qm-border py-qm-2" role="group" aria-label={switcherTitle}>
              <p className="px-qm-4 pb-1 text-xs font-semibold uppercase tracking-wide text-qm-muted-text">{switcherTitle}</p>
              {orgs.map((m) => (
                <button
                  key={m.organisationId}
                  type="button"
                  role="menuitemradio"
                  aria-checked={m.organisationId === activeOrganisationId}
                  disabled={switching}
                  className={ITEM}
                  onClick={() => switchTo(m.organisationId)}
                >
                  <span className="font-semibold">{m.organisationName}</span>
                  <span className="ml-2 text-xs text-qm-muted-text">
                    {m.role === "CREATOR" ? workspaceTypeLabel(m) : `${m.organisationType ? `${workspaceTypeLabel(m)} \u00b7 ` : ""}${ROLE_LABELS[m.role] || m.role}`}
                  </span>
                  {m.organisationId === activeOrganisationId && <span className="ml-2 text-xs font-semibold text-qm-accent-700">Current</span>}
                </button>
              ))}
            </div>
          )}
          <div className="py-qm-2">
            <Link role="menuitem" to={dashboardPath(user, roleKey)} className={ITEM} onClick={() => setOpen(false)}>My dashboard</Link>
            <Link role="menuitem" to="/profile" className={ITEM} onClick={() => setOpen(false)}>Profile</Link>
            <Link role="menuitem" to="/change-password" className={ITEM} onClick={() => setOpen(false)}>Change password</Link>
            {securityOn && <Link role="menuitem" to="/my-devices" className={ITEM} onClick={() => setOpen(false)}>My devices</Link>}
            <button type="button" role="menuitem" className={ITEM} onClick={logout}>Logout</button>
          </div>
        </div>
      )}
    </div>
  );
};
export default AvatarMenu;
