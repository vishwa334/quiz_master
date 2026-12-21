import React from "react";
import CollectionView from "../ui/CollectionView";
import QuizCard, { quizFigures } from "../ui/QuizCard";
import Badge from "../ui/Badge";
import Button from "../ui/Button";
import { plural } from "../../lib/plural";

/** Learner-facing quiz list: card grid by default, table on request. Same cards everywhere a student picks a quiz. */
const QuizCollection = ({ quizzes, loading, storageKey, emptyTitle = "No quizzes found", emptyText }) => {
  const columns = [
    { key: "title", header: "Quiz", render: (q) => <span className="font-semibold">{q.title}</span> },
    { key: "category", header: "Category", render: (q) => (q.category && q.category.title ? <Badge tone="primary">{q.category.title}</Badge> : "-") },
    { key: "minutes", header: "Time", render: (q) => plural(quizFigures(q).minutes, "minute") },
    { key: "questions", header: "Questions", render: (q) => plural(quizFigures(q).questions, "question") },
    { key: "marks", header: "Marks", render: (q) => plural(quizFigures(q).marks, "mark") },
    { key: "actions", header: "Start", render: (q) => <Button size="sm" to={`/quizManual?quizId=${q.quizId}`} aria-label={`Start quiz ${q.title}`}>Start quiz</Button> },
  ];
  return (
    <CollectionView
      storageKey={storageKey}
      defaultView="grid"
      caption="Quizzes"
      columns={columns}
      items={quizzes || []}
      getKey={(q) => q.quizId}
      renderCard={(q) => <QuizCard quiz={q} />}
      loading={loading}
      emptyTitle={emptyTitle}
      emptyText={emptyText}
    />
  );
};
export default QuizCollection;
