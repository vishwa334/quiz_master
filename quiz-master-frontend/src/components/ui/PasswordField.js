import React, { useId, useState } from "react";
import FormField from "./FormField";

/** Password input with a show/hide toggle, built on FormField. */
const PasswordField = ({ label, error, hint, required, id, ...rest }) => {
  const auto = useId();
  const fieldId = id || `p${auto.replace(/:/g, "")}`;
  const [shown, setShown] = useState(false);
  return (
    <FormField label={label} error={error} hint={hint} required={required} id={fieldId}>
      <div className="flex">
        <input
          id={fieldId}
          type={shown ? "text" : "password"}
          required={required}
          aria-invalid={error ? "true" : undefined}
          className={`block w-full rounded-l-qm border bg-qm-surface px-3 py-2 text-qm-text ${error ? "border-qm-danger" : "border-slate-400"}`}
          {...rest}
        />
        <button
          type="button"
          onClick={() => setShown((s) => !s)}
          aria-pressed={shown}
          className="rounded-r-qm border border-l-0 border-slate-400 bg-slate-100 px-3 text-sm font-semibold text-qm-text hover:bg-slate-200"
        >
          {shown ? "Hide" : "Show"}
        </button>
      </div>
    </FormField>
  );
};
export default PasswordField;
