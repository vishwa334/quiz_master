import React, { useState } from "react";
import { Link } from "react-router-dom";
import PageHeader from "../../components/ui/PageHeader";
import CollectionView from "../../components/ui/CollectionView";
import FormField from "../../components/ui/FormField";
import FilterBar from "../../components/ui/FilterBar";
import StatusBadge from "../../components/ui/StatusBadge";
import adminServices from "../../services/adminServices";
import useCursorList from "../../lib/useCursorList";
import useDebounced from "../../lib/useDebounced";
import { fmtDate } from "../../lib/format";
import usePageMeta from "../../lib/usePageMeta";

const College = ({ id, name }) => (id ? <Link to={`/admin/colleges/${id}`} className="font-semibold text-qm-primary">{name || `College ${id}`}</Link> : "-");

const DEPARTMENT_COLUMNS = [
  { key: "name", header: "Department", render: (d) => <span className="font-semibold">{d.name}</span> },
  { key: "college", header: "College", render: (d) => <College id={d.organisationId} name={d.organisationName} /> },
  { key: "status", header: "Status", render: (d) => <StatusBadge status={d.status} /> },
  { key: "teachers", header: "Teachers", render: (d) => d.teachers },
  { key: "students", header: "Students", render: (d) => d.students },
  { key: "createdAt", header: "Created", render: (d) => fmtDate(d.createdAt) },
];

const personColumns = (withReg) => [
  { key: "name", header: "Name", render: (p) => <span className="font-semibold">{p.name || p.username}</span> },
  { key: "email", header: "Email", render: (p) => p.email || "-" },
  { key: "college", header: "College", render: (p) => <College id={p.organisationId} name={p.organisationName} /> },
  { key: "departments", header: "Department", render: (p) => (p.departments || []).map((d) => d.name).join(", ") || "-" },
  ...(withReg ? [{ key: "registrationNo", header: "Reg. no.", render: (p) => p.registrationNo || "-" }] : []),
  { key: "status", header: "Status", render: (p) => <StatusBadge status={p.status} /> },
  { key: "createdAt", header: "Joined", render: (p) => fmtDate(p.createdAt) },
];

/** Read-only platform lists (departments, teachers, students of every college): search, cursor paging, Grid / Table. */
const AdminDirectoryPage = ({ title, subtitle, storageKey, fetcher, columns, withStatus, searchLabel, emptyTitle }) => {
  usePageMeta(title);
  const [search, setSearch] = useState("");
  const [status, setStatus] = useState("");
  const q = useDebounced(search);
  const list = useCursorList(fetcher, withStatus ? { q, status } : { q });
  return (
    <div>
      <PageHeader title={title} subtitle={subtitle} />
      <FilterBar label={`Filter ${title.toLowerCase()}`}>
        <FormField className="!mb-0 w-64" label={searchLabel} type="search" value={search} onChange={(e) => setSearch(e.target.value)} />
        {withStatus && (
          <FormField as="select" className="!mb-0" label="Status" value={status} onChange={(e) => setStatus(e.target.value)}>
            <option value="">All</option>
            <option value="ACTIVE">Active</option>
            <option value="PENDING">Pending approval</option>
            <option value="SUSPENDED">Suspended</option>
            <option value="REMOVED">Removed</option>
          </FormField>
        )}
      </FilterBar>
      <CollectionView storageKey={storageKey} caption={title} columns={columns} items={list.items} getKey={(r) => r.id || r.membershipId} loading={list.loading} error={list.error} hasMore={list.hasMore} onLoadMore={list.loadMore} emptyTitle={emptyTitle} emptyText="Try a different search." />
    </div>
  );
};

export const AdminDepartmentsPage = () => (
  <AdminDirectoryPage title="Departments" subtitle="Every department of every college (read only)." storageKey="admin-departments" fetcher={adminServices.listDepartments} columns={DEPARTMENT_COLUMNS} searchLabel="Search department name" emptyTitle="No departments found" />
);
export const AdminTeachersPage = () => (
  <AdminDirectoryPage title="Teachers" subtitle="Every teacher of every college (read only)." storageKey="admin-teachers" fetcher={adminServices.listTeachers} columns={personColumns(false)} withStatus searchLabel="Search name, username or email" emptyTitle="No teachers found" />
);
export const AdminStudentsPage = () => (
  <AdminDirectoryPage title="Students" subtitle="Every student of every college (read only)." storageKey="admin-students" fetcher={adminServices.listStudents} columns={personColumns(true)} withStatus searchLabel="Search name, username, email or registration number" emptyTitle="No students found" />
);
