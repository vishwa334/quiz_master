import { get, getBlob, getFile } from "./apiClient";

/** Phase 13: dashboards, reports and "My exports". Lists are cursor pages; dates are YYYY-MM-DD. */
const analyticsServices = {
  listDashboards: () => get("/api/dashboards"),
  getDashboard: (type, { days, refresh } = {}) => get(`/api/dashboards/${encodeURIComponent(type)}`, { days, refresh: refresh ? "true" : undefined }),
  listReports: () => get("/api/reports"),
  /** One page of a report: {key, title, columns, rows, nextCursor}. `params` = the filters plus cursor and limit. */
  getReport: (key, params) => get(`/api/reports/${encodeURIComponent(key)}`, params),
  /** Resolves to {status:200, blob, fileName} (file now) or {status:202, json: export job} (prepared in the background). */
  exportReport: (key, format, filters) => getFile(`/api/reports/${encodeURIComponent(key)}/export`, { ...filters, format }),
  /** Search lists for the report filters: kind = organisations | departments | teachers | quizzes | students. Returns {items: [{id,label,detail}], nextCursor}. */
  lookup: (kind, { q, cursor, limit, organisationId } = {}) => {
    const params = {};
    if (q) params.q = q;
    if (cursor !== null && cursor !== undefined) params.cursor = cursor;
    if (limit) params.limit = limit;
    if (organisationId) params.organisationId = organisationId;
    return get(`/api/reports/lookups/${encodeURIComponent(kind)}`, params);
  },
  listExports: (params) => get("/api/exports", params),
  getExport: (id) => get(`/api/exports/${id}`),
  downloadExport: (id) => getBlob(`/api/exports/${id}/download`),
};
export default analyticsServices;
