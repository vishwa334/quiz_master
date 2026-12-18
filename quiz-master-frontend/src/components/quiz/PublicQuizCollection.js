import React from "react";
import { Link } from "react-router-dom";
import CollectionView from "../ui/CollectionView";
import QuizCard from "../ui/QuizCard";
import Badge from "../ui/Badge";
import Button from "../ui/Button";
import { plural } from "../../lib/plural";
import { DIFFICULTY_LABEL, priceText, quizPath, toCardQuiz } from "../../lib/publicQuiz";

/** One public quiz as a card: opens its landing page /quiz/{slug}. */
export const PublicQuizCard = ({ quiz }) => (
  <QuizCard
    quiz={toCardQuiz(quiz)}
    to={quizPath(quiz.slug)}
    badges={
      <>
        <Badge tone={quiz.free ? "success" : "warning"}>{priceText(quiz)}</Badge>
        {quiz.difficulty && <Badge>{DIFFICULTY_LABEL[quiz.difficulty] || quiz.difficulty}</Badge>}
      </>
    }
    note={quiz.owner && quiz.owner.name ? <span className="text-qm-muted-text">By {quiz.owner.name}</span> : null}
    primary={<Button to={quizPath(quiz.slug)} aria-label={`View quiz ${quiz.title}`}>View quiz</Button>}
  />
);

/** Grid | Table of public quizzes with cursor "Load more". Used by Explore and the creator page. */
const PublicQuizCollection = ({ items, loading, error, hasMore, onLoadMore, storageKey, toolbar, emptyTitle = "No quizzes found", emptyText }) => {
  const columns = [
    { key: "title", header: "Quiz", render: (q) => <Link to={quizPath(q.slug)} className="font-semibold">{q.title}</Link> },
    { key: "category", header: "Category", render: (q) => (q.categoryTitle ? <Badge tone="primary">{q.categoryTitle}</Badge> : "-") },
    { key: "difficulty", header: "Difficulty", render: (q) => DIFFICULTY_LABEL[q.difficulty] || "-" },
    { key: "price", header: "Price", render: (q) => priceText(q) },
    { key: "questions", header: "Questions", render: (q) => plural(q.questionCount, "question") },
    { key: "time", header: "Time", render: (q) => (q.durationMinutes ? plural(q.durationMinutes, "minute") : "-") },
    { key: "actions", header: "Open", render: (q) => <Button size="sm" to={quizPath(q.slug)} aria-label={`View quiz ${q.title}`}>View quiz</Button> },
  ];
  return (
    <CollectionView
      storageKey={storageKey}
      defaultView="grid"
      caption="Public quizzes"
      columns={columns}
      items={items}
      getKey={(q) => q.id}
      renderCard={(q) => <PublicQuizCard quiz={q} />}
      loading={loading}
      error={error}
      hasMore={hasMore}
      onLoadMore={onLoadMore}
      toolbar={toolbar}
      emptyTitle={emptyTitle}
      emptyText={emptyText}
    />
  );
};
export default PublicQuizCollection;
