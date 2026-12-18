import React from "react";
import AuditLogView from "../../components/org/AuditLogView";
import adminServices from "../../services/adminServices";
import usePageMeta from "../../lib/usePageMeta";

const AdminAuditPage = () => {
  usePageMeta("Audit log");
  return <AuditLogView platform fetcher={adminServices.listAudit} title="Platform audit log" />;
};
export default AdminAuditPage;
