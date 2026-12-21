import axios from "axios";
import { authHeader } from "../lib/session";
import { get, post } from "./apiClient";

/** Turns an ApiError response into one readable message plus a field map. */
export const readApiError = (error, fallback = "Something went wrong. Please try again.") => {
  const apiError = error && error.response && error.response.data && error.response.data.error;
  if (!apiError) return { message: fallback, fields: {}, status: error && error.response ? error.response.status : 0 };
  return { message: apiError.message || fallback, fields: apiError.fields || {}, status: error.response.status };
};

// fetchMe goes through the shared client: a 401 logs out, a forced password change redirects.
const fetchMe = () => get("/api/me");

/** The old token stops working with the old password; the server sends a new one in X-Auth-Token. Resolves to it (or null). */
const changePassword = async (currentPassword, newPassword) => {
  const res = await axios.post("/api/me/password", { currentPassword, newPassword }, authHeader());
  return (res && res.headers && res.headers["x-auth-token"]) || null;
};

const switchOrganisation = async (organisationId) =>
  (await axios.post("/api/auth/switch-organisation", { organisationId }, authHeader())).data;

const applyCollege = async (application) => (await axios.post("/api/public/college-applications", application)).data;

/** Asks to change the sign-in email: the new address is only used after its verification link is opened. Resolves to {status, pendingEmail}. */
const changeEmail = (newEmail, currentPassword) => post("/api/me/email", { newEmail, currentPassword });

const accountServices = { fetchMe, changeEmail, changePassword, switchOrganisation, applyCollege, readApiError };
export default accountServices;
