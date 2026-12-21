import React, { useCallback, useEffect, useMemo, useState } from "react";
import PageHeader from "../../../components/ui/PageHeader";
import Card from "../../../components/ui/Card";
import Button from "../../../components/ui/Button";
import Badge from "../../../components/ui/Badge";
import FormField from "../../../components/ui/FormField";
import LoadingBlock from "../../../components/ui/LoadingBlock";
import SectionEditor from "../../../components/site/SectionEditor";
import siteContentServices from "../../../services/siteContentServices";
import { SITE_PAGES, findPage } from "../../../content/siteContentSchema";
import { fmtDate } from "../../../lib/format";
import usePageMeta from "../../../lib/usePageMeta";

/** Admin "Website content": choose a page, see its sections, edit one with draft / preview / publish / history. */
const WebsiteContentPage = () => {
  usePageMeta("Website content");
  const [pageKey, setPageKey] = useState(SITE_PAGES[0].key);
  const [views, setViews] = useState({});
  const [state, setState] = useState({ loading: true, error: null });
  const [editing, setEditing] = useState(null);
  const page = findPage(pageKey);

  const load = useCallback(async () => {
    setState({ loading: true, error: null });
    try {
      const data = await siteContentServices.getPage(pageKey);
      setViews(Object.fromEntries((data.sections || []).map((s) => [s.section, s])));
      setState({ loading: false, error: null });
    } catch (e) {
      setState({ loading: false, error: (e.api && e.api.message) || "Could not load this page's content." });
    }
  }, [pageKey]);

  useEffect(() => {
    setEditing(null);
    load();
  }, [load]);

  const allDrafts = useMemo(() => Object.fromEntries(Object.values(views).map((v) => [v.section, v.draft])), [views]);
  const onChanged = (view) => setViews((old) => ({ ...old, [view.section]: view }));
  const editingSection = editing && page.sections.find((s) => s.key === editing);

  return (
    <div>
      <PageHeader title="Website content" subtitle="Edit the public website. Changes stay in a draft until you publish them." />
      <Card className="mb-qm-6">
        <FormField as="select" label="Page" value={pageKey} onChange={(e) => setPageKey(e.target.value)} className="!mb-0 max-w-sm">
          {SITE_PAGES.map((p) => <option key={p.key} value={p.key}>{p.label}</option>)}
        </FormField>
      </Card>
      <LoadingBlock loading={state.loading} error={state.error} onRetry={load}>
        {editingSection && views[editing] ? (
          <SectionEditor
            key={`${pageKey}/${editing}`}
            pageKey={pageKey}
            section={editingSection}
            view={views[editing]}
            allDrafts={allDrafts}
            onChanged={onChanged}
            onClose={() => setEditing(null)}
          />
        ) : (
          <ul className="space-y-qm-3" aria-label={`Sections of ${page.label}`}>
            {page.sections.map((s) => {
              const v = views[s.key];
              return (
                <li key={s.key}>
                  <Card className="flex flex-wrap items-center justify-between gap-qm-3">
                    <div>
                      <h2 className="text-lg font-bold">{s.label}</h2>
                      <p className="text-sm text-qm-muted-text">
                        {v ? (v.publishedVersion > 0 ? `Published version ${v.publishedVersion}` : "Not published yet") : "Not available"}
                        {v && v.updatedAt ? ` · Updated ${fmtDate(v.updatedAt)}${v.updatedBy ? ` by ${v.updatedBy}` : ""}` : ""}
                      </p>
                    </div>
                    <div className="flex items-center gap-qm-3">
                      {v && v.hasUnpublishedChanges && <Badge tone="warning">Unpublished changes</Badge>}
                      <Button size="sm" onClick={() => setEditing(s.key)} disabled={!v} aria-label={`Edit ${s.label}`}>Edit</Button>
                    </div>
                  </Card>
                </li>
              );
            })}
          </ul>
        )}
      </LoadingBlock>
    </div>
  );
};
export default WebsiteContentPage;
