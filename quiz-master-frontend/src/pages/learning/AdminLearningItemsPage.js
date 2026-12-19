import React, { useRef, useState } from "react";
import PageHeader from "../../components/ui/PageHeader";
import Button from "../../components/ui/Button";
import LearningItemList from "../../components/learning/LearningItemList";
import LearningReviewModal from "../../components/learning/LearningReviewModal";
import { useLearningAdminActions } from "../../components/learning/useLearningActions";
import learningServices from "../../services/learningServices";
import usePageMeta from "../../lib/usePageMeta";

/** Platform admin: every learning item on the platform, with take down and restore. */
const AdminLearningItemsPage = () => {
  usePageMeta("All learning content");
  const listRef = useRef(null);
  const [preview, setPreview] = useState(null);
  const { itemsFor, dialogs } = useLearningAdminActions({ onChanged: () => listRef.current && listRef.current.reload(), onPreview: setPreview });
  const actionsFor = (item) => itemsFor(item, item.allowedActions || []);
  return (
    <div>
      <PageHeader
        title="All learning content"
        subtitle="Every tutorial, blog and PDF note on the platform."
        actions={<><Button variant="secondary" to="/admin/learning/review">Review queue</Button><Button variant="secondary" to="/admin/learning/settings">Learning settings</Button></>}
      />
      <LearningItemList fetcher={learningServices.adminList} storageKey="admin-learning-items" actionsFor={actionsFor} onTitleClick={setPreview} showOwner listRef={listRef} emptyText="Nothing has been created yet." />
      <LearningReviewModal target={preview} onClose={() => setPreview(null)} actions={(item, allowed) => itemsFor(item, allowed || [])} />
      {dialogs}
    </div>
  );
};
export default AdminLearningItemsPage;
