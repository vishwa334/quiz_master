import React, { useEffect, useMemo, useState } from "react";
import { Link } from "react-router-dom";
import PublicLayout from "./PublicLayout";
import PublicQuizExplorer from "../../components/quiz/PublicQuizExplorer";
import Button from "../../components/ui/Button";
import QuizCollection from "../../components/quiz/QuizCollection";
import PageHeader from "../../components/ui/PageHeader";
import FormField from "../../components/ui/FormField";
import { PageIntro } from "./parts";
import useSession from "../../lib/useSession";
import { getToken } from "../../lib/session";
import quizzesServices from "../../services/quizzesServices";
import categoriesServices from "../../services/categoriesServices";

export const QuizExplorer = () => {
  const [quizzes, setQuizzes] = useState(null);
  const [categories, setCategories] = useState([]);
  const [category, setCategory] = useState("");

  useEffect(() => {
    let live = true;
    const token = getToken();
    quizzesServices.fetchQuizzes(token, null).then((d) => live && setQuizzes(Array.isArray(d) ? d : []));
    categoriesServices.fetchCategories(token).then((d) => live && setCategories(Array.isArray(d) ? d : []));
    return () => {
      live = false;
    };
  }, []);

  const shown = useMemo(
    () => (quizzes || []).filter((q) => !category || String(q.category && q.category.catId) === category),
    [quizzes, category]
  );

  return (
    <>
      <PageHeader title="Explore quizzes" subtitle="Pick a quiz and start when you are ready." />
      <div className="max-w-xs">
        <FormField label="Category" as="select" value={category} onChange={(e) => setCategory(e.target.value)}>
          <option value="">All categories</option>
          {categories.map((c) => (
            <option key={c.catId} value={String(c.catId)}>{c.title}</option>
          ))}
        </FormField>
      </div>
      <QuizCollection
        quizzes={shown}
        loading={quizzes === null}
        storageKey="explore-quizzes"
        emptyTitle="No quizzes found"
        emptyText={category ? "There are no quizzes in this category yet." : "No quizzes are available to you yet."}
      />
    </>
  );
};

/** Explore: public quizzes anyone can browse (the quizzes assigned to you stay under "All quizzes"). */
const ExplorePage = () => {
  const { loggedIn } = useSession();
  return (
    <PublicLayout title="Explore quizzes" description="Browse free public quizzes on Quiz Master: search by topic, difficulty and price.">
      <PageIntro title="Explore quizzes" intro="Practise with public quizzes from colleges and creators. Pick one, read the instructions and start when you are ready.">
        {loggedIn ? (
          <p className="mt-qm-4 text-sm text-qm-muted-text">Looking for the quizzes given to you? <Link className="font-semibold text-qm-primary" to="/quizzes">Go to All quizzes</Link>.</p>
        ) : (
          <div className="mt-qm-4 flex flex-wrap items-center gap-qm-3">
            <Button to="/login" size="md">Log in</Button>
            <Button to="/register" variant="secondary" size="md">Create an account</Button>
            <span className="text-sm text-qm-muted-text">Representing a college? <Link className="font-semibold text-qm-primary" to="/college-registration">Register your college</Link>.</span>
          </div>
        )}
      </PageIntro>
      <div className="mx-auto max-w-6xl px-qm-4 py-qm-6"><PublicQuizExplorer /></div>
    </PublicLayout>
  );
};
export default ExplorePage;
