import React, { useCallback, useEffect, useState } from "react";
import { Link, useParams } from "react-router-dom";
import { toast } from "react-toastify";
import PageHeader from "../../components/ui/PageHeader";
import Button from "../../components/ui/Button";
import Card from "../../components/ui/Card";
import LoadingBlock from "../../components/ui/LoadingBlock";
import ResultCard from "../../components/results/ResultCard";
import resultServices from "../../services/resultServices";
import { downloadBlob, resultMessage } from "../../lib/resultRules";
import useSession from "../../lib/useSession";
import usePageMeta from "../../lib/usePageMeta";

/** Download PDF button shared by the result card and the lists (token goes in the request header, the file is saved from a blob). */
export const DownloadPdfButton = ({ fetchBlob, fileName, label = "Download PDF", size, variant = "primary", ariaLabel }) => {
  const [busy, setBusy] = useState(false);
  const run = async () => {
    setBusy(true);
    try {
      await downloadBlob(fetchBlob, fileName);
    } catch (e) {
      toast.error(resultMessage(e.api, "Could not download the PDF."), { position: "top-center" });
    } finally {
      setBusy(false);
    }
  };
  return <Button size={size} variant={variant} loading={busy} onClick={run} aria-label={ariaLabel}>{label}</Button>;
};

/** Result card page (/results/:attemptId): the student's own published result, or a staff preview of an evaluated attempt. */
const ResultCardPage = () => {
  const { attemptId } = useParams();
  const { roleKey } = useSession();
  const [card, setCard] = useState(null);
  const [error, setError] = useState(null);
  usePageMeta(card ? `Result card - ${card.exam.title}` : "Result card");

  const load = useCallback(async () => {
    setError(null);
    try {
      setCard(await resultServices.card(attemptId));
    } catch (e) {
      setError(resultMessage(e.api, "Could not load this result card."));
    }
  }, [attemptId]);
  useEffect(() => { load(); }, [load]);

  const staff = roleKey && !["STUDENT", "PARTICIPANT"].includes(roleKey);
  const published = card && card.state === "PUBLISHED";
  return (
    <div>
      <PageHeader
        title="Result card"
        subtitle={card ? `${card.exam.title} - ${card.student.name}` : undefined}
        actions={
          <span className="no-print inline-flex flex-wrap gap-qm-2">
            <Link to={staff ? (card ? `/manage/attempts/${attemptId}` : "/manage/quizzes") : "/quizResults"} className="inline-flex items-center px-3 py-2 text-sm font-semibold">{staff ? "Back to attempt" : "Back to my results"}</Link>
            {card && <DownloadPdfButton fetchBlob={() => resultServices.cardPdf(attemptId)} fileName={`result-card-${attemptId}.pdf`} />}
            {card && <Button variant="secondary" onClick={() => window.print()}>Print</Button>}
            {published && !staff && <Button variant="secondary" to={`/results/${attemptId}/review`}>Review answers</Button>}
          </span>
        }
      />
      {error ? (
        <Card><p role="alert" className="font-semibold text-qm-danger">{error}</p><div className="mt-qm-3"><Button variant="secondary" to={staff ? "/manage/quizzes" : "/quizResults"}>Go back</Button></div></Card>
      ) : (
        <LoadingBlock loading={!card} error={null} onRetry={load}>{card && <ResultCard card={card} />}</LoadingBlock>
      )}
    </div>
  );
};
export default ResultCardPage;
