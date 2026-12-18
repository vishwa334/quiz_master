import React from "react";
import FormField from "../ui/FormField";
import { departmentRule, departmentRuleText } from "../../lib/memberRules";

/** Department choice that follows the role rule: one (select), one or more (checkboxes), none (nothing). */
const DepartmentPicker = ({ role, departments, value, onChange, error }) => {
  const rule = departmentRule(role);
  if (rule === "NONE") return <p className="mb-qm-4 text-sm text-qm-muted-text">{departmentRuleText(role)}</p>;
  if (departments.length === 0) return <p role="alert" className="mb-qm-4 text-sm font-semibold text-qm-danger">Create a department first.</p>;
  if (rule === "ONE") {
    return (
      <FormField as="select" label="Department" required value={value[0] ?? ""} error={error} hint={departmentRuleText(role)} onChange={(e) => onChange(e.target.value ? [Number(e.target.value)] : [])}>
        <option value="">Choose a department</option>
        {departments.map((d) => <option key={d.id} value={d.id}>{d.name}</option>)}
      </FormField>
    );
  }
  const toggle = (id) => onChange(value.includes(id) ? value.filter((x) => x !== id) : [...value, id]);
  return (
    <fieldset className="mb-qm-4">
      <legend className="mb-1 text-sm font-semibold">Departments <span className="text-qm-danger" aria-hidden="true">*</span></legend>
      <p className="mb-1 text-sm text-qm-muted-text">{departmentRuleText(role)}</p>
      {departments.map((d) => (
        <label key={d.id} className="mr-qm-4 inline-flex items-center gap-2 py-1">
          <input type="checkbox" checked={value.includes(d.id)} onChange={() => toggle(d.id)} className="h-4 w-4" />
          {d.name}
        </label>
      ))}
      {error && <p role="alert" className="mt-1 text-sm font-semibold text-qm-danger">{error}</p>}
    </fieldset>
  );
};
export default DepartmentPicker;
