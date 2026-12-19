import React, { useMemo, useState } from "react";
import { Link } from "react-router-dom";
import CollectionView from "../ui/CollectionView";
import FilterBar from "../ui/FilterBar";
import FormField from "../ui/FormField";
import Badge from "../ui/Badge";
import Button from "../ui/Button";
import LearningCard from "./LearningCard";
import useCursorList from "../../lib/useCursorList";
import useDebounced from "../../lib/useDebounced";
import { fmtDate } from "../../lib/format";
import { cardPath, KINDS, kindLabel, VISIBILITY_LABEL } from "../../lib/learningRules";

/**
 * Search and filters over published learning content (Grid | Table, cursor "Load more").
 * `fetcher` is the public list or the member feed; `kind` fixes the kind (and hides that filter).
 * Category choices come from `categories` ([{id,title}], from the home endpoint) when given.
 */
const LearningBrowser = ({ fetcher, kind, storageKey, categories = [], showVisibility = false, emptyText, initialQ = "", initialCategory = "" }) => {
  const [q, setQ] = useState(initialQ);
  const [kindChoice, setKindChoice] = useState("");
  const [category, setCategory] = useState(initialCategory);
  const [sort, setSort] = useState("latest");
  const search = useDebounced(q.trim(), 350);
  const effectiveKind = kind || kindChoice;
  const params = useMemo(() => ({ q: search, kind: effectiveKind, category, sort }), [search, effectiveKind, category, sort]);
  const list = useCursorList(fetcher, params, { limit: 12 });

  const columns = [
    { key: "title", header: "Title", render: (c) => <Link to={cardPath(c)} className="font-semibold">{c.title}</Link> },
    { key: "kind", header: "Type", render: (c) => <Badge tone="primary">{kindLabel(c.kind)}</Badge> },
    { key: "category", header: "Category", render: (c) => c.categoryTitle || "-" },
    { key: "owner", header: "By", render: (c) => c.ownerName || c.authorName || "-" },
    ...(showVisibility ? [{ key: "visibility", header: "Audience", render: (c) => VISIBILITY_LABEL[c.visibility] || "-" }] : []),
    { key: "published", header: "Published", render: (c) => fmtDate(c.publishedAt) },
    { key: "open", header: "Open", render: (c) => <Button size="sm" to={cardPath(c)} aria-label={`Open ${c.title}`}>Open</Button> },
  ];

  const toolbar = (
    <FilterBar label="Filter learning content">
      <FormField label="Search" type="search" value={q} onChange={(e) => setQ(e.target.value)} placeholder="Topic, title or tag" className="!mb-0 min-w-[12rem] flex-1" />
      {!kind && (
        <FormField label="Type" as="select" value={kindChoice} onChange={(e) => setKindChoice(e.target.value)} className="!mb-0">
          <option value="">All types</option>
          {KINDS.map((k) => <option key={k.value} value={k.value}>{k.pluralLabel}</option>)}
        </FormField>
      )}
      {categories.length > 0 && (
        <FormField label="Category" as="select" value={category} onChange={(e) => setCategory(e.target.value)} className="!mb-0">
          <option value="">All categories</option>
          {categories.map((c) => <option key={c.id} value={c.id}>{c.title}</option>)}
        </FormField>
      )}
      <FormField label="Sort by" as="select" value={sort} onChange={(e) => setSort(e.target.value)} className="!mb-0">
        <option value="latest">Latest</option>
        <option value="popular">Popular</option>
      </FormField>
    </FilterBar>
  );

  return (
    <CollectionView
      storageKey={storageKey}
      defaultView="grid"
      caption="Learning content"
      columns={columns}
      items={list.items}
      getKey={(c) => c.id}
      renderCard={(c) => <LearningCard item={c} showVisibility={showVisibility} />}
      loading={list.loading}
      error={list.error}
      hasMore={list.hasMore}
      onLoadMore={list.loadMore}
      toolbar={toolbar}
      emptyTitle="Nothing here yet"
      emptyText={emptyText || "No tutorials, blogs or notes match. Try a different search."}
    />
  );
};
export default LearningBrowser;
