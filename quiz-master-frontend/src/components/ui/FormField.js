import React, { useId } from "react";
import cx from "./cx";

const INPUT = "block w-full rounded-qm border bg-qm-surface px-3 py-2 text-qm-text placeholder:text-slate-500 focus:border-qm-primary-600";

/**
 * Label + control + hint + error, wired with aria. Renders an input by default; pass as="select" | "textarea",
 (children are then the options), or pass children to a plain field to render your own control (give it the id from `id`).
 */
const FormField = ({ label, error, hint, required, as: Control = "input", id, className, children, ...rest }) => {
  const auto = useId();
  const fieldId = id || `f${auto.replace(/:/g, "")}`;
  const describedBy = [error && `${fieldId}-err`, hint && `${fieldId}-hint`].filter(Boolean).join(" ") || undefined;
  return (
    <div className={cx("mb-qm-4", className)}>
      <label htmlFor={fieldId} className="mb-1 block text-sm font-semibold text-qm-text">
        {label}
        {required && <span className="text-qm-danger" aria-hidden="true"> *</span>}
      </label>
      {(children && Control === "input") ? children : (
        <Control
          id={fieldId}
          required={required}
          aria-invalid={error ? "true" : undefined}
          aria-describedby={describedBy}
          className={cx(INPUT, error ? "border-qm-danger" : "border-slate-400")}
          {...rest}
        >
          {Control === "input" ? undefined : children}
        </Control>
      )}
      {hint && <p id={`${fieldId}-hint`} className="mt-1 text-sm text-qm-muted-text">{hint}</p>}
      {error && <p id={`${fieldId}-err`} role="alert" className="mt-1 text-sm font-semibold text-qm-danger">{error}</p>}
    </div>
  );
};
export default FormField;
