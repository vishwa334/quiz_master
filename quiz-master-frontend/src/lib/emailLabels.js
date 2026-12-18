/** Business-friendly names for email templates, statuses and providers. Unknown values are shown as sent. */
export const TEMPLATE_LABELS = {
  "member-invite": "Invitation",
  "import-finished": "Import finished",
  "test-email": "Test email",
};
export const templateLabel = (t) => TEMPLATE_LABELS[t] || t || "-";

export const PROVIDER_LABELS = { DEV: "Dev mailbox", GMAIL: "Gmail", SES: "Amazon SES", SENDGRID: "SendGrid", CLOUDFLARE: "Cloudflare" };
export const providerLabel = (p) => PROVIDER_LABELS[p] || p || "-";

export const EMAIL_STATUSES = ["QUEUED", "SENDING", "RETRYING", "SENT", "FAILED", "CANCELLED"];

/** Email state machine (mirrors the backend): who may Retry / Cancel. Platform admin only. */
export const emailActions = (status) => ({
  retry: status === "FAILED",
  cancel: status === "QUEUED" || status === "RETRYING" || status === "FAILED",
});

export const ATTEMPT_LABELS = { SUCCESS: "Sent", RETRYABLE: "Failed, will retry", PERMANENT: "Failed for good" };

/** Readable text for the failure codes of a bulk member action. */
export const BULK_ERROR_TEXT = {
  NOT_FOUND: "Not found in this college.",
  INVALID_TRANSITION: "This action is not allowed for the person's current status.",
  LAST_ADMIN: "This is the last active college admin, so they cannot be changed.",
  SELF_ACTION: "You cannot do this to your own account.",
};
export const bulkErrorText = (item) => BULK_ERROR_TEXT[item.errorCode] || item.message || "Could not be changed.";
