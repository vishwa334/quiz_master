import React from "react";
import { Section } from "../../pages/public/parts";
import Button from "../ui/Button";
import LearningCard from "./LearningCard";
import useLearningHome from "./useLearningHome";

const ROWS = [
  { key: "latestTutorials", title: "Latest tutorials", subtitle: "Step-by-step lessons from colleges and creators.", more: "/learn/tutorials" },
  { key: "latestBlogs", title: "Latest blogs", subtitle: "Tips, guides and stories.", more: "/learn/blogs" },
  { key: "popularNotes", title: "Popular PDF notes", subtitle: "Most downloaded study notes.", more: "/learn/notes" },
];

/** Home page learning rows. A row with nothing in it is not shown; the whole block is hidden when site content sets learning.visible = false or the platform admin turned the home rows off (rowsVisible false). */
const HomeLearningRows = ({ hidden = false }) => {
  const data = useLearningHome();
  if (hidden || !data || data.rowsVisible === false) return null;
  const rows = ROWS.filter((r) => Array.isArray(data[r.key]) && data[r.key].length > 0);
  if (rows.length === 0) return null;
  return (
    <>
      {rows.map((r, i) => (
        <Section key={r.key} title={r.title} subtitle={r.subtitle} tone={i % 2 ? "plain" : "tint"} id={`home-${r.key}`}>
          <ul className="grid gap-qm-4 sm:grid-cols-2 lg:grid-cols-3">
            {data[r.key].slice(0, 3).map((c) => <li key={c.id}><LearningCard item={c} /></li>)}
          </ul>
          <div className="mt-qm-4 text-center"><Button to={r.more} variant="secondary">See all</Button></div>
        </Section>
      ))}
    </>
  );
};
export default HomeLearningRows;
