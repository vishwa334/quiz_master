import React from "react";

const EmptyState = ({ title, text, action }) => (
  <div className="rounded-qm border border-dashed border-qm-border bg-qm-surface p-qm-8 text-center">
    <h2 className="text-lg font-semibold text-qm-text">{title}</h2>
    {text && <p className="mx-auto mt-2 max-w-md text-qm-muted-text">{text}</p>}
    {action && <div className="mt-qm-4">{action}</div>}
  </div>
);
export default EmptyState;
