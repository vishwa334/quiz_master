import React from "react";

/** Wrapper for the filter controls above a list; submits nothing, controls update the list as they change. */
const FilterBar = ({ label = "Filters", children }) => (
  <form role="search" aria-label={label} onSubmit={(e) => e.preventDefault()} className="mb-qm-4 flex flex-wrap items-end gap-qm-3 rounded-qm border border-qm-border bg-qm-surface p-qm-3">
    {children}
  </form>
);
export default FilterBar;
