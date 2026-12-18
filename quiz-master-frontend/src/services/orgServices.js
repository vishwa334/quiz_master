import { get, getBlob, post, put, upload } from "./apiClient";

/** The caller's own college (the backend reads the college from the token, never from the URL). */
const orgServices = {
  getProfile: () => get("/api/org/profile"),
  updateProfile: (body) => put("/api/org/profile", body),
  listDepartments: (params) => get("/api/org/departments", params),
  createDepartment: (name) => post("/api/org/departments", { name }),
  renameDepartment: (id, name) => put(`/api/org/departments/${id}`, { name }),
  archiveDepartment: (id) => post(`/api/org/departments/${id}/archive`),
  regenerateCode: (id) => post(`/api/org/departments/${id}/regenerate-code`),
  listMembers: (params) => get("/api/org/members", params),
  createMember: (body) => post("/api/org/members", body),
  approveMember: (id) => post(`/api/org/members/${id}/approve`),
  rejectMember: (id) => post(`/api/org/members/${id}/reject`),
  suspendMember: (id) => post(`/api/org/members/${id}/suspend`),
  reactivateMember: (id) => post(`/api/org/members/${id}/reactivate`),
  changeDepartments: (id, departmentIds) => put(`/api/org/members/${id}/departments`, { departmentIds }),
  bulkMembers: (action, membershipIds, reason) => post("/api/org/members/bulk", { action, membershipIds, reason: reason || undefined }),
  downloadImportTemplate: () => getBlob("/api/org/imports/template"),
  uploadImport: (file) => upload("/api/org/imports", file),
  listImports: (params) => get("/api/org/imports", params),
  getImport: (id) => get(`/api/org/imports/${id}`),
  listImportRows: (id, params) => get(`/api/org/imports/${id}/rows`, params),
  downloadImportErrors: (id) => getBlob(`/api/org/imports/${id}/errors.csv`),
  commitImport: (id) => post(`/api/org/imports/${id}/commit`),
  cancelImport: (id) => post(`/api/org/imports/${id}/cancel`),
  downloadImportCredentials: (id) => getBlob(`/api/org/imports/${id}/credentials.csv`),
  listEmails: (params) => get("/api/org/emails", params),
  listAudit: (params) => get("/api/org/audit-log", params),
  joinCollege: (body) => post("/api/me/memberships", body),
};
export default orgServices;
