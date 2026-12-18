import React from "react";

const PageHeader = ({ title, subtitle, actions }) => (
  <div className="mb-qm-6 flex flex-wrap items-start justify-between gap-qm-4">
    <div>
      <h1 className="text-2xl font-bold text-qm-text">{title}</h1>
      {subtitle && <p className="mt-1 text-qm-muted-text">{subtitle}</p>}
    </div>
    {actions && <div className="flex flex-wrap gap-qm-2">{actions}</div>}
  </div>
);
export default PageHeader;
