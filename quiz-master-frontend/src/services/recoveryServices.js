import { get, post, put } from "./apiClient";

/** Forgotten password, email verification, notification switches and the public contact form (Phase 10). Tokens are never logged. */
const recoveryServices = {
  forgotPassword: (usernameOrEmail) => post("/api/auth/forgot-password", { usernameOrEmail }),
  resetPassword: (token, newPassword) => post("/api/auth/reset-password", { token, newPassword }),
  verifyEmail: (token) => post("/api/auth/verify-email", { token }),
  requestVerification: () => post("/api/me/email/verify-request"),
  getPreferences: () => get("/api/me/notification-preferences"),
  savePreferences: (list) => put("/api/me/notification-preferences", list),
  contactStatus: () => get("/api/public/contact/status"),
  sendContact: (body) => post("/api/public/contact", body),
};
export default recoveryServices;
