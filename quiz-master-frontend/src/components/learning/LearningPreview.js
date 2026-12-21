import React from "react";
import Badge from "../ui/Badge";
import SecureImage from "../ui/SecureImage";
import StatusBadge from "../ui/StatusBadge";
import SafeHtml from "./SafeHtml";
import { fmtDate } from "../../lib/format";
import { fmtBytes, kindLabel, VISIBILITY_LABEL } from "../../lib/learningRules";

/** Read-only preview of an item as readers will see it (body cleaned with DOMPurify). `revision` previews a pending edit instead of the live text. */
const LearningPreview = ({ item, revision }) => {
  const v = revision ? { ...item, ...revision, file: revision.file || item.file, coverUrl: revision.coverUrl || item.coverUrl } : item;
  return (
    <article aria-label="Preview">
      <div className="flex flex-wrap items-center gap-1.5">
        <Badge tone="primary">{kindLabel(item.kind)}</Badge>
        <StatusBadge status={item.status} />
        <Badge tone="neutral">{VISIBILITY_LABEL[item.visibility] || item.visibility}</Badge>
        {item.categoryTitle && <Badge>{item.categoryTitle}</Badge>}
        {revision && <Badge tone="warning">Edit waiting for approval</Badge>}
      </div>
      <h2 className="mt-qm-2 text-2xl font-bold">{v.title}</h2>
      <p className="text-sm text-qm-muted-text">By {item.ownerName || item.authorName}{item.submittedAt ? ` | submitted ${fmtDate(revision ? revision.submittedAt : item.submittedAt)}` : ""}</p>
      {v.coverUrl && <SecureImage src={v.coverUrl} alt="" className="mt-qm-3 max-h-60 w-full rounded-qm object-cover" />}
      {v.summary && <p className="mt-qm-3 text-qm-muted-text">{v.summary}</p>}
      {v.file && <p className="mt-qm-3 text-sm font-semibold">PDF: {v.file.originalName} ({fmtBytes(v.file.sizeBytes)}{v.file.pageCount ? `, ${v.file.pageCount} pages` : ""})</p>}
      {v.videoUrl && <p className="mt-qm-3 text-sm">Video: {v.videoUrl}</p>}
      {v.bodyHtml && <SafeHtml html={v.bodyHtml} className="mt-qm-4" />}
      {item.tags && item.tags.length > 0 && <p className="mt-qm-3 text-sm text-qm-muted-text">Tags: {item.tags.join(", ")}</p>}
    </article>
  );
};
export default LearningPreview;
