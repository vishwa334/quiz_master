import React, { useState } from "react";
import PageHeader from "../../components/ui/PageHeader";
import Button from "../../components/ui/Button";
import Badge from "../../components/ui/Badge";
import CollectionView from "../../components/ui/CollectionView";
import QuizCard from "../../components/ui/QuizCard";
import Tabs, { TabPanel } from "../../components/ui/Tabs";
import quizManageServices from "../../services/quizManageServices";
import useCursorList from "../../lib/useCursorList";
import useNow, { countdownText } from "../../lib/useNow";
import { fmtDateTime } from "../../lib/format";
import { plural } from "../../lib/plural";
import { resumeLink } from "../../lib/resumeLink";
import usePageMeta from "../../lib/usePageMeta";

const TABS = [
  { id: "AVAILABLE", label: "Available" },
  { id: "UPCOMING", label: "Upcoming" },
  { id: "CLOSED", label: "Closed" },
];
export const BLOCKED_TEXT = {
  EXAM_NOT_OPEN: "Not open yet",
  EXAM_CLOSED: "This exam is closed",
  ATTEMPTS_EXHAUSTED: "No attempts left",
  REQUIRES_EXAM_ENGINE: "Opens with the new exam engine",
};
const EMPTY = {
  AVAILABLE: ["Nothing to take right now", "Exams you can start appear here."],
  UPCOMING: ["No upcoming exams", "Exams that have not opened yet appear here with a countdown."],
  CLOSED: ["No closed exams", "Exams whose window has ended appear here."],
};

const cardQuiz = (e) => ({
  quizId: e.id, title: e.title, description: e.description, category: e.categoryTitle ? { title: e.categoryTitle } : null,
  numOfQuestions: e.questionCount, maxMarks: e.totalMarks, durationMinutes: e.durationMinutes,
});
const startLink = (e) => `/quizManual?quizId=${e.id}${e.durationMinutes ? `&minutes=${e.durationMinutes}` : ""}`;
const attempts = (e) => (e.maxAttempts ? `${e.attemptsUsed} of ${e.maxAttempts} used` : e.attemptsUsed ? `${plural(e.attemptsUsed, "attempt")} made` : "Unlimited");

/** What the student sees under a card/row: countdown to the start, or the reason the exam cannot be started. */
const Note = ({ exam, now }) => {
  if (exam.state === "UPCOMING" && exam.startsAt) {
    const left = new Date(exam.startsAt).getTime() - now;
    return <span className="font-semibold text-amber-800">{left > 0 ? `Starts in ${countdownText(left)}` : "Opening now"} <span className="font-normal text-qm-muted-text">({fmtDateTime(exam.startsAt)})</span></span>;
  }
  if (exam.inProgressAttemptId) return <span className="font-semibold text-teal-800">In progress. The timer is running.</span>;
  if (!exam.canStart) return <span className="font-semibold text-qm-muted-text">{BLOCKED_TEXT[exam.blockedReason] || "You cannot start this exam"}</span>;
  return exam.endsAt ? <span className="text-qm-muted-text">Closes {fmtDateTime(exam.endsAt)}</span> : null;
};

const StartButton = ({ exam, size }) =>
  exam.inProgressAttemptId ? (
    <Button size={size} to={resumeLink(exam.id, exam.title, exam.inProgressAttemptId)} aria-label={`Resume quiz ${exam.title}`}>Resume</Button>
  ) : exam.canStart ? (
    <Button size={size} to={startLink(exam)} aria-label={`Start quiz ${exam.title}`}>Start quiz</Button>
  ) : (
    <Button size={size} disabled aria-label={`Start quiz ${exam.title}`} title={BLOCKED_TEXT[exam.blockedReason]}>Start quiz</Button>
  );

const ExamList = ({ state }) => {
  const now = useNow(1000);
  const list = useCursorList(quizManageServices.myExams, { state }, { limit: 20 });
  const columns = [
    { key: "title", header: "Quiz", render: (e) => <span className="font-semibold">{e.title}</span> },
    { key: "source", header: "From", render: (e) => e.ownerName || "-" },
    { key: "duration", header: "Duration", render: (e) => (e.durationMinutes ? plural(e.durationMinutes, "minute") : "-") },
    { key: "questions", header: "Questions", render: (e) => plural(e.questionCount, "question") },
    { key: "window", header: "Window", render: (e) => (e.startsAt || e.endsAt ? `${e.startsAt ? fmtDateTime(e.startsAt) : "Any time"} to ${e.endsAt ? fmtDateTime(e.endsAt) : "no end"}` : "Always open") },
    { key: "attempts", header: "Attempts", render: attempts },
    { key: "note", header: "Status", render: (e) => <Note exam={e} now={now} /> },
    { key: "actions", header: "Start", render: (e) => <StartButton exam={e} size="sm" /> },
  ];
  const [emptyTitle, emptyText] = EMPTY[state];
  return (
    <CollectionView
      storageKey={`my-exams-${state.toLowerCase()}`}
      defaultView="grid"
      caption={`${state.charAt(0)}${state.slice(1).toLowerCase()} exams`}
      columns={columns}
      items={list.items}
      getKey={(e) => e.id}
      loading={list.loading}
      error={list.error}
      hasMore={list.hasMore}
      onLoadMore={list.loadMore}
      emptyTitle={emptyTitle}
      emptyText={emptyText}
      renderCard={(e) => (
        <QuizCard
          quiz={cardQuiz(e)}
          badges={<>{e.engineRequired && <Badge tone="warning">New exam engine</Badge>}{e.ownerName && <Badge>{e.ownerName}</Badge>}</>}
          note={<Note exam={e} now={now} />}
          primary={<StartButton exam={e} />}
        />
      )}
    />
  );
};

/** Student "My exams" (route /my-exams, the link in the quiz-assigned email): Available / Upcoming / Closed. */
const MyExamsPage = () => {
  usePageMeta("My exams");
  const [tab, setTab] = useState("AVAILABLE");
  return (
    <div>
      <PageHeader title="My exams" subtitle="Exams given to you, and open quizzes from the platform." />
      <Tabs tabs={TABS} value={tab} onChange={setTab} label="Exam lists" />
      <TabPanel id={tab}><ExamList key={tab} state={tab} /></TabPanel>
    </div>
  );
};
export default MyExamsPage;
