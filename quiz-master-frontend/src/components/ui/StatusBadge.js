import React from "react";
import Badge from "./Badge";

const TONES = {
  ACTIVE: "success", APPLIED: "warning", PENDING: "warning", REJECTED: "danger", SUSPENDED: "danger", ARCHIVED: "neutral", INACTIVE: "danger", REMOVED: "neutral",
  PREVIEWED: "warning", IMPORTED: "success", CANCELLED: "neutral", EXPIRED: "neutral",
  DRAFT: "warning", PUBLISHED: "success",
  QUEUED: "primary", SENDING: "primary", RETRYING: "warning", SENT: "success", FAILED: "danger",
};
const LABELS = {
  ACTIVE: "Active", APPLIED: "Applied", PENDING: "Pending approval", REJECTED: "Rejected", SUSPENDED: "Suspended", ARCHIVED: "Archived", INACTIVE: "Suspended", REMOVED: "Removed",
  PREVIEWED: "Ready to import", IMPORTED: "Imported", CANCELLED: "Cancelled", EXPIRED: "Expired",
  DRAFT: "Draft", PUBLISHED: "Published",
  QUEUED: "Queued", SENDING: "Sending", RETRYING: "Retrying", SENT: "Sent", FAILED: "Failed",
};

/** One badge for every state-machine status (college, membership, department, account). */
const StatusBadge = ({ status }) => <Badge tone={TONES[status] || "neutral"}>{LABELS[status] || status}</Badge>;
export default StatusBadge;
