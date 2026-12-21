import React, { useState } from "react";
import CollectionView from "../ui/CollectionView";
import FormField from "../ui/FormField";
import FilterBar from "../ui/FilterBar";
import Badge from "../ui/Badge";
import useCursorList from "../../lib/useCursorList";
import orgServices from "../../services/orgServices";
import { ROLE_LABELS } from "../../lib/session";

const OUTCOME = {
  VALID: ["success", "New account"],
  EXISTING_USER: ["primary", "Existing person"],
  ERROR: ["danger", "Error"],
};
const RESULT = { CREATED: ["success", "Created"], ADDED: ["primary", "Added"], SKIPPED: ["neutral", "Skipped"] };
const COLUMN_LABELS = { role: "Role", firstName: "First name", lastName: "Last name", email: "Email", username: "Username", departments: "Departments", registrationNo: "Registration no.", phone: "Phone", file: "File" };

/** Rows of one import (cursor-paged, rows in file order) with an outcome filter and the per-field errors. */
const ImportRowsTable = ({ importId, showResult = false }) => {
  const [outcome, setOutcome] = useState("");
  const list = useCursorList((p) => orgServices.listImportRows(importId, p), { outcome }, { limit: 50 });

  const columns = [
    { key: "rowNo", header: "Row", render: (r) => r.rowNo },
    { key: "name", header: "Name", render: (r) => [r.firstName, r.lastName].filter(Boolean).join(" ") || "-" },
    { key: "email", header: "Email", render: (r) => r.email || "-" },
    { key: "role", header: "Role", render: (r) => ROLE_LABELS[r.role] || r.role || "-" },
    { key: "departments", header: "Departments", render: (r) => r.departments || "-" },
    { key: "reg", header: "Reg. no.", render: (r) => r.registrationNo || "-" },
    {
      key: "outcome", header: showResult ? "Result" : "Check",
      render: (r) => {
        const [tone, label] = showResult && r.result ? RESULT[r.result] || ["neutral", r.result] : OUTCOME[r.outcome] || ["neutral", r.outcome];
        return <Badge tone={tone}>{label}</Badge>;
      },
    },
    {
      key: "errors", header: "Problems",
      render: (r) => {
        const entries = Object.entries(r.errors || {});
        if (entries.length === 0) return "-";
        return (
          <ul className="list-disc pl-4 text-qm-danger">
            {entries.map(([field, msg]) => <li key={field}><span className="font-semibold">{COLUMN_LABELS[field] || field}:</span> {msg}</li>)}
          </ul>
        );
      },
    },
  ];

  return (
    <div>
      <FilterBar label="Filter rows">
        <FormField as="select" className="!mb-0" label="Show rows" value={outcome} onChange={(e) => setOutcome(e.target.value)}>
          <option value="">All rows</option>
          <option value="VALID">New accounts</option>
          <option value="EXISTING_USER">Existing people</option>
          <option value="ERROR">Rows with errors</option>
        </FormField>
      </FilterBar>
      {list.error && <p role="alert" className="mb-qm-3 font-semibold text-qm-danger">{list.error}</p>}
      <CollectionView storageKey="import-rows" caption="Rows of the import" columns={columns} items={list.items} getKey={(r) => r.id} loading={list.loading} hasMore={list.hasMore} onLoadMore={list.loadMore} emptyTitle="No rows" emptyText="No rows match this filter." />
    </div>
  );
};
export default ImportRowsTable;
