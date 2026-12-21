import React, { useCallback, useEffect, useState } from "react";
import { Link, useParams } from "react-router-dom";
import PageHeader from "../../components/ui/PageHeader";
import Button from "../../components/ui/Button";
import Card from "../../components/ui/Card";
import Badge from "../../components/ui/Badge";
import LoadingBlock from "../../components/ui/LoadingBlock";
import resultServices from "../../services/resultServices";
import { marks, resultMessage, TYPE_LABEL } from "../../lib/resultRules";
import usePageMeta from "../../lib/usePageMeta";

const OptionRow = ({ o, full }) => (
  <li className={`flex items-start gap-2 rounded-qm border p-qm-2 text-sm ${full && o.correct ? "border-green-600 bg-green-50" : o.selected ? "border-qm-primary bg-indigo-50" : "border-qm-border"}`}>
    <span aria-hidden="true">{o.selected ? "\u25A0" : "\u25A1"}</span>
    <span className="min-w-0 flex-1 break-words">{o.text}</span>
    {o.selected && <Badge tone="primary">Your answer</Badge>}
    {full && o.correct && <Badge tone="success">Correct</Badge>}
  </li>
);

const QuestionReview = ({ q, full }) => (
  <Card as="li" className="mb-qm-4 list-none" aria-label={`Question ${q.position}`}>
    <div className="flex flex-wrap items-center justify-between gap-2">
      <p className="text-sm font-semibold text-qm-muted-text">Question {q.position} - {TYPE_LABEL[q.type] || q.type}</p>
      <span className="inline-flex items-center gap-2">
        {full && q.correct === true && <Badge tone="success">Correct</Badge>}
        {full && q.correct === false && q.answered && <Badge tone="danger">Incorrect</Badge>}
        {!q.answered && <Badge>Not answered</Badge>}
        <span className="font-semibold tabular-nums">{marks(q.marksAwarded)} / {marks(q.maxMarks)}</span>
      </span>
    </div>
    <p className="mt-qm-2 whitespace-pre-wrap break-words font-semibold">{q.text}</p>
    {q.imageUrl && <img src={q.imageUrl} alt="" className="mt-qm-2 max-h-60 rounded-qm" />}
    {q.options && q.options.length > 0 && <ul className="mt-qm-3 space-y-1">{q.options.map((o) => <OptionRow key={o.id} o={o} full={full} />)}</ul>}
    {q.textAnswer !== undefined && q.textAnswer !== null && (
      <p className="mt-qm-3 text-sm"><span className="font-semibold">Your answer: </span><span className="whitespace-pre-wrap break-words">{q.textAnswer || "-"}</span></p>
    )}
    {full && q.acceptedAnswers && q.acceptedAnswers.length > 0 && <p className="mt-qm-2 text-sm"><span className="font-semibold">Accepted answers: </span>{q.acceptedAnswers.join(", ")}</p>}
    {full && q.explanation && <p className="mt-qm-2 rounded-qm bg-slate-50 p-qm-3 text-sm"><span className="font-semibold">Explanation: </span>{q.explanation}</p>}
    {q.evaluatorComment && <p className="mt-qm-2 rounded-qm bg-amber-50 p-qm-3 text-sm"><span className="font-semibold">Teacher's comment: </span>{q.evaluatorComment}</p>}
  </Card>
);

/** Answer review (/results/:attemptId/review) per the quiz's review mode: MY_ANSWERS or FULL; SCORE_ONLY gets a message (409 REVIEW_NOT_AVAILABLE). */
const ReviewPage = () => {
  const { attemptId } = useParams();
  const [review, setReview] = useState(null);
  const [problem, setProblem] = useState(null);
  usePageMeta(review ? `Review - ${review.quizTitle}` : "Review answers");

  const load = useCallback(async () => {
    setProblem(null);
    try {
      setReview(await resultServices.review(attemptId));
    } catch (e) {
      const api = e.api || {};
      setProblem({ message: resultMessage(api, "Could not load the review."), code: api.code });
    }
  }, [attemptId]);
  useEffect(() => { load(); }, [load]);

  const full = review && review.reviewMode === "FULL";
  return (
    <div className="max-w-3xl">
      <PageHeader
        title="Review answers"
        subtitle={review ? `${review.quizTitle} - ${marks(review.score)} / ${marks(review.maxScore)}` : undefined}
        actions={<><Link to="/quizResults" className="inline-flex items-center px-3 py-2 text-sm font-semibold">Back to my results</Link><Button variant="secondary" to={`/results/${attemptId}`}>Result card</Button></>}
      />
      {problem ? (
        <Card>
          <p role="alert" className="font-semibold text-qm-text">{problem.message}</p>
          <div className="mt-qm-3"><Button to={`/results/${attemptId}`}>View result card</Button></div>
        </Card>
      ) : (
        <LoadingBlock loading={!review} error={null} onRetry={load}>
          {review && (
            <>
              <p className="mb-qm-4 text-sm text-qm-muted-text">{full ? "Your answers, the correct answers and explanations." : "Your answers and marks."}</p>
              <ol className="p-0" aria-label="Questions">{review.questions.map((q) => <QuestionReview key={q.questionId} q={q} full={full} />)}</ol>
            </>
          )}
        </LoadingBlock>
      )}
    </div>
  );
};
export default ReviewPage;
