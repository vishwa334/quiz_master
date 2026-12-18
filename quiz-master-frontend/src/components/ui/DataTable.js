import React from "react";
import Button from "./Button";
import EmptyState from "./EmptyState";

/**
 * Shared table with cursor-based "Load more".
 * columns: [{ key, header, render?(row) }]; the parent owns the rows and the cursor (nextCursor present = hasMore).
 */
const DataTable = ({ columns, rows, getRowId, loading = false, hasMore = false, onLoadMore, emptyTitle = "Nothing here yet", emptyText, caption }) => {
  if (!loading && (!rows || rows.length === 0)) return <EmptyState title={emptyTitle} text={emptyText} />;
  return (
    <div>
      <div className="overflow-x-auto rounded-qm border border-qm-border bg-qm-surface shadow-qm-sm">
        <table className="min-w-full text-left text-sm">
          {caption && <caption className="sr-only">{caption}</caption>}
          <thead className="bg-slate-100 text-qm-text">
            <tr>
              {columns.map((c) => (
                <th key={c.key} scope="col" className="px-qm-4 py-qm-3 font-semibold">{c.header}</th>
              ))}
            </tr>
          </thead>
          <tbody>
            {(rows || []).map((row, i) => (
              <tr key={getRowId ? getRowId(row) : i} className="border-t border-qm-border">
                {columns.map((c) => (
                  <td key={c.key} className="px-qm-4 py-qm-3 align-top">{c.render ? c.render(row) : row[c.key]}</td>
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
