import React, { useEffect, useRef, useState } from "react";
import Button from "./Button";

/**
 * Compact "Actions" dropdown for table rows, so wide tables never clip their buttons.
 * Each action: {key, label, onClick, danger?, disabled?, ariaLabel?}. Renders "-" when there are none.
 * Keyboard: Enter/Space opens, arrows move, Esc closes and returns focus.
 */
const ActionMenu = ({ actions, label, buttonText = "Actions", variant = "secondary" }) => {
  const [open, setOpen] = useState(false);
  const wrap = useRef(null);
  const trigger = useRef(null);
  const items = useRef([]);

  useEffect(() => {
    if (!open) return undefined;
    const onDoc = (e) => { if (wrap.current && !wrap.current.contains(e.target)) setOpen(false); };
    document.addEventListener("mousedown", onDoc);
    const first = items.current.find((el) => el && !el.disabled);
    if (first) first.focus();
    return () => document.removeEventListener("mousedown", onDoc);
  }, [open]);

  if (!actions || actions.length === 0) return <span className="text-qm-muted-text">-</span>;

  const close = () => { setOpen(false); if (trigger.current) trigger.current.focus(); };
  const onKey = (e) => {
    const list = items.current.filter((el) => el && !el.disabled);
    const i = list.indexOf(document.activeElement);
    if (e.key === "Escape") { e.preventDefault(); close(); }
    else if (e.key === "ArrowDown") { e.preventDefault(); (list[i + 1] || list[0])?.focus(); }
    else if (e.key === "ArrowUp") { e.preventDefault(); (list[i - 1] || list[list.length - 1])?.focus(); }
    else if (e.key === "Tab") setOpen(false);
  };

  return (
    <div className="relative inline-block" ref={wrap} onKeyDown={onKey}>
      <Button ref={trigger} size="sm" variant={variant} aria-haspopup="menu" aria-expanded={open} aria-label={label} onClick={() => setOpen((o) => !o)}>
        {buttonText} ▾
      </Button>
      {open && (
        <div role="menu" aria-label={label} className="absolute right-0 z-20 mt-1 min-w-[11rem] rounded-qm bg-qm-surface py-1 shadow-qm-md border border-slate-200">
          {actions.map((a, idx) => (
            <button
              key={a.key}
              ref={(el) => { items.current[idx] = el; }}
              type="button"
              role="menuitem"
              disabled={a.disabled}
              aria-label={a.ariaLabel}
              onClick={() => { setOpen(false); a.onClick && a.onClick(); }}
              className={`block w-full px-3 py-2 text-left text-sm hover:bg-slate-100 focus:bg-slate-100 focus:outline-none disabled:opacity-50 ${a.danger ? "text-qm-danger" : "text-qm-text"}`}
            >
              {a.label}
            </button>
          ))}
        </div>
      )}
    </div>
  );
};
export default ActionMenu;
