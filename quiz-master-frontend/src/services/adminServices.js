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
  listEmails: (params) => get("/api/admin/emails", params),
  getEmail: (id) => get(`/api/admin/emails/${id}`),
  retryEmail: (id) => post(`/api/admin/emails/${id}/retry`),
  cancelEmail: (id) => post(`/api/admin/emails/${id}/cancel`),
  sendTestEmail: (to) => post("/api/admin/emails/test", { to }),
  getEmailConfig: () => get("/api/admin/emails/config"),
  listDevMailbox: (params) => get("/api/admin/dev-mailbox", params),
  getDevMailboxMessage: (id) => get(`/api/admin/dev-mailbox/${id}`),
  listAudit: (params) => get("/api/admin/audit-log", params),
};
export default adminServices;
