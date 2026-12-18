import React, { useState } from "react";
import Modal from "../../ui/Modal";
import Button from "../../ui/Button";
import QuestionBank from "../../question/QuestionBank";
import { plural } from "../../../lib/plural";

/** Pick questions from the bank for a quiz: filters, multi-select across pages, "Add N questions". Questions already in the quiz cannot be picked again. */
const QuestionPickerModal = ({ open, onClose, onAdd, existingIds }) => {
  const [picked, setPicked] = useState(() => new Map());
  if (!open) return null;
  const toggle = (qn) => setPicked((old) => {
    const next = new Map(old);
    if (next.has(qn.id)) next.delete(qn.id);
    else next.set(qn.id, qn);
    return next;
  });
  const done = () => { onAdd([...picked.values()]); setPicked(new Map()); };
  const close = () => { setPicked(new Map()); onClose(); };
  return (
    <Modal
      open
      wide
      title="Add questions from the bank"
      onClose={close}
      labelledBy="qm-picker-title"
      footer={
        <>
          <Button variant="ghost" onClick={close}>Cancel</Button>
          <Button disabled={picked.size === 0} onClick={done}>Add {plural(picked.size, "question")}</Button>
        </>
      }
    >
      <QuestionBank storageKey="question-picker" selectable selected={new Set(picked.keys())} onToggle={toggle} disabledIds={existingIds} />
    </Modal>
  );
};
export default QuestionPickerModal;
