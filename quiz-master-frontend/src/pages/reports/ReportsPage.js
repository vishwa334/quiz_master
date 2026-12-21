import React, { useEffect, useMemo, useState } from "react";
import { Link, useParams, useSearchParams } from "react-router-dom";
import { toast } from "react-toastify";
import PageHeader from "../../components/ui/PageHeader";
import Button from "../../components/ui/Button";
import CollectionView from "../../components/ui/CollectionView";
import LoadingBlock from "../../components/ui/LoadingBlock";
import EmptyState from "../../components/ui/EmptyState";
import ExportMenu from "../../components/analytics/ExportMenu";
import ReportFilters from "../../components/analytics/ReportFilters";
import analyticsServices from "../../services/analyticsServices";
import useCursorList from "../../lib/useCursorList";
import useDebounced from "../../lib/useDebounced";
import useSession from "../../lib/useSession";
import useDepartmentOptions from "../../lib/useDepartmentOptions";
import useCategoryOptions from "../../lib/useCategoryOptions";
import { saveBlob } from "../../lib/download";
import { activeFilters, apiMessage, DEPENDENT_FILTERS, FILTER_ORDER, filtersFromQuery, FORMATS, formatCell, rowsToItems } from "../../lib/reportRules";
import usePageMeta from "../../lib/usePageMeta";

const useCatalog = () => {
  const [state, setState] = useState({ loading: true, error: null, entries: [] });
  const [tick, setTick] = useState(0);
  useEffect(() => {
    let live = true;
    setState((s) => ({ ...s, loading: true, error: null }));
    analyticsServices.listReports()
      .then((entries) => live && setState({ loading: false, error: null, entries: entries || [] }))
      .catch((e) => live && setState({ loading: false, error: apiMessage(e, "Could not load the reports."), entries: [] }));
    return () => { live = false; };
  }, [tick]);
  return { ...state, retry: () => setTick((t) => t + 1) };
};

/** Report catalog: the reports the signed-in role may run. */
export const ReportCatalogPage = () => {
  usePageMeta("Reports");
  const { loading, error, entries, retry } = useCatalog();
  const columns = [
    { key: "title", header: "Report", render: (r) => <Link to={`/reports/${r.key}`} className="font-semibold text-qm-primary">{r.title}</Link> },
    { key: "description", header: "What it shows", render: (r) => r.description || "-" },
    { key: "open", header: "Open", render: (r) => <Button size="sm" variant="secondary" to={`/reports/${r.key}`} aria-label={`Open ${r.title}`}>Open</Button> },
  ];
  return (
    <div>
      <PageHeader title="Reports" subtitle="Pick a report, narrow it with filters, then view it here or download it." actions={<Button variant="secondary" to="/exports">My exports</Button>} />
      <LoadingBlock loading={loading} error={error} onRetry={retry}>
        <CollectionView storageKey="reports-catalog" caption="Reports" columns={columns} items={entries} getKey={(r) => r.key} emptyTitle="No reports for your role" emptyText="Ask your administrator if you expected to see some." />
      </LoadingBlock>
    </div>
  );
};

