import React from "react";
import { Navigate, useLocation } from "react-router-dom";
import useSession from "../../lib/useSession";
import { dashboardPath } from "../../lib/session";

/**
 * Requires a login; optionally one of `roles` (ADMIN, USER, COLLEGE_ADMIN, TEACHER, STUDENT, CREATOR).
 * Logged out -> /login. Must change password -> /change-password. Wrong role -> own dashboard.
 * The backend enforces the same rules; this only keeps people off screens they cannot use.
 */
const ProtectedRoute = ({ roles, children }) => {
  const { loggedIn, user, roles: held, roleKey, mustChangePassword } = useSession();
  const location = useLocation();
  if (!loggedIn) return <Navigate to="/login" replace state={{ from: location.pathname + location.search }} />;
  if (mustChangePassword && location.pathname !== "/change-password") return <Navigate to="/change-password" replace />;
  if (roles && roles.length && !roles.some((r) => held.has(r))) return <Navigate to={dashboardPath(user, roleKey)} replace />;
  return children;
};
export default ProtectedRoute;
