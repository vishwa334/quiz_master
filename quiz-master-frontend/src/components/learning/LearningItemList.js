import React, { useState } from "react";
import { Link } from "react-router-dom";
import CollectionView from "../ui/CollectionView";
import FilterBar from "../ui/FilterBar";
import FormField from "../ui/FormField";
import ActionMenu from "../ui/ActionMenu";
import StatusBadge from "../ui/StatusBadge";
import Badge from "../ui/Badge";
import SecureImage from "../ui/SecureImage";
import useCursorList from "../../lib/useCursorList";
import useDebounced from "../../lib/useDebounced";
import { fmtDate } from "../../lib/format";
import { plural } from "../../lib/plural";
import { authorPath, KINDS, kindLabel, STATUSES, STATUS_LABEL, VISIBILITY_LABEL } from "../../lib/learningRules";

const KIND_TONE = { TUTORIAL: "primary", BLOG: "accent", NOTE: "warning" };

/**
 * Cursor-paged Grid / Table of learning items with kind, status, visibility and search filters.
 * `fetcher` is the author list or the admin list; `actionsFor(item)` gives the row's ActionMenu items;
 * `titleTo(item)` is the link of the title (editor for authors); `showOwner` adds who owns it (admin list).
 * `listRef` receives {reload, replace, remove} so the page can refresh after an action.
 */
const LearningItemList = ({ fetcher, storageKey, actionsFor, titleTo = authorPath, onTitleClick, showOwner = false, listRef, emptyAction, emptyText }) => {
  const [kind, setKind] = useState("");
  const [status, setStatus] = useState("");
  const [visibility, setVisibility] = useState("");
  const [search, setSearch] = useState("");
  const q = useDebounced(search, 300);
  const list = useCursorList(fetcher, { kind, status, visibility, q }, { limit: 20 });
  if (listRef) listRef.current = list;

  const title = (i) => (onTitleClick
    ? <button type="button" className="text-left font-semibold text-qm-primary hover:underline" onClick={() => onTitleClick(i)}>{i.title || "(untitled)"}</button>
    : <Link to={titleTo(i)} className="font-semibold">{i.title || "(untitled)"}</Link>);

  const columns = [
    { key: "title", header: "Title", render: title },
    { key: "kind", header: "Type", render: (i) => <Badge tone={KIND_TONE[i.kind] || "neutral"}>{kindLabel(i.kind)}</Badge> },
    { key: "status", header: "Status", render: (i) => <StatusBadge status={i.status} /> },
    { key: "visibility", header: "Audience", render: (i) => VISIBILITY_LABEL[i.visibility] || i.visibility },
    ...(showOwner ? [{ key: "owner", header: "Owner", render: (i) => i.ownerName || "-" }] : []),
    { key: "reads", header: "Reads", render: (i) => (i.kind === "NOTE" ? plural(i.downloadCount, "download") : plural(i.viewCount, "view")) },
    { key: "updated", header: "Updated", render: (i) => fmtDate(i.updatedAt) },
    { key: "actions", header: "Actions", render: (i) => <ActionMenu label={`Actions for ${i.title || "item"}`} actions={actionsFor(i)} /> },
  ];

  const toolbar = (
    <FilterBar label="Filter learning content">
      <FormField label="Search" type="search" value={search} onChange={(e) => setSearch(e.target.value)} placeholder="Title or tag" className="!mb-0 min-w-[10rem] flex-1" />
      <FormField label="Type" as="select" value={kind} onChange={(e) => setKind(e.target.value)} className="!mb-0">
        <option value="">All types</option>
        {KINDS.map((k) => <option key={k.value} value={k.value}>{k.pluralLabel}</option>)}
      </FormField>
      <FormField label="Status" as="select" value={status} onChange={(e) => setStatus(e.target.value)} className="!mb-0">
        <option value="">All statuses</option>
        {STATUSES.map((s) => <option key={s} value={s}>{STATUS_LABEL[s]}</option>)}
      </FormField>
      <FormField label="Audience" as="select" value={visibility} onChange={(e) => setVisibility(e.target.value)} className="!mb-0">
        <option value="">Any audience</option>
        {Object.entries(VISIBILITY_LABEL).map(([v, l]) => <option key={v} value={v}>{l}</option>)}
      </FormField>
    </FilterBar>
  );

  const card = (i) => (
    <article className="flex h-full flex-col overflow-hidden rounded-qm border border-qm-border bg-qm-surface shadow-qm-sm transition duration-200 hover:-translate-y-0.5 hover:shadow-qm-md">
      <SecureImage src={i.coverUrl} alt="" loading="lazy" className="h-28 w-full object-cover" fallback={<div aria-hidden="true" className="h-1.5 bg-gradient-to-r from-qm-primary via-qm-primary-600 to-qm-accent" />} />
      <div className="flex flex-1 flex-col p-qm-4">
        <div className="flex flex-wrap items-center gap-1.5">
          <Badge tone={KIND_TONE[i.kind] || "neutral"}>{kindLabel(i.kind)}</Badge>
          <StatusBadge status={i.status} />
          <Badge>{VISIBILITY_LABEL[i.visibility] || i.visibility}</Badge>
        </div>
        <h3 className="mt-2 text-lg font-bold leading-snug">{title(i)}</h3>
        {i.summary && <p className="mt-1 flex-1 text-sm text-qm-muted-text" style={{ display: "-webkit-box", WebkitLineClamp: 2, WebkitBoxOrient: "vertical", overflow: "hidden" }}>{i.summary}</p>}
        {showOwner && <p className="mt-1 text-sm text-qm-muted-text">{i.ownerName}</p>}
        <p className="mt-qm-3 text-sm text-qm-muted-text">Updated {fmtDate(i.updatedAt)} | {i.kind === "NOTE" ? plural(i.downloadCount, "download") : plural(i.viewCount, "view")}</p>
        <div className="mt-qm-3"><ActionMenu label={`Actions for ${i.title || "item"}`} actions={actionsFor(i)} /></div>
      </div>
    </article>
  );

  return (
    <CollectionView
      storageKey={storageKey}
      caption="Learning content"
      columns={columns}
      items={list.items}
      getKey={(i) => i.id}
      renderCard={card}
      loading={list.loading}
      error={list.error}
      hasMore={list.hasMore}
      onLoadMore={list.loadMore}
      toolbar={toolbar}
      emptyTitle="No learning content yet"
      emptyText={emptyText || "Write a tutorial or blog, or upload a PDF note."}
      emptyAction={emptyAction}
    />
  );
};
export default LearningItemList;
