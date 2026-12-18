import React, { useEffect, useMemo, useState } from "react";
import { Link } from "react-router-dom";
import PublicLayout from "./PublicLayout";
import AppShell from "../../components/ui/AppShell";
import Card from "../../components/ui/Card";
import Button from "../../components/ui/Button";
import Badge from "../../components/ui/Badge";
import EmptyState from "../../components/ui/EmptyState";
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
      {quizzes === null ? (
        <p className="text-qm-muted-text" role="status">Loading quizzes...</p>
      ) : shown.length === 0 ? (
        <EmptyState title="No quizzes found" text={category ? "There are no quizzes in this category yet." : "No quizzes are available to you yet."} />
      ) : (
        <ul className="grid gap-qm-4 sm:grid-cols-2 lg:grid-cols-3">
          {shown.map((q) => (
            <li key={q.quizId}>
              <Card className="flex h-full flex-col">
                <Badge tone="accent" className="self-start">{q.category && q.category.title}</Badge>
                <h2 className="mt-2 text-lg font-bold">{q.title}</h2>
                <p className="mt-1 flex-1 text-sm text-qm-muted-text">{q.description}</p>
                <p className="mt-2 text-sm text-qm-muted-text">{q.numOfQuestions} questions</p>
                <Button to={`/quizManual?quizId=${q.quizId}`} className="mt-qm-4">Start quiz</Button>
              </Card>
            </li>
          ))}
        </ul>
      )}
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
