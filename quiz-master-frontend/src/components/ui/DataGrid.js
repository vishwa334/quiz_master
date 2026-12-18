import React from "react";
import Button from "./Button";
import EmptyState from "./EmptyState";

/** Cursor-paged grid of cards (same "Load more" behaviour as DataTable). */
const DataGrid = ({ items, getId, renderItem, loading, error, hasMore, onLoadMore, emptyTitle = "Nothing here yet", emptyText, emptyAction, className = "grid-cols-2 sm:grid-cols-3 md:grid-cols-4" }) => {
  if (error) return <p role="alert" className="font-semibold text-qm-danger">{error}</p>;
  if (!loading && (!items || items.length === 0)) return <EmptyState title={emptyTitle} text={emptyText} action={emptyAction} />;
  return (
    <div>
      <ul className={`grid gap-qm-3 ${className}`}>
        {items.map((it) => <li key={getId(it)}>{renderItem(it)}</li>)}
      </ul>
      <div className="mt-qm-4 flex justify-center" aria-live="polite">
        {loading && <span className="text-qm-muted-text">Loading...</span>}
        {!loading && hasMore && <Button variant="secondary" onClick={onLoadMore}>Load more</Button>}
      </div>
    </div>
  );
};
export default DataGrid;
