import React, { useMemo, useRef, useState } from "react";
import PublicQuizCollection from "./PublicQuizCollection";
import FilterBar from "../ui/FilterBar";
import FormField from "../ui/FormField";
import useCursorList from "../../lib/useCursorList";
import useDebounced from "../../lib/useDebounced";
import useCategoryOptions from "../../lib/useCategoryOptions";
import useSession from "../../lib/useSession";
import publicQuizServices from "../../services/publicQuizServices";

/**
 * Search + filters over the public quizzes (Grid | Table, cursor "Load more").
 * `ownerSlug` fixes the list to one creator (their public page) and hides the filters that make no sense there.
 * Category choices come from the subject tree when signed in (that API needs a login); signed out, from the quizzes seen so far.
 */
const PublicQuizExplorer = ({ ownerSlug, storageKey = "explore-public", filters = true, emptyText }) => {
  const { loggedIn } = useSession();
  const tree = useCategoryOptions({ enabled: loggedIn && filters });
  const [q, setQ] = useState("");
  const [categoryId, setCategoryId] = useState("");
  const [difficulty, setDifficulty] = useState("");
  const [free, setFree] = useState("");
  const [sort, setSort] = useState("latest");
  const search = useDebounced(q.trim(), 350);
  const params = useMemo(() => ({ q: search, categoryId, difficulty, free: free === "free" ? true : "", ownerSlug, sort }), [search, categoryId, difficulty, free, ownerSlug, sort]);
  const list = useCursorList(publicQuizServices.listQuizzes, params, { limit: 12 });

  const seen = useRef(new Map());
  list.items.forEach((it) => it.categoryId && seen.current.set(String(it.categoryId), it.categoryTitle));
  const categories = loggedIn ? tree.options.map((o) => ({ id: String(o.id), label: o.label })) : [...seen.current].map(([id, label]) => ({ id, label }));

  const toolbar = filters ? (
    <FilterBar label="Filter quizzes">
      <FormField label="Search" type="search" value={q} onChange={(e) => setQ(e.target.value)} placeholder="Quiz title or topic" className="!mb-0 min-w-[12rem] flex-1" />
      <FormField label="Category" as="select" value={categoryId} onChange={(e) => setCategoryId(e.target.value)} className="!mb-0">
        <option value="">All categories</option>
        {categories.map((c) => <option key={c.id} value={c.id}>{c.label}</option>)}
      </FormField>
      <FormField label="Difficulty" as="select" value={difficulty} onChange={(e) => setDifficulty(e.target.value)} className="!mb-0">
        <option value="">Any difficulty</option>
        <option value="EASY">Easy</option>
        <option value="MEDIUM">Medium</option>
        <option value="HARD">Hard</option>
      </FormField>
      <FormField label="Price" as="select" value={free} onChange={(e) => setFree(e.target.value)} className="!mb-0">
        <option value="">Free and paid</option>
        <option value="free">Free only</option>
      </FormField>
      <FormField label="Sort by" as="select" value={sort} onChange={(e) => setSort(e.target.value)} className="!mb-0">
        <option value="latest">Latest</option>
        <option value="popular">Popular</option>
      </FormField>
    </FilterBar>
  ) : null;

  return (
    <PublicQuizCollection
      items={list.items}
      loading={list.loading}
      error={list.error}
      hasMore={list.hasMore}
      onLoadMore={list.loadMore}
      storageKey={storageKey}
      toolbar={toolbar}
      emptyText={emptyText || (search || categoryId || difficulty || free ? "No quizzes match these filters. Try clearing some." : "No public quizzes yet. Please check back soon.")}
    />
  );
};
export default PublicQuizExplorer;
