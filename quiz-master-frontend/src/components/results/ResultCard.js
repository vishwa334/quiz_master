import React from "react";
import Badge from "../ui/Badge";
import Avatar from "../ui/Avatar";
import CopyButton from "../ui/CopyButton";
import QrCode from "./QrCode";
import { fmtDate, fmtDateTime } from "../../lib/format";
import { marks, pct, timeTaken, TYPE_LABEL } from "../../lib/resultRules";

const Row = ({ label, children }) => (
  <div className="grid gap-0.5 py-1.5 sm:grid-cols-3">
    <dt className="text-sm font-semibold text-qm-muted-text">{label}</dt>
    <dd className="sm:col-span-2 break-words">{children || "-"}</dd>
  </div>
);

/** The result card: branding, student, exam, score, grade (only when the quiz shows grades), Pass/Fail and the verification block. Print friendly. */
const ResultCard = ({ card }) => {
  const { branding, student, exam, score } = card;
  const preview = card.state === "PREVIEW";
  return (
    <article aria-label="Result card" className="qm-result-card mx-auto max-w-3xl rounded-qm border border-qm-border bg-qm-surface p-qm-6 shadow-qm-sm">
      {preview && (
        <p role="status" className="mb-qm-4 rounded-qm bg-amber-50 p-qm-3 text-sm font-semibold text-amber-900">
          Preview: this result is not published yet. The student cannot see it and it has no verification code.
        </p>
      )}
      <header className="flex flex-wrap items-center justify-between gap-qm-3 border-b border-qm-border pb-qm-4">
        <div className="flex min-w-0 items-center gap-qm-3">
          {branding.logoUrl ? (
            <img src={branding.logoUrl} alt={`${branding.name} logo`} className="h-14 w-14 object-contain" />
          ) : (
            <span role="img" aria-label="Quiz Master logo" className="flex h-14 w-14 shrink-0 items-center justify-center rounded-qm bg-qm-primary font-heading text-lg font-bold text-white">QM</span>
          )}
          <div className="min-w-0">
            <p className="font-heading text-lg font-bold text-qm-text">{branding.name || "Quiz Master"}</p>
            <p className="text-sm text-qm-muted-text">Result card</p>
          </div>
        </div>
        <div className="flex items-center gap-qm-3">
          {student.photoUrl ? (
            <img src={student.photoUrl} alt={`${student.name} (student)`} className="h-16 w-16 rounded-qm border border-qm-border object-cover object-center" />
          ) : (
            <Avatar user={{ firstName: student.name, username: student.username }} size="lg" className="!rounded-qm" />
          )}
        </div>
      </header>

      <section aria-label="Student" className="mt-qm-4">
        <h2 className="text-base font-bold">Student</h2>
        <dl className="divide-y divide-qm-border">
          <Row label="Name">{student.name}</Row>
          <Row label="Username">{student.username}</Row>
          {student.registrationNo && <Row label="Registration no.">{student.registrationNo}</Row>}
          {student.departments && student.departments.length > 0 && <Row label="Department">{student.departments.join(", ")}</Row>}
          {student.organisation && <Row label="College">{student.organisation}</Row>}
        </dl>
      </section>

      <section aria-label="Exam" className="mt-qm-4">
        <h2 className="text-base font-bold">Exam</h2>
        <dl className="divide-y divide-qm-border">
          <Row label="Quiz">{exam.title}</Row>
          {exam.categoryPath && exam.categoryPath.length > 0 && <Row label="Subject">{exam.categoryPath.join(" > ")}</Row>}
          <Row label="Attempt">#{exam.attemptNo}</Row>
          <Row label="Started">{fmtDateTime(exam.startedAt)}</Row>
          <Row label="Submitted">{fmtDateTime(exam.submittedAt)}</Row>
          <Row label="Time taken">{timeTaken(exam.timeTakenSeconds)}</Row>
        </dl>
      </section>

      <section aria-label="Score" className="mt-qm-4">
        <h2 className="text-base font-bold">Score</h2>
        <div className="mt-qm-2 flex flex-wrap items-center gap-qm-4 rounded-qm bg-slate-50 p-qm-4">
          <div>
            <p className="text-sm text-qm-muted-text">Marks</p>
            <p className="font-heading text-2xl font-bold tabular-nums">{marks(score.obtained)} / {marks(score.maxScore)}</p>
          </div>
          <div>
            <p className="text-sm text-qm-muted-text">Percentage</p>
            <p className="font-heading text-2xl font-bold tabular-nums">{pct(score.percentage)}</p>
          </div>
          {score.grade && (
            <div>
              <p className="text-sm text-qm-muted-text">Grade</p>
              <p className="font-heading text-2xl font-bold">{score.grade}</p>
            </div>
          )}
          {score.passed !== null && score.passed !== undefined && (
            <div>
              <p className="text-sm text-qm-muted-text">Result</p>
              <Badge tone={score.passed ? "success" : "danger"}>{score.passed ? "Pass" : "Fail"}</Badge>
            </div>
          )}
        </div>
        <dl className="mt-qm-2 divide-y divide-qm-border">
          {score.passMarks !== null && score.passMarks !== undefined && <Row label="Pass marks">{marks(score.passMarks)}</Row>}
          {score.correct !== null && score.correct !== undefined && <Row label="Correct">{score.correct}</Row>}
          {score.incorrect !== null && score.incorrect !== undefined && <Row label="Incorrect">{score.incorrect}</Row>}
          {score.unattempted !== null && score.unattempted !== undefined && <Row label="Not answered">{score.unattempted}</Row>}
        </dl>
        {score.byType && score.byType.length > 0 && (
          <table className="mt-qm-3 w-full text-sm">
            <caption className="sr-only">Marks by question type</caption>
            <thead><tr className="text-left text-qm-muted-text"><th className="py-1">Question type</th><th className="py-1">Questions</th><th className="py-1 text-right">Marks</th></tr></thead>
            <tbody>
              {score.byType.map((t) => (
                <tr key={t.type} className="border-t border-qm-border">
                  <td className="py-1">{TYPE_LABEL[t.type] || t.type}</td>
                  <td className="py-1">{t.questions}</td>
                  <td className="py-1 text-right tabular-nums">{marks(t.obtainedMarks)} / {marks(t.maxMarks)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </section>

      <footer className="mt-qm-6 flex flex-wrap items-center justify-between gap-qm-4 border-t border-qm-border pt-qm-4">
        <div className="min-w-0 text-sm">
          {card.evaluatedBy && <p>Evaluated by <span className="font-semibold">{card.evaluatedBy}</span></p>}
          {card.publishedAt && <p>Published {fmtDate(card.publishedAt)}</p>}
          {card.verificationCode ? (
            <>
              <p className="mt-2 text-qm-muted-text">Verification code</p>
              <p className="flex items-center gap-2"><span className="font-mono text-lg font-bold tracking-wider">{card.verificationCode}</span><span className="no-print"><CopyButton value={card.verificationCode} label="Copy code" /></span></p>
              {card.verifyUrl && <p className="break-all text-xs text-qm-muted-text">{card.verifyUrl}</p>}
            </>
          ) : (
            <p className="mt-2 text-qm-muted-text">No verification code until the result is published.</p>
          )}
        </div>
        {card.verifyUrl && card.verificationCode && <QrCode value={card.verifyUrl} />}
      </footer>
      <p className="mt-qm-4 text-center text-xs text-qm-muted-text">Powered by Quiz Master</p>
    </article>
  );
};
export default ResultCard;
