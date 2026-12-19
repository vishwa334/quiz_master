import React from "react";
import Badge from "./Badge";

const TONES = {
  ACTIVE: "success", APPLIED: "warning", PENDING: "warning", REJECTED: "danger", SUSPENDED: "danger", ARCHIVED: "neutral", INACTIVE: "danger", REMOVED: "neutral",
  PREVIEWED: "warning", IMPORTED: "success", CANCELLED: "neutral", EXPIRED: "neutral",
  DRAFT: "warning", PUBLISHED: "success",
  IN_PROGRESS: "accent", SUBMITTED: "warning", EVALUATED: "primary",
  ISSUED: "success", REVOKED: "danger", VALID: "success",
  QUEUED: "primary", SENDING: "primary", RETRYING: "warning", SENT: "success", FAILED: "danger",
  IN_REVIEW: "warning", UNPUBLISHED: "neutral", TAKEN_DOWN: "danger",
  RUNNING: "primary", DONE: "success",
};
const LABELS = {
  ACTIVE: "Active", APPLIED: "Applied", PENDING: "Pending approval", REJECTED: "Rejected", SUSPENDED: "Suspended", ARCHIVED: "Archived", INACTIVE: "Suspended", REMOVED: "Removed",
  PREVIEWED: "Ready to import", IMPORTED: "Imported", CANCELLED: "Cancelled", EXPIRED: "Expired",
  DRAFT: "Draft", PUBLISHED: "Published",
  IN_PROGRESS: "In progress", SUBMITTED: "Submitted", EVALUATED: "Evaluated",
  ISSUED: "Issued", REVOKED: "Revoked", VALID: "Valid",
  QUEUED: "Queued", SENDING: "Sending", RETRYING: "Retrying", SENT: "Sent", FAILED: "Failed",
  IN_REVIEW: "In review", UNPUBLISHED: "Unpublished", TAKEN_DOWN: "Taken down",
  RUNNING: "Being prepared", DONE: "Ready",
};

/** One badge for every state-machine status (college, membership, department, account). */
const StatusBadge = ({ status }) => <Badge tone={TONES[status] || "neutral"}>{LABELS[status] || status}</Badge>;
export default StatusBadge;
