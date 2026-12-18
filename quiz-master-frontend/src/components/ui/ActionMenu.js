import React from "react";
import Button from "./Button";

/** Row of small buttons; each action: {key, label, onClick, danger?, disabled?}. Renders nothing when there are none. */
const ActionMenu = ({ actions, label }) => {
  if (!actions || actions.length === 0) return <span className="text-qm-muted-text">-</span>;
  return (
    <div className="flex flex-wrap gap-qm-1" role="group" aria-label={label}>
      {actions.map((a) => (
        <Button key={a.key} size="sm" variant={a.danger ? "danger" : "secondary"} disabled={a.disabled} onClick={a.onClick} aria-label={a.ariaLabel}>
          {a.label}
        </Button>
      ))}
    </div>
  );
};
export default ActionMenu;
