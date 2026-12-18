import React, { useState } from "react";
import { toast } from "react-toastify";
import PageHeader from "../../components/ui/PageHeader";
import Button from "../../components/ui/Button";
import ConfirmModal from "../../components/ui/ConfirmModal";
import QuestionBank, { bankParams } from "../../components/question/QuestionBank";
import QuestionFormModal from "../../components/question/QuestionFormModal";
import quizManageServices from "../../services/quizManageServices";
import useSession from "../../lib/useSession";
import { saveBlob } from "../../lib/download";
import { apiMessage, workspaceKind } from "../../lib/quizRules";
import usePageMeta from "../../lib/usePageMeta";

/** Question bank of my workspace: list (Grid / Table), editor for all five types, duplicate, archive, CSV import and export. */
const QuestionBankPage = () => {
  usePageMeta("Question bank");
  const { roleKey } = useSession();
  const kind = workspaceKind(roleKey);
  const [editing, setEditing] = useState(null); // {question|null}
  const [archiving, setArchiving] = useState(null);
  const [refresh, setRefresh] = useState(0);
  const [filters, setFilters] = useState({});
  const [busy, setBusy] = useState(false);
  const bump = () => setRefresh((n) => n + 1);

  const save = async (body) => {
    if (editing.question) await quizManageServices.updateQuestion(editing.question.id, body);
    else await quizManageServices.createQuestion(body);
    toast.success(editing.question ? "Question saved." : "Question added.", { position: "top-center" });
    setEditing(null);
    bump();
  };

  const duplicate = async (qn) => {
    try {
      await quizManageServices.duplicateQuestion(qn.id);
      toast.success("Copy created.", { position: "top-center" });
      bump();
    } catch (e) {
      toast.error(apiMessage(e.api), { position: "top-center" });
    }
  };

  const archive = async () => {
    setBusy(true);
    try {
      await quizManageServices.archiveQuestion(archiving.id);
      toast.success("Question archived.", { position: "top-center" });
      setArchiving(null);
      bump();
    } catch (e) {
      toast.error(apiMessage(e.api), { position: "top-center" });
    } finally {
      setBusy(false);
    }
  };

  const exportCsv = async () => {
    try {
      const params = Object.fromEntries(Object.entries(bankParams(filters)).filter(([, v]) => v !== "" && v != null));
      saveBlob(await quizManageServices.exportQuestions(params), "questions.csv");
    } catch (e) {
      toast.error(apiMessage(e.api, "Could not export the questions."), { position: "top-center" });
    }
  };

  const rowActions = (qn) => {
    const locked = !qn.editable || qn.inPublishedQuiz;
    return [
      { key: "edit", label: locked ? "View" : "Edit", ariaLabel: `${locked ? "View" : "Edit"} question ${qn.id}`, onClick: () => setEditing({ question: qn, locked }) },
      { key: "duplicate", label: "Duplicate", ariaLabel: `Duplicate question ${qn.id}`, onClick: () => duplicate(qn) },
      ...(qn.editable && qn.status === "ACTIVE" ? [{ key: "archive", label: "Archive", danger: true, ariaLabel: `Archive question ${qn.id}`, onClick: () => setArchiving(qn) }] : []),
    ];
  };

  const locked = editing && editing.locked;
  return (
    <div>
      <PageHeader
        title="Question bank"
        subtitle="Questions you can reuse across quizzes."
        actions={
          <>
            <Button variant="secondary" onClick={exportCsv}>Export CSV</Button>
            <Button variant="secondary" to="/manage/questions/import">Import CSV</Button>
            <Button onClick={() => setEditing({ question: null })}>New question</Button>
          </>
        }
      />
      <QuestionBank rowActions={rowActions} refreshKey={refresh} onFilters={setFilters} onOpen={(qn) => setEditing({ question: qn, locked: !qn.editable || qn.inPublishedQuiz })} />
      <QuestionFormModal
        open={!!editing}
        question={editing ? editing.question : null}
        kind={kind}
        readOnly={!!locked}
        notice={locked ? (editing.question.inPublishedQuiz ? "This question is in a published quiz, so it cannot be changed. Duplicate it to edit a copy, or unpublish the quiz first." : "You can view this question but not change it.") : null}
        onClose={() => setEditing(null)}
        onSubmit={save}
        extraActions={locked ? <Button onClick={async () => { await duplicate(editing.question); setEditing(null); }}>Duplicate to edit</Button> : null}
      />
      <ConfirmModal
        open={!!archiving}
        title="Archive this question?"
        message="It leaves the bank list and cannot be added to quizzes. Quizzes that already use it must remove it before publishing."
        confirmLabel="Archive"
        danger
        loading={busy}
        onConfirm={archive}
        onCancel={() => setArchiving(null)}
      />
    </div>
  );
};
export default QuestionBankPage;
