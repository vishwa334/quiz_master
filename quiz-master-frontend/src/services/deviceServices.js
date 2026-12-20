import { get, del } from "./apiClient";

/** Phase 16.4 endpoints (only reachable while the server's security layer is on). Lists are cursor pages {items, nextCursor}. */
const deviceServices = {
  listOwn: (params) => get("/api/security/devices", params),
  revokeOwn: (deviceId) => del(`/api/security/devices/${encodeURIComponent(deviceId)}`),
  listForUser: (params) => get("/api/admin/security/devices", params),
  revokeAsAdmin: (deviceId) => del(`/api/admin/security/devices/${encodeURIComponent(deviceId)}`),
};
export default deviceServices;
