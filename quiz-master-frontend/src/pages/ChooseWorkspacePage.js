import React, { useState } from "react";
import { Navigate, useLocation, useNavigate } from "react-router-dom";
import { toast } from "react-toastify";
import PublicLayout from "./public/PublicLayout";
import Card from "../components/ui/Card";
import Button from "../components/ui/Button";
import Badge from "../components/ui/Badge";
import useSession from "../lib/useSession";
import { ROLE_LABELS, currentRoleKey, dashboardPath, isLoggedIn, switchableMemberships, updateSession, workspaceTypeLabel } from "../lib/session";
import accountServices, { readApiError } from "../services/accountServices";

/** Shown after login when the person belongs to 2 or more workspaces and none is active yet: pick where to start. */
const ChooseWorkspacePage = () => {
  const { user, memberships, activeOrganisationId } = useSession();
  const [busy, setBusy] = useState(null);
  const navigate = useNavigate();
  const location = useLocation();
  const from = location.state && location.state.from;
  const options = switchableMemberships(memberships);

  if (!isLoggedIn()) return <Navigate to="/login" replace />;
  if (activeOrganisationId !== null && activeOrganisationId !== undefined) return <Navigate to={from || dashboardPath(user)} replace />;
  if (options.length === 0) return <Navigate to={dashboardPath(user)} replace />;

  const choose = async (m) => {
    setBusy(m.organisationId);
    try {
      const data = await accountServices.switchOrganisation(m.organisationId);
      updateSession({ jwtToken: data.jwtToken, activeOrganisationId: data.activeOrganisationId });
      navigate(from || dashboardPath(user, currentRoleKey(user, memberships, m.organisationId)), { replace: true });
    } catch (err) {
      toast.error(readApiError(err, "Could not open that workspace.").message, { position: "top-center" });
    } finally {
      setBusy(null);
    }
  };

  return (
    <PublicLayout title="Choose a workspace" description="Choose where to continue." narrow>
      <Card>
        <h1 className="text-2xl font-bold">Where do you want to continue?</h1>
        <p className="mt-1 text-qm-muted-text">You belong to more than one workspace. You can switch any time from the account menu.</p>
        <ul className="mt-qm-6 space-y-qm-3">
          {options.map((m) => (
            <li key={m.organisationId} className="flex flex-wrap items-center justify-between gap-qm-3 rounded-qm border border-qm-border p-qm-4">
              <div>
                <p className="font-semibold">{m.organisationName}</p>
                <p className="mt-1 flex gap-2 text-sm text-qm-muted-text">
                  <Badge tone={m.organisationType === "INDIVIDUAL" ? "accent" : "primary"}>{workspaceTypeLabel(m)}</Badge>
                  <span>{ROLE_LABELS[m.role] || m.role}</span>
                </p>
              </div>
              <Button loading={busy === m.organisationId} disabled={busy !== null} aria-label={`Continue to ${m.organisationName}`} onClick={() => choose(m)}>Continue</Button>
            </li>
          ))}
        </ul>
      </Card>
    </PublicLayout>
  );
};
export default ChooseWorkspacePage;
