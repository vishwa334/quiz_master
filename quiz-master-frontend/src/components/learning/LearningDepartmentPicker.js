import React from "react";

/** Departments the content is shared with (checkboxes). `departments` = [{id,name}] the person may choose from. */
const LearningDepartmentPicker = ({ departments, value, onChange, disabled = false, error }) => {
  const toggle = (id) => onChange(value.includes(id) ? value.filter((x) => x !== id) : [...value, id]);
  return (
    <fieldset className="mb-qm-4" disabled={disabled}>
      <legend className="mb-1 text-sm font-semibold">Departments <span className="text-qm-danger" aria-hidden="true">*</span></legend>
      {departments.length === 0 ? (
        <p className="text-sm text-qm-muted-text">No departments available. Create or join a department first.</p>
      ) : (
        departments.map((d) => (
          <label key={d.id} className="mr-qm-4 inline-flex items-center gap-2 py-1">
            <input type="checkbox" checked={value.includes(d.id)} onChange={() => toggle(d.id)} className="h-4 w-4" />
            {d.name}
          </label>
        ))
      )}
      {error && <p role="alert" className="mt-1 text-sm font-semibold text-qm-danger">{error}</p>}
    </fieldset>
  );
};
export default LearningDepartmentPicker;
