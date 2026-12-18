import React, { useCallback, useEffect, useMemo, useState } from "react";
import { toast } from "react-toastify";
import PageHeader from "../../components/ui/PageHeader";
import Button from "../../components/ui/Button";
import Badge from "../../components/ui/Badge";
import Card from "../../components/ui/Card";
import FormField from "../../components/ui/FormField";
import CollectionView from "../../components/ui/CollectionView";
import LoadingBlock from "../../components/ui/LoadingBlock";
import useCursorList from "../../lib/useCursorList";
import useDebounced from "../../lib/useDebounced";
import usePageMeta from "../../lib/usePageMeta";
import { fmtDate } from "../../lib/format";
import { plural } from "../../lib/plural";
import publicQuizServices from "../../services/publicQuizServices";

const move = (list, from, to) => {
  if (to < 0 || to >= list.length) return list;
  const next = [...list];
  const [item] = next.splice(from, 1);
  next.splice(to, 0, item);
  return next;
};

/** Platform admin: choose and order the quizzes shown in the home page's Featured row (max 12, public and published only). */
const AdminFeaturedQuizzesPage = () => {
  usePageMeta("Featured quizzes");
  const [pinned, setPinned] = useState([]);
  const [saved, setSaved] = useState([]);
  const [max, setMax] = useState(12);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);
  const [saving, setSaving] = useState(false);
  const [q, setQ] = useState("");
  const search = useDebounced(q.trim(), 350);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const v = await publicQuizServices.featured();
      setPinned(v.items || []);
      setSaved(v.items || []);
      setMax(v.max || 12);
    } catch (e) {
      setError((e.api && e.api.message) || "Could not load the featured quizzes.");
    } finally {
      setLoading(false);
    }
  }, []);
  useEffect(() => { load(); }, [load]);

  const params = useMemo(() => ({ q: search }), [search]);
  const candidates = useCursorList(publicQuizServices.featuredCandidates, params, { limit: 20 });
  const pinnedIds = new Set(pinned.map((p) => p.id));
  const available = candidates.items.filter((c) => !pinnedIds.has(c.id));

  const dirty = JSON.stringify(pinned.map((p) => p.id)) !== JSON.stringify(saved.map((p) => p.id));
  const full = pinned.length >= max;
  const pin = (quiz) => !full && setPinned((p) => [...p, quiz]);
  const unpin = (id) => setPinned((p) => p.filter((x) => x.id !== id));

  const save = async () => {
    setSaving(true);
    try {
      const v = await publicQuizServices.saveFeatured(pinned.map((p) => p.id));
      setPinned(v.items || []);
      setSaved(v.items || []);
      toast.success("Featured quizzes saved.", { position: "top-center" });
      candidates.reload();
    } catch (e) {
      toast.error((e.api && e.api.message) || "Could not save the featured quizzes.", { position: "top-center" });
    } finally {
      setSaving(false);
    }
  };

  const base = [
    { key: "title", header: "Quiz", render: (x) => <span className="font-semibold">{x.title}</span> },
    { key: "owner", header: "By", render: (x) => x.ownerName || "-" },
    { key: "category", header: "Category", render: (x) => (x.categoryTitle ? <Badge tone="primary">{x.categoryTitle}</Badge> : "-") },
    { key: "published", header: "Published", render: (x) => fmtDate(x.publishedAt) },
  ];
  const pinnedColumns = [
    { key: "rank", header: "Order", render: (x) => pinned.findIndex((p) => p.id === x.id) + 1 },
    ...base,
    {
      key: "actions",
      header: "Actions",
      render: (x) => {
        const i = pinned.findIndex((p) => p.id === x.id);
        return (
          <span className="inline-flex flex-wrap gap-qm-2">
            <Button size="sm" variant="secondary" disabled={i === 0} onClick={() => setPinned((p) => move(p, i, i - 1))} aria-label={`Move ${x.title} up`}>Up</Button>
            <Button size="sm" variant="secondary" disabled={i === pinned.length - 1} onClick={() => setPinned((p) => move(p, i, i + 1))} aria-label={`Move ${x.title} down`}>Down</Button>
            <Button size="sm" variant="ghost" onClick={() => unpin(x.id)} aria-label={`Unpin ${x.title}`}>Unpin</Button>
          </span>
        );
      },
    },
  ];
  const candidateColumns = [
    ...base,
    { key: "actions", header: "Actions", render: (x) => <Button size="sm" disabled={full} onClick={() => pin(x)} aria-label={`Pin ${x.title}`}>Pin</Button> },
  ];

  return (
    <div>
      <PageHeader
        title="Featured quizzes"
        subtitle={`Shown first on the home page. ${plural(pinned.length, "quiz")} pinned of ${max}.`}
        actions={<Button onClick={save} disabled={!dirty} loading={saving}>Save order</Button>}
      />
      {dirty && <p role="status" className="mb-qm-3 text-sm font-semibold text-amber-800">Unsaved changes</p>}
      <LoadingBlock loading={loading} error={error} onRetry={load}>
        <Card className="mb-qm-6">
          <h2 className="mb-qm-3 text-lg font-bold">Pinned quizzes</h2>
          <CollectionView
            storageKey="admin-featured-pinned"
            caption="Pinned quizzes"
            columns={pinnedColumns}
            items={pinned}
            getKey={(x) => x.id}
            emptyTitle="Nothing pinned"
            emptyText="Pin a quiz below. With nothing pinned the Featured row is hidden on the home page."
          />
        </Card>
        <Card>
          <h2 className="mb-qm-3 text-lg font-bold">Add a quiz</h2>
          {full && <p role="note" className="mb-qm-3 text-sm text-amber-900">You can pin at most {max} quizzes. Unpin one to add another.</p>}
          <CollectionView
            storageKey="admin-featured-candidates"
            caption="Quizzes you can pin"
            columns={candidateColumns}
            items={available}
            getKey={(x) => x.id}
            loading={candidates.loading}
            error={candidates.error}
            hasMore={candidates.hasMore}
            onLoadMore={candidates.loadMore}
            toolbar={<FormField label="Search public quizzes" type="search" value={q} onChange={(e) => setQ(e.target.value)} className="!mb-0 min-w-[14rem]" />}
            emptyTitle="No quizzes to pin"
            emptyText="Only public, published quizzes can be featured."
          />
        </Card>
      </LoadingBlock>
    </div>
  );
};
export default AdminFeaturedQuizzesPage;
