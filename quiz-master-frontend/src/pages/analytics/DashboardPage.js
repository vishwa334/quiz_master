import React, { useCallback, useEffect, useState } from "react";
import { Navigate, useNavigate, useParams, useSearchParams } from "react-router-dom";
import { toast } from "react-toastify";
import PageHeader from "../../components/ui/PageHeader";
import Button from "../../components/ui/Button";
import FormField from "../../components/ui/FormField";
import Tabs from "../../components/ui/Tabs";
import LoadingBlock from "../../components/ui/LoadingBlock";
import EmptyState from "../../components/ui/EmptyState";
import DashboardView from "../../components/analytics/DashboardView";
import analyticsServices from "../../services/analyticsServices";
import { apiMessage, DASHBOARD_LABELS } from "../../lib/reportRules";
import usePageMeta from "../../lib/usePageMeta";

export const PERIODS = [
  { days: 7, label: "Last 7 days" },
  { days: 30, label: "Last 30 days" },
  { days: 90, label: "Last 90 days" },
  { days: 365, label: "Last 12 months" },
];

/**
 * Dashboard with charts for the signed-in role (platform admin, college admin, teacher, creator) plus "My results" for everyone.
 * The server decides which dashboards the person may open; this page only shows those (GET /api/dashboards).
 */
const DashboardPage = () => {
  usePageMeta("Dashboard and charts");
  const { type } = useParams();
  const navigate = useNavigate();
  const [params, setParams] = useSearchParams();
  const days = Number(params.get("days")) || 30;
  const [available, setAvailable] = useState(null);
  const [availError, setAvailError] = useState(null);
  const [state, setState] = useState({ loading: false, error: null, data: null });
  const [refreshing, setRefreshing] = useState(false);

  useEffect(() => {
    let live = true;
    analyticsServices.listDashboards().then((l) => live && setAvailable(l || [])).catch((e) => live && setAvailError(apiMessage(e, "Could not load your dashboards.")));
    return () => { live = false; };
  }, []);

  const allowed = !!available && !!type && available.some((a) => a.type === type);

  const load = useCallback(async (refresh = false) => {
    if (!type) return;
    if (refresh) setRefreshing(true);
    else setState((s) => ({ ...s, loading: true, error: null }));
    try {
      const data = await analyticsServices.getDashboard(type, { days, refresh });
      setState({ loading: false, error: null, data });
      if (refresh) toast.success("Numbers refreshed.", { position: "top-center" });
    } catch (e) {
      const message = apiMessage(e, "Could not load the dashboard.");
      if (refresh) toast.error(message, { position: "top-center" });
      else setState({ loading: false, error: message, data: null });
    } finally {
      setRefreshing(false);
    }
  }, [type, days]);

  useEffect(() => {
    if (allowed) load(false);
  }, [allowed, load]);

  if (availError) return <LoadingBlock error={availError} onRetry={() => window.location.reload()} />;
  if (!available) return <LoadingBlock loading />;
  if (available.length === 0) return <EmptyState title="No dashboards for your role" text="Ask your administrator if you expected to see one." />;
  if (!type) return <Navigate to={`/analytics/${available[0].type}`} replace />;

  const data = state.data;
  const setDays = (d) => setParams({ days: String(d) }, { replace: true });
  const tabs = available.map((a) => ({ id: a.type, label: DASHBOARD_LABELS[a.type] || a.title }));

  return (
    <div>
      <PageHeader
        title={allowed ? (data && data.title) || (available.find((a) => a.type === type) || {}).title || "Dashboard" : "Dashboard"}
        subtitle={data ? `${data.from} to ${data.to}` : "Numbers and charts for the period you choose."}
        actions={allowed ? <Button variant="secondary" loading={refreshing} onClick={() => load(true)}>Refresh</Button> : null}
      />
      {available.length > 1 && <Tabs label="Dashboards" tabs={tabs} value={type} onChange={(id) => navigate(`/analytics/${id}?days=${days}`)} />}
      {!allowed ? (
        <div role="alert" className="rounded-qm border border-red-200 bg-red-50 p-qm-4 text-red-900">
          <p className="font-semibold">Your role cannot open this dashboard.</p>
          <Button className="mt-2" variant="secondary" to={`/analytics/${available[0].type}`}>Go to my dashboard</Button>
        </div>
      ) : (
        <>
          <div className="mb-qm-4 flex flex-wrap items-end justify-between gap-qm-3">
            <FormField as="select" className="!mb-0" label="Period" value={PERIODS.some((p) => p.days === days) ? days : ""} onChange={(e) => setDays(Number(e.target.value))}>
              {!PERIODS.some((p) => p.days === days) && <option value="">{`Last ${days} days`}</option>}
              {PERIODS.map((p) => <option key={p.days} value={p.days}>{p.label}</option>)}
            </FormField>
            {data && (
              <p className="text-sm text-qm-muted-text" role="status">
                Updated {data.updatedAtIst ? `${data.updatedAtIst} IST` : data.updatedAt}.
                {data.cached ? " These numbers are kept for a few minutes; press Refresh for the latest." : " These are the latest numbers."}
              </p>
            )}
          </div>
          <LoadingBlock loading={state.loading && !data} error={state.error} onRetry={() => load(false)}>
            {data && <DashboardView dashboard={data} />}
          </LoadingBlock>
        </>
      )}
    </div>
  );
};
export default DashboardPage;
