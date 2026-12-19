import React from "react";
import ActionMenu from "../ui/ActionMenu";
import { FORMATS } from "../../lib/reportRules";

/** "Export" menu: CSV, Excel or PDF of the report as filtered on screen. */
const ExportMenu = ({ onExport, disabled = false, busy = false }) => (
  <ActionMenu
    label="Export report"
    buttonText={busy ? "Exporting..." : "Export"}
    variant="primary"
    actions={FORMATS.map((f) => ({ key: f.id, label: f.label, disabled: disabled || busy, ariaLabel: `Export as ${f.label}`, onClick: () => onExport(f.id) }))}
  />
);
export default ExportMenu;
