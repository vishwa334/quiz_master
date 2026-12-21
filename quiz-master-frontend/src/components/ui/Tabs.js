import React from "react";
import cx from "./cx";

/**
 * Accessible tab strip (role=tablist, arrow keys). tabs: [{id, label, count?, disabled?, title?}].
 * The caller renders the active panel; give it `id="panel-<tabId>"` and `role="tabpanel"` (or use TabPanel).
 */
const Tabs = ({ tabs, value, onChange, label = "Sections" }) => {
  const onKey = (e) => {
    if (e.key !== "ArrowRight" && e.key !== "ArrowLeft") return;
    e.preventDefault();
    const enabled = tabs.filter((t) => !t.disabled);
    const i = enabled.findIndex((t) => t.id === value);
    const next = enabled[(i + (e.key === "ArrowRight" ? 1 : -1) + enabled.length) % enabled.length];
    if (next) {
      onChange(next.id);
      const el = e.currentTarget.querySelector(`[data-tab="${next.id}"]`);
      if (el) el.focus();
    }
  };
  return (
    <div role="tablist" aria-label={label} onKeyDown={onKey} className="mb-qm-4 flex gap-1 overflow-x-auto overflow-y-hidden border-b border-qm-border">
      {tabs.map((t) => (
        <button
          key={t.id}
          type="button"
          role="tab"
          id={`tab-${t.id}`}
          data-tab={t.id}
          aria-selected={value === t.id}
          aria-controls={`panel-${t.id}`}
          tabIndex={value === t.id ? 0 : -1}
          disabled={t.disabled}
          title={t.title}
          onClick={() => onChange(t.id)}
          className={cx(
            "-mb-px whitespace-nowrap border-b-2 px-qm-4 py-qm-2 font-heading text-sm font-bold transition-colors",
            "focus:outline-none focus-visible:ring-2 focus-visible:ring-qm-primary-600",
            value === t.id ? "border-qm-primary text-qm-primary" : "border-transparent text-qm-muted-text hover:text-qm-text",
            t.disabled && "cursor-not-allowed opacity-50"
          )}
        >
          {t.label}
          {t.count != null && t.count > 0 && <span className="ml-2 rounded-full bg-red-100 px-2 py-0.5 text-xs font-bold text-red-900" aria-label={`${t.count} to fix`}>{t.count}</span>}
        </button>
      ))}
    </div>
  );
};
export const TabPanel = ({ id, children }) => (
  <div role="tabpanel" id={`panel-${id}`} aria-labelledby={`tab-${id}`}>{children}</div>
);
export default Tabs;
