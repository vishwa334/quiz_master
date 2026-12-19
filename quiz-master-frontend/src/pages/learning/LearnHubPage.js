import React, { useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import PublicLayout from "../public/PublicLayout";
import { PageIntro, Section } from "../public/parts";
import Button from "../../components/ui/Button";
import FormField from "../../components/ui/FormField";
import LearningCard from "../../components/learning/LearningCard";
import useLearningHome from "../../components/learning/useLearningHome";

const ROWS = [
  { key: "latestTutorials", title: "Latest tutorials", more: "/learn/tutorials" },
  { key: "latestBlogs", title: "Latest blogs", more: "/learn/blogs" },
  { key: "popularNotes", title: "Popular PDF notes", more: "/learn/notes" },
];

/** /learn: categories with counts, latest tutorials and blogs, popular notes, and a search box. */
const LearnHubPage = () => {
  const navigate = useNavigate();
  const data = useLearningHome();
  const [q, setQ] = useState("");
  const search = (e) => {
    e.preventDefault();
    navigate(`/learn/all${q.trim() ? `?q=${encodeURIComponent(q.trim())}` : ""}`);
  };
  const categories = ((data && data.categories) || []).filter((c) => c.count > 0);
  const rows = ROWS.filter((r) => data && Array.isArray(data[r.key]) && data[r.key].length > 0);
  return (
    <PublicLayout title="Learn" description="Free tutorials, blogs and PDF study notes from colleges and creators on Quiz Master.">
      <PageIntro title="Learn" intro="Tutorials, blogs and PDF notes from colleges and creators.">
        <form role="search" aria-label="Search learning content" onSubmit={search} className="mt-qm-4 flex flex-wrap items-end gap-qm-2">
          <FormField label="Search" type="search" value={q} onChange={(e) => setQ(e.target.value)} placeholder="Topic, title or tag" className="!mb-0 min-w-[14rem] flex-1" />
          <Button type="submit">Search</Button>
        </form>
      </PageIntro>
      {categories.length > 0 && (
        <Section title="Browse by category">
          <ul className="flex flex-wrap justify-center gap-qm-2">
            {categories.map((c) => (
              <li key={c.id}>
                <Link to={`/learn/all?category=${c.id}`} className="inline-flex items-center gap-1 rounded-full bg-indigo-100 px-3 py-1 text-sm font-semibold text-indigo-900 no-underline hover:bg-indigo-200">
                  {c.title} <span className="text-indigo-700">({c.count})</span>
                </Link>
              </li>
            ))}
          </ul>
        </Section>
      )}
      {data === null && <p role="status" className="py-qm-8 text-center text-qm-muted-text">Loading...</p>}
      {rows.map((r, i) => (
        <Section key={r.key} title={r.title} tone={i % 2 ? "plain" : "tint"}>
          <ul className="grid gap-qm-4 sm:grid-cols-2 lg:grid-cols-3">
            {data[r.key].map((c) => <li key={c.id}><LearningCard item={c} /></li>)}
          </ul>
          <div className="mt-qm-4 text-center"><Button to={r.more} variant="secondary">See all</Button></div>
        </Section>
      ))}
      {data && rows.length === 0 && <p className="py-qm-8 text-center text-qm-muted-text">Nothing has been published yet. Check back soon.</p>}
    </PublicLayout>
  );
};
export default LearnHubPage;
