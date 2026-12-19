import { useEffect, useState, useCallback } from "react";
import {
  SESSION_EVENT, getUser, getMemberships, getActiveOrganisationId, getMustChangePassword, getEmailVerified, isLoggedIn,
  currentRoleKey, roleKeys,
} from "./session";

const snapshot = () => {
  const user = getUser();
  const memberships = getMemberships();
  const activeOrganisationId = getActiveOrganisationId();
  return {
    loggedIn: isLoggedIn(),
    user,
    memberships,
    activeOrganisationId,
    mustChangePassword: getMustChangePassword(),
    emailVerified: getEmailVerified(),
    roleKey: currentRoleKey(user, memberships, activeOrganisationId),
    roles: roleKeys(user, memberships, activeOrganisationId),
  };
};

/** Live view of the login session; re-reads when the session changes in this tab or another. */
export default function useSession() {
  const [session, setSession] = useState(snapshot);
  const refresh = useCallback(() => setSession(snapshot()), []);
  useEffect(() => {
    window.addEventListener(SESSION_EVENT, refresh);
    window.addEventListener("storage", refresh);
    return () => {
      window.removeEventListener(SESSION_EVENT, refresh);
      window.removeEventListener("storage", refresh);
    };
  }, [refresh]);
  return session;
}
