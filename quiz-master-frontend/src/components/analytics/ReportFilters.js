import React from "react";
import FilterBar from "../ui/FilterBar";
import FormField from "../ui/FormField";
import AsyncPicker from "../ui/AsyncPicker";
import analyticsServices from "../../services/analyticsServices";
import { FILTER_LABELS, FILTER_ORDER, GATEWAYS, NO_STAFF_LOOKUP_ROLES, PICKERS } from "../../lib/reportRules";

const DATE_FILTERS = ["from", "to"];

/**
 * The filters a report uses for the signed-in role (the catalog lists them), as one FilterBar.
 * `values` is {from, to, ...} and `labels` the shown names of picked rows; `onChange(name, value, label)`.
 * College, teacher, quiz and student (and the department of a platform admin) are searchable pickers; a chosen college narrows the others.
 */
const ReportFilters = ({ entry, values, labels = {}, onChange, errors = {}, departments = [], categories = [], roleKey, onClear }) => {
  const noStaffLookup = NO_STAFF_LOOKUP_ROLES.includes(roleKey);
  const used = FILTER_ORDER.filter((f) => (entry.filters || []).includes(f) && !(noStaffLookup && (f === "departmentId" || f === "teacherId")));
  const set = (name) => (e) => onChange(name, e.target.value);
  if (used.length === 0) return null;
  return (
    <FilterBar label="Filter report">
      {used.map((name) => {
        const label = FILTER_LABELS[name];
        const common = { key: name, label, className: "!mb-0", value: values[name] || "", onChange: set(name), error: errors[name] };
        if (DATE_FILTERS.includes(name)) return <FormField {...common} type="date" />;
        if (name === "status") {
          return (
            <FormField {...common} as="select">
              <option value="">All</option>
              {(entry.statuses || []).map((s) => <option key={s} value={s}>{s.charAt(0) + s.slice(1).toLowerCase().replace(/_/g, " ")}</option>)}
            </FormField>
          );
        }
        if (name === "gateway") {
          return (
            <FormField {...common} as="select">
              <option value="">All</option>
              {GATEWAYS.map((g) => <option key={g.value} value={g.value}>{g.label}</option>)}
            </FormField>
          );
        }
        if (name === "departmentId" && departments.length > 0) {
          return (
            <FormField {...common} as="select">
              <option value="">All departments</option>
              {departments.map((d) => <option key={d.id} value={d.id}>{d.name}</option>)}
            </FormField>
          );
        }
        if (name === "categoryId" && categories.length > 0) {
          return (
            <FormField {...common} as="select">
              <option value="">All subjects</option>
              {categories.map((c) => <option key={c.id} value={c.id}>{c.label}</option>)}
            </FormField>
          );
        }
        const picker = PICKERS[name];
        if (picker) {
          const organisationId = picker.narrow ? values.organisationId : undefined;
          return (
            <AsyncPicker
              key={`${name}-${organisationId || "all"}`}
              label={label}
              className="w-full sm:w-64"
              placeholder={picker.placeholder}
              minChars={picker.minChars}
              value={values[name] ? { id: values[name], label: labels[name] || `#${values[name]}` } : null}
              onChange={(item) => onChange(name, item ? String(item.id) : "", item ? item.label : "")}
              fetchPage={(p) => analyticsServices.lookup(picker.kind, { ...p, organisationId })}
              error={errors[name]}
            />
          );
        }
        return <FormField {...common} type="number" min="1" inputMode="numeric" className="!mb-0 w-36" />;
      })}
      {onClear && <button type="button" onClick={onClear} className="mb-1 text-sm font-semibold text-qm-primary underline">Clear filters</button>}
    </FilterBar>
  );
};
export default ReportFilters;
