import React, { useEffect, useState } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";
import PublicLayout from "./PublicLayout";
import Card from "../../components/ui/Card";
import Button from "../../components/ui/Button";
import Badge from "../../components/ui/Badge";
import ShareButtons from "../../components/quiz/ShareButtons";
import BuyButton from "../../components/payments/BuyButton";
import { PublicQuizCard } from "../../components/quiz/PublicQuizCollection";
import { PaletteGuide } from "../../components/exam/QuestionPalette";
import useSession from "../../lib/useSession";
import useNow, { countdownText } from "../../lib/useNow";
import { fmtDateTime } from "../../lib/format";
import { plural } from "../../lib/plural";
import { DIFFICULTY_LABEL, priceText, quizUrl, startState } from "../../lib/publicQuiz";
import publicQuizServices from "../../services/publicQuizServices";

const Stat = ({ label, children }) => (
  <div className="rounded-qm border border-qm-border bg-qm-surface p-qm-3 text-center shadow-qm-sm">
    <dt className="text-xs font-semibold uppercase tracking-wide text-qm-muted-text">{label}</dt>
    <dd className="mt-1 font-heading text-xl font-bold text-qm-text">{children}</dd>
  </div>
);

const short = (t, n) => (t && t.length > n ? `${t.slice(0, n - 1).trim()}...` : t || "");

const WindowInfo = ({ window: w }) => {
  const now = useNow(1000);
  if (!w || (!w.startsAt && !w.endsAt)) return null;
  let text;
  if (w.state === "UPCOMING") text = `Opens on ${fmtDateTime(w.startsAt)} (in ${countdownText(new Date(w.startsAt).getTime() - now)})`;
  else if (w.state === "CLOSED") text = `Closed on ${fmtDateTime(w.endsAt)}`;
  else text = w.endsAt ? `Open now. Closes on ${fmtDateTime(w.endsAt)} (in ${countdownText(new Date(w.endsAt).getTime() - now)})` : "Open now";
  return <p role="status" data-testid="window-info" className="mt-qm-3 rounded-qm bg-indigo-50 px-qm-3 py-qm-2 text-sm font-semibold text-indigo-900">{text}</p>;
};

const NotFound = () => (
  <div className="mx-auto max-w-xl px-qm-4 py-qm-12">
    <Card className="text-center">
      <h1 className="text-2xl font-bold">Quiz not found</h1>
      <p className="mt-2 text-qm-muted-text">This quiz is not available. The link may be wrong, or the quiz may no longer be public.</p>
      <div className="mt-qm-4 flex flex-wrap justify-center gap-qm-2">
        <Button to="/explore">Explore quizzes</Button>
        <Button to="/" variant="secondary">Back to home</Button>
      </div>
    </Card>
  </div>
);

/** Public landing page of one quiz: /quiz/:slug. Works logged in or out; the Start button follows the server's status. */
const QuizLandingPage = () => {
  const { slug } = useParams();
  const navigate = useNavigate();
  const { loggedIn } = useSession();
  const [state, setState] = useState({ status: "loading", quiz: null });
  const [mine, setMine] = useState({ status: null, failed: false });
  const [related, setRelated] = useState([]);

  useEffect(() => {
    let alive = true;
    setState({ status: "loading", quiz: null });
    setRelated([]);
    publicQuizServices
      .getQuiz(slug)
      .then((data) => {
        if (!alive) return;
        if (data && data.redirectTo) navigate(`/quiz/${data.redirectTo}`, { replace: true });
        else setState({ status: "ready", quiz: data });
      })
      .catch((e) => alive && setState({ status: e.api && e.api.status === 404 ? "missing" : "error", quiz: null }));
    return () => { alive = false; };
  }, [slug, navigate]);

  const quiz = state.quiz;
  useEffect(() => {
    if (!quiz || !loggedIn) { setMine({ status: null, failed: false }); return undefined; }
    let alive = true;
    setMine({ status: null, failed: false });
    publicQuizServices.myStatus(quiz.slug)
      .then((s) => alive && setMine({ status: s, failed: false }))
      .catch(() => alive && setMine({ status: null, failed: true }));
    return () => { alive = false; };
  }, [quiz, loggedIn]);

  useEffect(() => {
    if (!quiz || !quiz.categoryId) return undefined;
    let alive = true;
    publicQuizServices.listQuizzes({ categoryId: quiz.categoryId, limit: 5 })
      .then((p) => alive && setRelated((p.items || []).filter((q) => q.slug !== quiz.slug).slice(0, 4)))
      .catch(() => {});
    return () => { alive = false; };
  }, [quiz]);

  const title = quiz ? quiz.title : state.status === "missing" ? "Quiz not found" : "Quiz";
  const description = quiz ? short(quiz.description, 150) || `${quiz.title}: a ${quiz.questionCount}-question quiz on Quiz Master.` : "A quiz on Quiz Master.";

  return (
    <PublicLayout title={title} description={description}>
      {state.status === "loading" && <p role="status" className="py-qm-12 text-center text-qm-muted-text">Loading...</p>}
      {state.status === "missing" && <NotFound />}
      {state.status === "error" && <p role="alert" className="py-qm-12 text-center font-semibold text-qm-danger">Could not load this quiz. Please try again.</p>}
      {state.status === "ready" && quiz && <Landing quiz={quiz} mine={mine} loggedIn={loggedIn} related={related} />}
    </PublicLayout>
  );
};

