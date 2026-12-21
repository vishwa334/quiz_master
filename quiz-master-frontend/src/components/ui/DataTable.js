import React from "react";
import Button from "./Button";
import EmptyState from "./EmptyState";

/**
 * Shared table with cursor-based "Load more".
 * columns: [{ key, header, render?(row) }]; the parent owns the rows and the cursor (nextCursor present = hasMore).
 */
// On small screens the first column stays visible while the table scrolls sideways.
const STICKY_HEAD = "sticky left-0 z-10 bg-slate-100 md:static";
const STICKY_CELL = "sticky left-0 z-10 bg-qm-surface md:static";

// The actions column stays pinned to the right edge while the rest scrolls, so it is never cut off on a narrower window
// (same need as the Members page in Phase 3); long text in other columns wraps instead of widening the table.
const isActions = (c) => c.key === "actions";
const PIN_HEAD = "sticky right-0 z-10 bg-slate-100 whitespace-nowrap shadow-[-6px_0_6px_-6px_rgba(15,23,42,0.18)]";
const PIN_CELL = "sticky right-0 z-10 bg-qm-surface whitespace-nowrap shadow-[-6px_0_6px_-6px_rgba(15,23,42,0.18)]";

const DataTable = ({ columns, rows, getRowId, loading = false, hasMore = false, onLoadMore, emptyTitle = "Nothing here yet", emptyText, emptyAction, caption, stickyFirst = false }) => {
  if (!loading && (!rows || rows.length === 0)) return <EmptyState title={emptyTitle} text={emptyText} action={emptyAction} />;
  return (
    <div>
      <div className="overflow-x-auto rounded-qm border border-qm-border bg-qm-surface shadow-qm-sm">
        <table className="min-w-full text-left text-sm">
          {caption && <caption className="sr-only">{caption}</caption>}
          <thead className="bg-slate-100 text-qm-text">
            <tr>
              {columns.map((c, i) => (
                <th key={c.key} scope="col" className={`px-qm-4 py-qm-3 font-semibold ${stickyFirst && i === 0 ? STICKY_HEAD : ""} ${isActions(c) ? PIN_HEAD : ""}`}>{c.header}</th>
              ))}
            </tr>
          </thead>
          <tbody>
            {(rows || []).map((row, i) => (
              <tr key={getRowId ? getRowId(row) : i} className="border-t border-qm-border">
                {columns.map((c, ci) => (
                  <td key={c.key} className={`px-qm-4 py-qm-3 align-top ${stickyFirst && ci === 0 ? STICKY_CELL : ""} ${isActions(c) ? PIN_CELL : "max-w-md break-words"}`}>{c.render ? c.render(row) : row[c.key]}</td>
                ))}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <div className="mt-qm-4 flex justify-center" aria-live="polite">
        {loading && <span className="text-qm-muted-text">Loading...</span>}
        {!loading && hasMore && <Button variant="secondary" onClick={onLoadMore}>Load more</Button>}
      </div>
    </div>
  );
};
export default DataTable;
