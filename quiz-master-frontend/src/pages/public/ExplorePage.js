import React, { useEffect, useMemo, useState } from "react";
import { Link } from "react-router-dom";
import PublicLayout from "./PublicLayout";
import AppShell from "../../components/ui/AppShell";
import Button from "../../components/ui/Button";
import QuizCollection from "../../components/quiz/QuizCollection";
import PageHeader from "../../components/ui/PageHeader";
import FormField from "../../components/ui/FormField";
import { PageIntro } from "./parts";
import useSession from "../../lib/useSession";
import { getToken } from "../../lib/session";
import quizzesServices from "../../services/quizzesServices";
import categoriesServices from "../../services/categoriesServices";

const LoggedOutExplore = () => (
  <PublicLayout title="Explore quizzes" description="Sign in to browse and take the quizzes available to you.">
    <PageIntro title="Explore quizzes" intro="Quizzes are shown to signed-in members of Quiz Master, so each college and creator controls who can see their quizzes. Sign in or create a free account to browse the quizzes available to you.">
      <div className="mt-qm-6 flex flex-wrap gap-qm-3">
        <Button to="/login" size="lg">Log in</Button>
        <Button to="/register" variant="secondary" size="lg">Create an account</Button>
      </div>
      <p className="mt-qm-6 text-sm text-qm-muted-text">Representing a college? <Link className="font-semibold text-qm-primary" to="/college-registration">Register your college</Link>.</p>
    </PageIntro>
  </PublicLayout>
);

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

const ExplorePage = () => {
  const { loggedIn } = useSession();
  if (!loggedIn) return <LoggedOutExplore />;
  return (
    <AppShell>
      <QuizExplorer />
    </AppShell>
  );
};
export default ExplorePage;