const Landing = ({ quiz, mine, loggedIn, related }) => {
  const start = startState(quiz, mine.status, loggedIn, mine.failed);
  const owner = quiz.owner || {};
  const attempts = quiz.maxAttempts == null ? "Unlimited" : String(quiz.maxAttempts);
  return (
    <article>
      <section className="bg-gradient-to-b from-indigo-50 to-qm-bg">
        <div className="mx-auto max-w-5xl px-qm-4 py-qm-8 md:py-qm-12">
          <div className="flex flex-wrap items-center gap-1.5">
            {quiz.categoryTitle && <Badge tone="primary">{quiz.categoryTitle}</Badge>}
            {quiz.difficulty && <Badge>{DIFFICULTY_LABEL[quiz.difficulty] || quiz.difficulty}</Badge>}
            <Badge tone={quiz.free ? "success" : "warning"}>{priceText(quiz)}</Badge>
            {quiz.negativeMarking && <Badge tone="danger">Negative marking</Badge>}
          </div>
          <h1 className="mt-qm-3 text-3xl font-bold leading-tight text-qm-text md:text-4xl">{quiz.title}</h1>
          {owner.name && (
            <p className="mt-2 text-qm-muted-text">
              By {owner.slug ? <Link to={`/creator/${owner.slug}`} className="font-semibold text-qm-primary">{owner.name}</Link> : <span className="font-semibold text-qm-text">{owner.name}</span>}
            </p>
          )}
          {quiz.description && <p className="mt-qm-4 max-w-3xl whitespace-pre-line text-lg text-qm-muted-text">{quiz.description}</p>}
          <WindowInfo window={quiz.window} />
          <div className="mt-qm-6 flex flex-wrap items-center gap-qm-3">
            {start.kind === "PAYMENT" ? (
              <BuyButton quizId={quiz.id} pricePaise={quiz.pricePaise} currency={quiz.currency} data-testid="start-button" />
            ) : start.to ? (
              <Button size="lg" to={start.to} data-testid="start-button">{start.label}</Button>
            ) : (
              <Button size="lg" disabled data-testid="start-button">{start.label}</Button>
            )}
            {loggedIn && mine.status && quiz.maxAttempts != null && (
              <span className="text-sm text-qm-muted-text">{plural(mine.status.attemptsUsed, "attempt")} used of {quiz.maxAttempts}</span>
            )}
          </div>
          {!loggedIn && quiz.free && start.kind === "LOGIN" && (
            <p className="mt-qm-3 text-sm text-qm-muted-text">New here? <Link to={`/register?returnTo=${encodeURIComponent(`/quiz/${quiz.slug}`)}`} className="font-semibold text-qm-primary">Create a free account</Link> in under a minute and come straight back.</p>
          )}
        </div>
      </section>

      <div className="mx-auto max-w-5xl space-y-qm-8 px-qm-4 py-qm-8">
        <dl className="grid grid-cols-2 gap-qm-3 md:grid-cols-5" aria-label="Quiz facts">
          <Stat label="Questions">{quiz.questionCount}</Stat>
          <Stat label="Duration">{quiz.durationMinutes ? plural(quiz.durationMinutes, "minute") : "No limit"}</Stat>
          <Stat label="Total marks">{quiz.totalMarks == null ? "-" : Number(quiz.totalMarks)}</Stat>
          <Stat label="Pass marks">{quiz.passMarks == null ? "-" : Number(quiz.passMarks)}</Stat>
          <Stat label="Attempts allowed">{attempts}</Stat>
        </dl>

        <div className="grid gap-qm-6 md:grid-cols-3">
          <section className="md:col-span-2" aria-labelledby="qm-instr">
            <h2 id="qm-instr" className="text-xl font-bold">Instructions</h2>
            <p className="mt-2 whitespace-pre-line text-qm-muted-text">{quiz.instructions || "Read each question carefully and answer before time runs out."}</p>
            <h2 className="mt-qm-6 text-xl font-bold">How the question palette works</h2>
            <div className="mt-2 rounded-qm border border-qm-border bg-qm-surface p-qm-4"><PaletteGuide /></div>
          </section>
          <aside aria-labelledby="qm-share">
            <Card>
              <h2 id="qm-share" className="text-lg font-bold">Share this quiz</h2>
              <p className="mb-qm-3 mt-1 break-all text-sm text-qm-muted-text">{quizUrl(quiz.slug)}</p>
              <ShareButtons url={quizUrl(quiz.slug)} title={quiz.title} />
            </Card>
          </aside>
        </div>

        {related.length > 0 && (
          <section aria-labelledby="qm-related">
            <h2 id="qm-related" className="text-xl font-bold">More quizzes in {quiz.categoryTitle}</h2>
            <ul className="mt-qm-3 grid gap-qm-3 sm:grid-cols-2 lg:grid-cols-4">
              {related.map((q) => <li key={q.id}><PublicQuizCard quiz={q} /></li>)}
            </ul>
          </section>
        )}
      </div>
    </article>
  );
};
export default QuizLandingPage;
