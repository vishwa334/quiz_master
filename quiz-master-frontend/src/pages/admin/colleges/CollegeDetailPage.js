import React, { useCallback, useEffect, useState } from "react";
import { Link, useParams } from "react-router-dom";
import PageHeader from "../../../components/ui/PageHeader";
import Card from "../../../components/ui/Card";
import StatCard from "../../../components/ui/StatCard";
import StatusBadge from "../../../components/ui/StatusBadge";
import ActionMenu from "../../../components/ui/ActionMenu";
import LoadingBlock from "../../../components/ui/LoadingBlock";
import adminServices from "../../../services/adminServices";
import useCollegeActions from "../../../components/org/useCollegeActions";
import { fmtDate } from "../../../lib/format";
import usePageMeta from "../../../lib/usePageMeta";

const Row = ({ label, children }) => (
  <div className="grid gap-1 py-qm-2 sm:grid-cols-3">
    <dt className="text-sm font-semibold text-qm-muted-text">{label}</dt>
    <dd className="sm:col-span-2">{children || "-"}</dd>
  </div>
);

const CollegeDetailPage = () => {
  const { id } = useParams();
  usePageMeta("College");
  const [college, setCollege] = useState(null);
  const [state, setState] = useState({ loading: true, error: null });
  const { actionsFor, modals } = useCollegeActions((updated) => setCollege((old) => ({ ...old, ...updated })));

  const load = useCallback(async () => {
    setState({ loading: true, error: null });
    try {
      setCollege(await adminServices.getCollege(id));
      setState({ loading: false, error: null });
    } catch (e) {
      setState({ loading: false, error: (e.api && e.api.message) || "Could not load this college." });
    }
  }, [id]);
  useEffect(() => {
    load();
  }, [load]);

  return (
    <div>
      <p className="mb-qm-2"><Link to="/admin/colleges" className="text-sm font-semibold text-qm-primary">Back to colleges</Link></p>
      <LoadingBlock loading={state.loading} error={state.error} onRetry={load}>
        {college && (
          <>
            <PageHeader title={college.name} subtitle={<StatusBadge status={college.status} />} actions={<ActionMenu label="College actions" actions={actionsFor(college)} />} />
            <div className="grid gap-qm-4 sm:grid-cols-3">
              <StatCard label="Departments" value={college.departments ?? 0} />
              <StatCard label="Teachers" value={college.teachers ?? 0} hint="Active" />
              <StatCard label="Students" value={college.students ?? 0} hint="Active" />
            </div>
            <Card className="mt-qm-6">
              <dl className="divide-y divide-qm-border">
                <Row label="Contact email">{college.contactEmail}</Row>
                <Row label="Contact phone">{college.contactPhone}</Row>
                <Row label="Address">{college.address}</Row>
                <Row label="Created">{fmtDate(college.createdAt)}</Row>
                <Row label="Decided on">{college.decidedAt ? fmtDate(college.decidedAt) : null}</Row>
                <Row label="Reason">{college.statusReason}</Row>
              </dl>
            </Card>
          </>
        )}
      </LoadingBlock>
      {modals}
    </div>
  );
};
export default CollegeDetailPage;
