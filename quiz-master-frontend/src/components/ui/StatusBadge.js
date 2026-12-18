import React from "react";
import Badge from "./Badge";

const TONES = {
  ACTIVE: "success", APPLIED: "warning", PENDING: "warning", REJECTED: "danger", SUSPENDED: "danger", ARCHIVED: "neutral", INACTIVE: "danger",
};
const LABELS = {
  ACTIVE: "Active", APPLIED: "Applied", PENDING: "Pending approval", REJECTED: "Rejected", SUSPENDED: "Suspended", ARCHIVED: "Archived", INACTIVE: "Suspended",
};

/** One badge for every state-machine status (college, membership, department, account). */
const StatusBadge = ({ status }) => <Badge tone={TONES[status] || "neutral"}>{LABELS[status] || status}</Badge>;
export default StatusBadge;
