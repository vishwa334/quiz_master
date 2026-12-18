import React, { useEffect, useState } from "react";
import { Section } from "../../pages/public/parts";
import Button from "../ui/Button";
import { PublicQuizCard } from "./PublicQuizCollection";
import publicQuizServices from "../../services/publicQuizServices";

const ROWS = [
  { key: "featured", title: "Featured quizzes", subtitle: "Hand-picked by the Quiz Master team." },
  { key: "popular", title: "Popular quizzes", subtitle: "Most attempted in the last 30 days." },
  { key: "latest", title: "Latest quizzes", subtitle: "Newly published." },
];

/** Home page rows: Featured, Popular and Latest public quizzes. A row with no quizzes is not shown at all. */
const HomeQuizRows = () => {
  const [data, setData] = useState(null);
  useEffect(() => {
    let live = true;
    publicQuizServices.home().then((d) => live && setData(d && typeof d === "object" ? d : {})).catch(() => live && setData({}));
    return () => { live = false; };
  }, []);
  if (!data) return null;
  const rows = ROWS.filter((r) => Array.isArray(data[r.key]) && data[r.key].length > 0);
  if (rows.length === 0) return null;
  return (
    <>
      {rows.map((r, i) => (
        <Section key={r.key} title={r.title} subtitle={r.subtitle} tone={i % 2 ? "tint" : "plain"} id={`home-${r.key}`}>
          <ul className="grid gap-qm-4 sm:grid-cols-2 lg:grid-cols-4">
            {data[r.key].map((q) => <li key={q.id}><PublicQuizCard quiz={q} /></li>)}
          </ul>
        </Section>
      ))}
      <div className="pb-qm-8 text-center"><Button to="/explore" variant="secondary">See all quizzes</Button></div>
    </>
  );
};
export default HomeQuizRows;
