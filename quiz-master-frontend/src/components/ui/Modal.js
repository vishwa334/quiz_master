import React, { useEffect, useRef } from "react";
import cx from "./cx";

/**
 * Accessible dialog shell: Esc closes (unless `dismissible` is false), focus moves in and returns on close.
 * `wide` for large content (media library, preview).
 */
const Modal = ({ open, title, onClose, dismissible = true, wide = false, footer, children, labelledBy = "qm-modal-title" }) => {
  const ref = useRef(null);
  useEffect(() => {
    if (!open) return undefined;
    const previous = document.activeElement;
    if (ref.current) ref.current.focus();
    const onKey = (e) => {
      if (e.key === "Escape" && dismissible && onClose) onClose();
    };
    document.addEventListener("keydown", onKey);
    return () => {
      document.removeEventListener("keydown", onKey);
      if (previous && previous.focus) previous.focus();
    };
  }, [open, dismissible, onClose]);
  if (!open) return null;
  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/50 p-qm-4">
      <div
        ref={ref}
        tabIndex={-1}
        role="dialog"
        aria-modal="true"
        aria-labelledby={labelledBy}
        className={cx("flex max-h-[90vh] w-full flex-col rounded-qm bg-qm-surface shadow-qm-md", wide ? "max-w-5xl" : "max-w-lg")}
      >
        <div className="flex items-start justify-between gap-qm-4 border-b border-qm-border p-qm-4">
          <h2 id={labelledBy} className="text-lg font-bold">{title}</h2>
          {dismissible && onClose && (
            <button type="button" className="rounded-qm px-2 py-1 text-sm font-semibold hover:bg-slate-100" onClick={onClose} aria-label="Close dialog">Close</button>
          )}
        </div>
        <div className="overflow-y-auto p-qm-4">{children}</div>
        {footer && <div className="flex justify-end gap-qm-2 border-t border-qm-border p-qm-4">{footer}</div>}
      </div>
    </div>
  );
};
export default Modal;
