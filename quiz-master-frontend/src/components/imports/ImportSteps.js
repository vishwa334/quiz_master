import React from "react";
import cx from "../ui/cx";

const STEPS = ["Template", "Upload", "Preview", "Import", "Credentials"];

/** Progress indicator of the import wizard. `current` is 1-5. */
const ImportSteps = ({ current }) => (
  <ol aria-label="Import steps" className="mb-qm-6 flex flex-wrap gap-qm-2">
    {STEPS.map((label, i) => {
      const n = i + 1;
      const state = n < current ? "done" : n === current ? "current" : "todo";
      return (
        <li
          key={label}
          aria-current={state === "current" ? "step" : undefined}
          className={cx(
            "rounded-full px-3 py-1 text-sm font-semibold",
            state === "current" && "bg-qm-primary text-white",
            state === "done" && "bg-green-100 text-green-900",
            state === "todo" && "bg-slate-100 text-slate-700"
          )}
        >
          {n}. {label}{state === "done" ? " (done)" : ""}
        </li>
      );
    })}
  </ol>
);
export default ImportSteps;
