import React, { useState } from "react";
import DataTable from "./DataTable";
import DataGrid from "./DataGrid";
import cx from "./cx";

const KEY_PREFIX = "qm.view.";
const VIEWS = [
  { id: "grid", label: "Grid" },
  { id: "table", label: "Table" },
];

const readView = (storageKey, fallback) => {
  try {
    const v = window.localStorage.getItem(KEY_PREFIX + storageKey);
    return v === "grid" || v === "table" ? v : fallback;
  } catch (e) {
    return fallback;
  }
};

/** Remembered Grid / Table choice for one page (localStorage `qm.view.<storageKey>`). */
export const useViewMode = (storageKey, defaultView = "table") => {
  const [view, setViewState] = useState(() => readView(storageKey, defaultView));
  const setView = (v) => {
    setViewState(v);
    try {
      window.localStorage.setItem(KEY_PREFIX + storageKey, v);
    } catch (e) {
      /* private mode: the choice just is not remembered */
    }
  };
  return [view, setView];
};

/** Segmented "Grid | Table" control. */
export const ViewToggle = ({ view, onChange, label = "View" }) => {
  const onKey = (e) => {
    if (e.key === "ArrowLeft" || e.key === "ArrowRight") {
      e.preventDefault();
      const next = view === "grid" ? "table" : "grid";
      onChange(next);
      const sib = e.currentTarget.parentElement.querySelector(`[data-view="${next}"]`);
      if (sib) sib.focus();
    }
  };
  return (
    <div role="group" aria-label={label} className="inline-flex overflow-hidden rounded-qm border border-qm-primary" onKeyDown={onKey}>
      {VIEWS.map((v) => (
        <button
          key={v.id}
          type="button"
          data-view={v.id}
          aria-pressed={view === v.id}
          onClick={() => onChange(v.id)}
          className={cx(
            "px-3 py-1.5 text-sm font-semibold font-heading transition-colors focus:outline-none focus-visible:ring-2 focus-visible:ring-qm-primary focus-visible:ring-offset-1",
            view === v.id ? "bg-qm-primary text-white" : "bg-qm-surface text-qm-primary hover:bg-indigo-50"
          )}
        >
          {v.label}
        </button>
      ))}
    </div>
  );
};

/** Card built from the table columns, so every collection has a Grid view without a bespoke card. */
const DefaultCard = ({ item, columns }) => {
  const select = columns.find((c) => c.key === "select");
  const actions = columns.find((c) => c.key === "actions");
  const rest = columns.filter((c) => c !== select && c !== actions);
  const [title, ...fields] = rest;
  const cell = (c) => (c.render ? c.render(item) : item[c.key]);
  return (
    <article className="flex h-full flex-col rounded-qm border border-qm-border bg-qm-surface p-qm-4 shadow-qm-sm transition-shadow hover:shadow-qm-md">
      <div className="flex items-start gap-qm-3">
        {select && <div className="pt-0.5">{cell(select)}</div>}
        {title && <div className="min-w-0 flex-1 break-words font-semibold text-qm-text">{cell(title)}</div>}
      </div>
      {fields.length > 0 && (
        <dl className="mt-qm-3 grid flex-1 grid-cols-[auto_1fr] gap-x-qm-3 gap-y-1 text-sm">
          {fields.map((c) => (
            <React.Fragment key={c.key}>
              <dt className="text-qm-muted-text">{c.header}</dt>
              <dd className="min-w-0 break-words text-qm-text">{cell(c)}</dd>
            </React.Fragment>
          ))}
        </dl>
      )}
      {actions && <div className="mt-qm-3 flex justify-end">{cell(actions)}</div>}
    </article>
  );
};

/**
 * The one component every collection page uses: Grid | Table toggle (remembered per page) over the same items.
 * columns: [{key, header, render?}] drive the table, and the default card when `renderCard` is not given
 * (first plain column = title, key "select" = checkbox, key "actions" = menu).
 * Cursor paging: parent owns items/hasMore/onLoadMore.
 */
const CollectionView = ({
  storageKey, items, columns, getKey, renderCard, loading = false, error, hasMore = false, onLoadMore,
  defaultView = "table", emptyTitle = "Nothing here yet", emptyText, emptyAction, caption, toolbar,
}) => {
  const [view, setView] = useViewMode(storageKey, defaultView);
  const rows = items || [];
  const showToggle = true;
  return (
    <section aria-label={caption || "Results"}>
      <div className="mb-qm-3 flex flex-wrap items-center justify-between gap-qm-3">
        <div className="min-w-0">{toolbar}</div>
        {showToggle && <ViewToggle view={view} onChange={setView} />}
      </div>
      {error && <p role="alert" className="mb-qm-3 font-semibold text-qm-danger">{error}</p>}
      {loading && rows.length === 0 ? (
        <p role="status" className="py-qm-6 text-center text-qm-muted-text">Loading...</p>
      ) : view === "grid" ? (
        <DataGrid
          items={rows}
          getId={getKey}
          renderItem={(it) => (renderCard ? renderCard(it) : <DefaultCard item={it} columns={columns} />)}
          loading={loading}
          hasMore={hasMore}
          onLoadMore={onLoadMore}
          emptyTitle={emptyTitle}
          emptyText={emptyText}
          emptyAction={emptyAction}
          className="grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 2xl:grid-cols-4"
        />
      ) : (
        <DataTable
          caption={caption}
          columns={columns}
          rows={rows}
          getRowId={getKey}
          loading={loading}
          hasMore={hasMore}
          onLoadMore={onLoadMore}
          emptyTitle={emptyTitle}
          emptyText={emptyText}
          emptyAction={emptyAction}
          stickyFirst
        />
      )}
    </section>
  );
};
export default CollectionView;
