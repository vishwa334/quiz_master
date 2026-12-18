import React from "react";
import PageHeader from "../../components/ui/PageHeader";
import Card from "../../components/ui/Card";
import Button from "../../components/ui/Button";
import EmptyState from "../../components/ui/EmptyState";
import useSession from "../../lib/useSession";
import usePageMeta from "../../lib/usePageMeta";

const Row = ({ label, children }) => (
  <div className="grid gap-1 py-qm-2 sm:grid-cols-3">
    <dt className="text-sm font-semibold text-qm-muted-text">{label}</dt>
    <dd className="sm:col-span-2 font-semibold">{children || "-"}</dd>
  </div>
);

/** Student home: my college, my department, my registration number, then the quizzes. */
const StudentDashboardPage = () => {
  usePageMeta("My college");
  const { memberships, activeOrganisationId } = useSession();
  const m = memberships.find((x) => x.organisationId === activeOrganisationId && x.status === "ACTIVE");
  if (!m) {
    return <EmptyState title="No college selected" text="Choose a college from the account menu, or join one from your profile." action={<Button to="/profile">Go to my profile</Button>} />;
  }
  return (
    <div className="max-w-3xl">
      <PageHeader title="My college" subtitle="Where you study on Quiz Master." actions={<Button to="/quizzes">My quizzes</Button>} />
      <Card>
        <dl className="divide-y divide-qm-border">
          <Row label="College">{m.organisationName}</Row>
          <Row label="Department">{(m.departments || []).map((d) => d.name).join(", ")}</Row>
          <Row label="Registration number">{m.registrationNo}</Row>
        </dl>
      </Card>
    </div>
  );
};
export default StudentDashboardPage;
