import axios from "axios";
import { authHeader } from "../lib/session";

/** Turns an ApiError response into one readable message plus a field map. */
export const readApiError = (error, fallback = "Something went wrong. Please try again.") => {
  const apiError = error && error.response && error.response.data && error.response.data.error;
  if (!apiError) return { message: fallback, fields: {}, status: error && error.response ? error.response.status : 0 };
  return { message: apiError.message || fallback, fields: apiError.fields || {}, status: error.response.status };
};

const fetchMe = async () => (await axios.get("/api/me", authHeader())).data;

const changePassword = async (currentPassword, newPassword) => {
  await axios.post("/api/me/password", { currentPassword, newPassword }, authHeader());
};

const switchOrganisation = async (organisationId) =>
  (await axios.post("/api/auth/switch-organisation", { organisationId }, authHeader())).data;

const applyCollege = async (application) => (await axios.post("/api/public/college-applications", application)).data;

const accountServices = { fetchMe, changePassword, switchOrganisation, applyCollege, readApiError };
export default accountServices;
