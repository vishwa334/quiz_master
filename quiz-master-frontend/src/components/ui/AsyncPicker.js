import React, { useCallback, useEffect, useId, useRef, useState } from "react";
import cx from "./cx";
import useDebounced from "../../lib/useDebounced";

const INPUT = "block w-full rounded-qm border border-slate-400 bg-qm-surface px-3 py-2 pr-9 text-qm-text placeholder:text-slate-500 focus:border-qm-primary";

/**
 * A searchable pick list that loads its options from the server page by page.
 *  - `value` is the chosen {id, label} or null; `onChange(item | null)`.
 *  - `fetchPage({ q, cursor, limit })` resolves to {items: [{id, label, detail}], nextCursor}.
 *  - `minChars`: nothing is requested until the search text has this many letters.
 * Keyboard: Down/Up move, Enter picks, Escape closes. "Load more" follows the cursor.
 */
const AsyncPicker = ({ label, value, onChange, fetchPage, minChars = 0, placeholder = "Search", limit = 20, className, error, disabled = false }) => {
  const uid = useId().replace(/:/g, "");
  const inputId = `ap${uid}`;
  const listId = `${inputId}-list`;
  const wrap = useRef(null);
  const [open, setOpen] = useState(false);
  const [editing, setEditing] = useState(false);
  const [text, setText] = useState("");
  const q = useDebounced(text.trim());
  const [items, setItems] = useState([]);
  const [nextCursor, setNextCursor] = useState(null);
  const [loading, setLoading] = useState(false);
  const [problem, setProblem] = useState(null);
  const [active, setActive] = useState(-1);
  const ticket = useRef(0);
  const fetchRef = useRef(fetchPage);
  fetchRef.current = fetchPage;
  const tooShort = q.length < minChars;
  const typedShort = text.trim().length < minChars;

  const load = useCallback(async (cursor, append) => {
    const mine = ++ticket.current;
    setLoading(true);
    setProblem(null);
    try {
      const page = await fetchRef.current({ q, cursor, limit });
      if (mine !== ticket.current) return;
      setItems((old) => (append ? [...old, ...(page.items || [])] : page.items || []));
      setNextCursor(page.nextCursor === undefined ? null : page.nextCursor);
      if (!append) setActive(-1);
    } catch (e) {
      if (mine !== ticket.current) return;
      setProblem((e && e.api && e.api.message) || "Could not load the list. Try again.");
    } finally {
      if (mine === ticket.current) setLoading(false);
    }
  }, [q, limit]);

  useEffect(() => {
    if (!open) return;
    if (tooShort) {
      ticket.current += 1;
      setItems([]);
      setNextCursor(null);
      setLoading(false);
      return;
    }
    load(null, false);
  }, [open, tooShort, load]);

  const close = () => { setOpen(false); setEditing(false); setText(""); };
  const pick = (item) => { onChange(item ? { id: item.id, label: item.label } : null); close(); };
  const onKey = (e) => {
    if (e.key === "ArrowDown") {
      e.preventDefault();
      if (!open) setOpen(true);
      else setActive((a) => Math.min(a + 1, items.length - 1));
    } else if (e.key === "ArrowUp") {
      e.preventDefault();
      setActive((a) => Math.max(a - 1, 0));
    } else if (e.key === "Enter") {
      if (open && active >= 0 && items[active]) { e.preventDefault(); pick(items[active]); }
      else if (open) e.preventDefault();
    } else if (e.key === "Escape") {
      if (open) { e.preventDefault(); close(); }
    }
  };
  const onBlur = (e) => {
    if (wrap.current && e.relatedTarget && wrap.current.contains(e.relatedTarget)) return;
    close();
  };

  const shown = editing ? text : (value ? value.label : "");
  const optionId = (i) => `${inputId}-o${i}`;
  return (
    <div className={cx("relative", className)} ref={wrap} onBlur={onBlur}>
      <label htmlFor={inputId} className="mb-1 block text-sm font-semibold text-qm-text">{label}</label>
      <div className="relative">
        <input
          id={inputId}
          type="text"
          role="combobox"
          autoComplete="off"
          aria-expanded={open}
          aria-controls={listId}
          aria-autocomplete="list"
          aria-activedescendant={open && active >= 0 ? optionId(active) : undefined}
          aria-invalid={error ? "true" : undefined}
          className={INPUT}
          placeholder={value ? undefined : placeholder}
          value={shown}
          disabled={disabled}
          onFocus={() => setOpen(true)}
          onClick={() => setOpen(true)}
          onChange={(e) => { setEditing(true); setText(e.target.value); setOpen(true); }}
          onKeyDown={onKey}
        />
        {value && !disabled && (
          <button type="button" aria-label={`Clear ${label}`} onClick={() => { pick(null); }} className="absolute inset-y-0 right-0 flex w-9 items-center justify-center text-lg text-qm-muted-text hover:text-qm-text">
            <span aria-hidden="true">&times;</span>
          </button>
        )}
      </div>
      {open && (
        <div className="absolute z-30 mt-1 max-h-72 w-full min-w-[14rem] overflow-auto rounded-qm border border-qm-border bg-qm-surface shadow-lg">
          <ul id={listId} role="listbox" aria-label={label} className="m-0 list-none p-0">
            {items.map((it, i) => (
              <li
                key={it.id}
                id={optionId(i)}
                role="option"
                aria-selected={value ? String(value.id) === String(it.id) : false}
                onMouseDown={(e) => e.preventDefault()}
                onClick={() => pick(it)}
                className={cx("cursor-pointer px-3 py-2", i === active ? "bg-indigo-50" : "hover:bg-slate-100")}
              >
                <span className="block font-semibold text-qm-text">{it.label}</span>
                {it.detail && <span className="block text-sm text-qm-muted-text">{it.detail}</span>}
              </li>
            ))}
          </ul>
          {typedShort && <p className="m-0 px-3 py-2 text-sm text-qm-muted-text">Type at least {minChars} letters to search.</p>}
          {!typedShort && loading && <p role="status" className="m-0 px-3 py-2 text-sm text-qm-muted-text">Loading...</p>}
          {!typedShort && !loading && !problem && items.length === 0 && !tooShort && <p className="m-0 px-3 py-2 text-sm text-qm-muted-text">No matches.</p>}
          {problem && <p role="alert" className="m-0 px-3 py-2 text-sm font-semibold text-qm-danger">{problem}</p>}
          {nextCursor !== null && !loading && (
            <button type="button" onMouseDown={(e) => e.preventDefault()} onClick={() => load(nextCursor, true)} className="block w-full border-t border-qm-border px-3 py-2 text-left text-sm font-semibold text-qm-primary hover:bg-indigo-50">
              Load more
            </button>
          )}
        </div>
      )}
      {error && <p role="alert" className="mt-1 text-sm font-semibold text-qm-danger">{error}</p>}
    </div>
  );
};
export default AsyncPicker;
