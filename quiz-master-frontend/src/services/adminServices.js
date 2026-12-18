import { get, post } from "./apiClient";

/** Platform admin: colleges, accounts, audit log. All lists are cursor pages {items, nextCursor}. */
const adminServices = {
  listColleges: (params) => get("/api/admin/organisations", params),
  getCollege: (id) => get(`/api/admin/organisations/${id}`),
  createCollege: (body) => post("/api/admin/organisations", body),
  approveCollege: (id) => post(`/api/admin/organisations/${id}/approve`),
  rejectCollege: (id, reason) => post(`/api/admin/organisations/${id}/reject`, { reason }),
  suspendCollege: (id, reason) => post(`/api/admin/organisations/${id}/suspend`, { reason }),
  reactivateCollege: (id) => post(`/api/admin/organisations/${id}/reactivate`),
  listUsers: (params) => get("/api/admin/users", params),
  suspendUser: (id) => post(`/api/admin/users/${id}/suspend`),
  reactivateUser: (id) => post(`/api/admin/users/${id}/reactivate`),
  listAudit: (params) => get("/api/admin/audit-log", params),
};
export default adminServices;
