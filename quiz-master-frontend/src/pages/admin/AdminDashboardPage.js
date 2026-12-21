import React, { useEffect, useState } from "react";
import PageHeader from "../../components/ui/PageHeader";
import StatCard from "../../components/ui/StatCard";
import Card from "../../components/ui/Card";
import Button from "../../components/ui/Button";
import LoadingBlock from "../../components/ui/LoadingBlock";
import adminServices from "../../services/adminServices";
import countUpTo from "../../lib/countUpTo";
import usePageMeta from "../../lib/usePageMeta";

const STATUSES = [["ACTIVE", "Active colleges"], ["APPLIED", "Pending applications"], ["SUSPENDED", "Suspended colleges"], ["REJECTED", "Rejected applications"]];

/** Platform admin home: college counts by status, pending applications, users. */
const AdminDashboardPage = () => {
  usePageMeta("Admin dashboard");
  const [data, setData] = useState(null);
  const [state, setState] = useState({ loading: true, error: null });

  const load = async () => {
    setState({ loading: true, error: null });
    try {
      const [counts, users] = await Promise.all([
        Promise.all(STATUSES.map(([s]) => countUpTo((p) => adminServices.listColleges({ ...p, status: s })))),
        countUpTo((p) => adminServices.listUsers(p)),
      ]);
      setData({ counts: Object.fromEntries(STATUSES.map(([s], i) => [s, counts[i]])), users });
      setState({ loading: false, error: null });
    } catch (e) {
      setState({ loading: false, error: (e.api && e.api.message) || "Could not load the dashboard." });
    }
  };
  useEffect(() => {
    load();
  }, []);

  return (
    <div>
      <PageHeader title="Platform dashboard" subtitle="Colleges, applications and accounts at a glance." actions={<Button to="/admin/colleges/new">Create college</Button>} />
      <LoadingBlock loading={state.loading} error={state.error} onRetry={load}>
        {data && (
          <>
            <div className="grid gap-qm-4 sm:grid-cols-2 lg:grid-cols-4">
              {STATUSES.map(([s, label]) => <StatCard key={s} label={label} value={data.counts[s]} />)}
            </div>
            <div className="mt-qm-4 grid gap-qm-4 sm:grid-cols-2 lg:grid-cols-4">
              <StatCard label="User accounts" value={data.users} />
            </div>
            <Card className="mt-qm-6">
              <h2 className="text-lg font-bold">Quick links</h2>
              <div className="mt-qm-3 flex flex-wrap gap-qm-2">
                <Button to="/admin/applications" variant="secondary">Review applications</Button>
                <Button to="/admin/colleges" variant="secondary">All colleges</Button>
                <Button to="/admin/users" variant="secondary">Users</Button>
                <Button to="/admin/audit-log" variant="secondary">Audit log</Button>
                <Button to="/admin/website" variant="secondary">Website content</Button>
              </div>
            </Card>
          </>
        )}
      </LoadingBlock>
    </div>
  );
};
export default AdminDashboardPage;