/** One report: filters, cursor-paged results and the Export menu (a small export downloads at once; a big one is prepared in the background). */
export const ReportPage = () => {
  const { key } = useParams();
  const { roleKey } = useSession();
  const { loading: catLoading, error: catError, entries, retry } = useCatalog();
  const entry = useMemo(() => entries.find((e) => e.key === key) || null, [entries, key]);
  usePageMeta(entry ? entry.title : "Report");

  // The filters live in the address (?from=2026-12-01&quizId=7&l.quizId=Maths), so a report can be bookmarked,
  // the back button steps through filter changes, and a reload restores them with the names shown in the pickers.
  const [searchParams, setSearchParams] = useSearchParams();
  const queryText = searchParams.toString();
  const { values: draft, labels } = useMemo(() => {
    const allowed = entry ? FILTER_ORDER.filter((f) => (entry.filters || []).includes(f)) : FILTER_ORDER;
    return filtersFromQuery(new URLSearchParams(queryText), allowed);
  }, [queryText, entry]);
  const applied = useDebounced(draft);
  const errors = {};
  if (draft.from && draft.to && draft.from > draft.to) errors.to = "The end date must not be before the start date.";
  const valid = Object.keys(errors).length === 0;
  const appliedValid = !(applied.from && applied.to && applied.from > applied.to);
  const filters = useMemo(() => activeFilters(applied), [applied]);

  const usesDepartment = !!entry && (entry.filters || []).includes("departmentId") && roleKey !== "PLATFORM_ADMIN";
  const usesCategory = !!entry && (entry.filters || []).includes("categoryId");
  const { departments } = useDepartmentOptions(usesDepartment);
  const { options: categories } = useCategoryOptions({ enabled: usesCategory });

  const fetcher = useMemo(
    () => (params) => analyticsServices.getReport(key, params).then((p) => ({ items: rowsToItems(entry.columns, p.rows), nextCursor: p.nextCursor })),
    [key, entry]
  );
  const list = useCursorList(fetcher, filters, { limit: 50, enabled: !!entry && appliedValid });

  const [exporting, setExporting] = useState(false);
  const [queued, setQueued] = useState(null);
  const [exportError, setExportError] = useState(null);

  const doExport = async (formatId) => {
    setExporting(true);
    setExportError(null);
    setQueued(null);
    try {
      const out = await analyticsServices.exportReport(key, formatId, activeFilters(draft));
      if (out.status === 202) {
        setQueued(out.json || {});
        toast.info(
          <span>Your report is large, so it is being prepared. <Link to="/exports" className="font-semibold underline">Open My exports</Link> to download it when it is ready.</span>,
          { position: "top-center", autoClose: 8000 }
        );
      } else {
        const ext = (FORMATS.find((f) => f.id === formatId) || {}).ext || formatId;
        saveBlob(out.blob, out.fileName || `${key}.${ext}`);
        toast.success("Your report was downloaded.", { position: "top-center" });
      }
    } catch (e) {
      const message = apiMessage(e, "Could not export the report.");
      setExportError(message);
      toast.error(message, { position: "top-center" });
    } finally {
      setExporting(false);
    }
  };

  const columns = useMemo(
    () => ((entry && entry.columns) || []).map((c) => ({ key: c.key, header: c.label, render: (r) => formatCell(r[c.key], c.type) })),
    [entry]
  );

  if (catLoading || catError) return <LoadingBlock loading={catLoading} error={catError} onRetry={retry} />;
  if (!entry) {
    return (
      <EmptyState
        title="Your role cannot open this report"
        text="Pick one of the reports available to you."
        action={<Button to="/reports">Back to reports</Button>}
      />
    );
  }

  const change = (name, value, label) => {
    const next = new URLSearchParams(searchParams);
    const put = (n, v, l) => {
      if (v) { next.set(n, v); if (l) next.set(`l.${n}`, l); else next.delete(`l.${n}`); } else { next.delete(n); next.delete(`l.${n}`); }
    };
    put(name, value, label);
    if (name === "organisationId") DEPENDENT_FILTERS.forEach((n) => put(n, ""));
    setSearchParams(next);
  };
  const clearAll = () => setSearchParams(new URLSearchParams());
  return (
    <div>
      <PageHeader
        title={entry.title}
        subtitle={entry.description}
        actions={
          <>
            <Button variant="secondary" to="/reports">All reports</Button>
            <Button variant="secondary" to="/exports">My exports</Button>
            <ExportMenu onExport={doExport} busy={exporting} disabled={!valid || !appliedValid} />
          </>
        }
      />
      {queued && (
        <p role="status" className="mb-qm-4 rounded-qm border border-indigo-200 bg-indigo-50 p-qm-3 text-indigo-900">
          Your report is large, so it is being prepared in the background. <Link to="/exports" className="font-semibold underline">Open My exports</Link> to download it when it is ready.
        </p>
      )}
      {exportError && <p role="alert" className="mb-qm-4 font-semibold text-qm-danger">{exportError}</p>}
      <ReportFilters entry={entry} values={draft} labels={labels} roleKey={roleKey} onChange={change} errors={errors} departments={departments} categories={categories} onClear={Object.keys(activeFilters(draft)).length ? clearAll : undefined} />
      <CollectionView
        storageKey={`report-${key}`}
        caption={entry.title}
        columns={columns}
        items={list.items}
        getKey={(r) => r._row}
        loading={list.loading}
        error={list.error}
        hasMore={list.hasMore}
        onLoadMore={list.loadMore}
        emptyTitle="No rows for these filters"
        emptyText="Widen the dates or clear a filter."
      />
    </div>
  );
};
export default ReportCatalogPage;
