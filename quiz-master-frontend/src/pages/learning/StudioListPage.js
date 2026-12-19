import React, { useRef } from "react";
import { useNavigate } from "react-router-dom";
import PageHeader from "../../components/ui/PageHeader";
import Button from "../../components/ui/Button";
import LearningItemList from "../../components/learning/LearningItemList";
import useLearningActions from "../../components/learning/useLearningActions";
import learningServices from "../../services/learningServices";
import usePageMeta from "../../lib/usePageMeta";
import { authorPath, KINDS } from "../../lib/learningRules";

/** Author studio: my tutorials, blogs and PDF notes (a college admin sees the whole college's). */
const StudioListPage = () => {
  usePageMeta("Learning studio");
  const navigate = useNavigate();
  const listRef = useRef(null);
  const { itemsFor, dialogs } = useLearningActions({
    onEdit: (item) => navigate(authorPath(item)),
    onChanged: () => listRef.current && listRef.current.reload(),
  });
  const create = KINDS.map((k, i) => <Button key={k.value} variant={i === 0 ? "primary" : "secondary"} to={`/studio/learning/new?kind=${k.value}`}>New {k.label.toLowerCase()}</Button>);
  return (
    <div>
      <PageHeader title="Learning studio" subtitle="Write tutorials and blogs, or upload PDF notes, and share them with readers." actions={create} />
      <LearningItemList fetcher={learningServices.list} storageKey="studio-learning" actionsFor={itemsFor} listRef={listRef} emptyAction={<div className="flex flex-wrap justify-center gap-qm-2">{create}</div>} />
      {dialogs}
    </div>
  );
};
export default StudioListPage;
