import React from "react";
import Modal from "../ui/Modal";
import Button from "../ui/Button";
import { bulkErrorText } from "../../lib/emailLabels";

/** Summary of a bulk member action: how many worked and why the others did not. */
const BulkResultModal = ({ result, nameOf, onClose }) => {
  if (!result) return null;
  const failures = result.results.filter((r) => !r.ok);
  return (
    <Modal open title={`${result.label}: ${result.okCount} done, ${result.failedCount} not done`} onClose={onClose} footer={<Button onClick={onClose}>Close</Button>}>
      <p role="status">{result.okCount} of {result.results.length} people were changed.</p>
      {failures.length > 0 && (
        <>
          <h3 className="mt-qm-4 font-bold">Not changed</h3>
          <ul className="mt-qm-2 space-y-qm-2">
            {failures.map((f) => (
              <li key={f.membershipId} className="rounded-qm bg-red-50 p-qm-3 text-red-900">
                <span className="font-semibold">{nameOf(f.membershipId)}</span>: {bulkErrorText(f)}
              </li>
            ))}
          </ul>
        </>
      )}
    </Modal>
  );
};
export default BulkResultModal;
