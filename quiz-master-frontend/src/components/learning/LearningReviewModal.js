import React, { useEffect, useState } from "react";
import Modal from "../ui/Modal";
import Button from "../ui/Button";
import LearningPreview from "./LearningPreview";
import learningServices from "../../services/learningServices";
import { learningMessage } from "../../lib/learningRules";

/** Admin preview of an item (or of its waiting edit) with Approve / Reject / Take down buttons as the server allows. */
const LearningReviewModal = ({ target, onClose, actions }) => {
  const [state, setState] = useState({ loading: true, item: null, error: null });
  useEffect(() => {
    if (!target) return undefined;
    let live = true;
    setState({ loading: true, item: null, error: null });
    learningServices
      .adminGet(target.itemId || target.id)
      .then((item) => live && setState({ loading: false, item, error: null }))
      .catch((e) => live && setState({ loading: false, item: null, error: learningMessage(e, "Could not load the preview.") }));
    return () => { live = false; };
  }, [target]);
  const { item } = state;
  const offered = item ? actions(target, item.allowedActions) : [];
  return (
    <Modal
      open={!!target}
      title="Preview"
      wide
      onClose={onClose}
      labelledBy="qm-learning-preview"
      footer={offered.filter((a) => a.key !== "preview").map((a) => (
        <Button key={a.key} variant={a.danger ? "danger" : "primary"} onClick={() => { onClose(); a.onClick(); }}>{a.label}</Button>
      ))}
    >
      {state.loading && <p role="status" className="text-qm-muted-text">Loading...</p>}
      {state.error && <p role="alert" className="font-semibold text-qm-danger">{state.error}</p>}
      {item && <LearningPreview item={item} revision={target.revisionId ? item.pendingRevision : undefined} />}
    </Modal>
  );
};
export default LearningReviewModal;
