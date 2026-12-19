import React, { useState } from "react";
import PageHeader from "../../components/ui/PageHeader";
import CollectionView from "../../components/ui/CollectionView";
import ActionMenu from "../../components/ui/ActionMenu";
import Badge from "../../components/ui/Badge";
import Button from "../../components/ui/Button";
import LearningReviewModal from "../../components/learning/LearningReviewModal";
import { useLearningAdminActions } from "../../components/learning/useLearningActions";
import learningServices from "../../services/learningServices";
import useCursorList from "../../lib/useCursorList";
import usePageMeta from "../../lib/usePageMeta";
import { fmtDate } from "../../lib/format";
import { kindLabel, VISIBILITY_LABEL } from "../../lib/learningRules";

const rowKey = (r) => `${r.itemId}-${r.revisionId || "new"}`;

/** Platform admin: new submissions and edits of published items waiting for a decision (oldest first). */
const AdminLearningReviewPage = () => {
  usePageMeta("Learning review");
  const list = useCursorList(learningServices.reviewQueue, {}, { limit: 20 });
  const [preview, setPreview] = useState(null);
  const { itemsFor, dialogs } = useLearningAdminActions({ onChanged: () => list.reload(), onPreview: setPreview });
  const rowActions = (r) => itemsFor(r, ["APPROVE", "REJECT"]).concat([]);

  const columns = [
    { key: "title", header: "Title", render: (r) => <button type="button" className="text-left font-semibold text-qm-primary hover:underline" onClick={() => setPreview(r)}>{r.title}</button> },
    { key: "type", header: "Request", render: (r) => <Badge tone={r.type === "REVISION" || r.revisionId ? "warning" : "primary"}>{r.revisionId ? "Edit of live item" : "New submission"}</Badge> },
    { key: "kind", header: "Type", render: (r) => kindLabel(r.kind) },
    { key: "owner", header: "Owner", render: (r) => <span>{r.ownerName}<span className="block text-xs text-qm-muted-text">{r.authorName}</span></span> },
    { key: "visibility", header: "Audience", render: (r) => VISIBILITY_LABEL[r.visibility] || r.visibility },
    { key: "submitted", header: "Submitted", render: (r) => fmtDate(r.submittedAt) },
    { key: "actions", header: "Actions", render: (r) => <ActionMenu label={`Actions for ${r.title}`} actions={rowActions(r)} /> },
  ];

  return (
    <div>
      <PageHeader title="Learning review" subtitle="Public content from creators is published only after you approve it." actions={<Button variant="secondary" to="/admin/learning">All learning content</Button>} />
      <CollectionView
        storageKey="admin-learning-review"
        caption="Waiting for review"
        columns={columns}
        items={list.items}
        getKey={rowKey}
        loading={list.loading}
        error={list.error}
        hasMore={list.hasMore}
        onLoadMore={list.loadMore}
        emptyTitle="Nothing waiting"
        emptyText="New submissions and edits to live content appear here."
      />
      <LearningReviewModal target={preview} onClose={() => setPreview(null)} actions={(r) => itemsFor(r, ["APPROVE", "REJECT"])} />
      {dialogs}
    </div>
  );
};
export default AdminLearningReviewPage;
