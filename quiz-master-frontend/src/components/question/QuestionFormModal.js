import React from "react";
import Modal from "../ui/Modal";
import QuestionEditor from "./QuestionEditor";
import useCategoryOptions from "../../lib/useCategoryOptions";

/** The question editor in a dialog (new question, edit, or read-only view). */
const QuestionFormModal = ({ open, onClose, question, kind, onSubmit, submitLabel, readOnly, notice, extraActions, title }) => {
  const categories = useCategoryOptions();
  if (!open) return null;
  return (
    <Modal open title={title || (question ? (readOnly ? "Question" : "Edit question") : "New question")} onClose={onClose} wide labelledBy="qm-question-title">
      {notice && <p role="status" className="mb-qm-4 rounded-qm bg-amber-50 p-qm-3 text-sm text-amber-900">{notice}</p>}
      <QuestionEditor initial={question} kind={kind} categories={categories.options} onSubmit={onSubmit} onCancel={onClose} submitLabel={submitLabel} readOnly={readOnly} />
      {extraActions && <div className="mt-qm-3 flex justify-end gap-qm-2">{extraActions}</div>}
    </Modal>
  );
};
export default QuestionFormModal;
