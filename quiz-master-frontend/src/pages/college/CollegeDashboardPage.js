import React, { useEffect, useState } from "react";
import PageHeader from "../../components/ui/PageHeader";
import StatCard from "../../components/ui/StatCard";
import Card from "../../components/ui/Card";
import Button from "../../components/ui/Button";
import LoadingBlock from "../../components/ui/LoadingBlock";
import orgServices from "../../services/orgServices";
import countUpTo from "../../lib/countUpTo";
import usePageMeta from "../../lib/usePageMeta";

/** College admin home: departments, teachers, students, pending requests. */
const CollegeDashboardPage = () => {
  usePageMeta("College dashboard");
  const [data, setData] = useState(null);
  const [state, setState] = useState({ loading: true, error: null });

  const load = async () => {
    setState({ loading: true, error: null });
    try {
      const [profile, departments, teachers, students, pending] = await Promise.all([
        orgServices.getProfile(),
        countUpTo((p) => orgServices.listDepartments(p)),
        countUpTo((p) => orgServices.listMembers({ ...p, role: "TEACHER", status: "ACTIVE" })),
        countUpTo((p) => orgServices.listMembers({ ...p, role: "STUDENT", status: "ACTIVE" })),
        countUpTo((p) => orgServices.listMembers({ ...p, status: "PENDING" })),
      ]);
      setData({ profile, departments, teachers, students, pending });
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
      <PageHeader title={data ? data.profile.name : "College dashboard"} subtitle="Your college at a glance." actions={<Button to="/college/members">Add or review people</Button>} />
      <LoadingBlock loading={state.loading} error={state.error} onRetry={load}>
        {data && (
          <>
            <div className="grid gap-qm-4 sm:grid-cols-2 lg:grid-cols-4">
              <StatCard label="Departments" value={data.departments} />
              <StatCard label="Teachers" value={data.teachers} hint="Active" />
              <StatCard label="Students" value={data.students} hint="Active" />
              <StatCard label="Waiting for approval" value={data.pending} hint="Join requests" />
            </div>
            <Card className="mt-qm-6">
              <h2 className="text-lg font-bold">Quick links</h2>
              <div className="mt-qm-3 flex flex-wrap gap-qm-2">
                <Button to="/college/members?status=PENDING" variant="secondary">Review join requests</Button>
                <Button to="/college/departments" variant="secondary">Departments and join codes</Button>
                <Button to="/college/profile" variant="secondary">College profile</Button>
                <Button to="/college/audit-log" variant="secondary">Audit log</Button>
              </div>
            </Card>
          </>
        )}
      </LoadingBlock>
    </div>
  );
};
export default CollegeDashboardPage;
