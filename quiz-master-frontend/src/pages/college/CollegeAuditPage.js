import React from "react";
import AuditLogView from "../../components/org/AuditLogView";
import orgServices from "../../services/orgServices";
import usePageMeta from "../../lib/usePageMeta";

const CollegeAuditPage = () => {
  usePageMeta("Audit log");
  return <AuditLogView fetcher={orgServices.listAudit} title="College audit log" />;
};
export default CollegeAuditPage;
