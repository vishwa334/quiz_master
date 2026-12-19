import React from "react";
import { Link } from "react-router-dom";
import Badge from "../ui/Badge";
import Button from "../ui/Button";
import SecureImage from "../ui/SecureImage";
import { fmtDate } from "../../lib/format";
import { plural } from "../../lib/plural";
import { cardPath, fmtBytes, kindLabel, VISIBILITY_LABEL } from "../../lib/learningRules";

const KIND_TONE = { TUTORIAL: "primary", BLOG: "accent", NOTE: "warning" };

/** One published tutorial, blog or PDF note as a card (same design as the quiz card): cover, kind, title, summary, figures. */
const LearningCard = ({ item, showVisibility = false }) => {
  const to = cardPath(item);
  const figures = [];
  if (item.kind === "NOTE") {
    if (item.pageCount) figures.push(plural(item.pageCount, "page"));
    if (item.sizeBytes) figures.push(fmtBytes(item.sizeBytes));
    figures.push(plural(item.downloadCount || 0, "download"));
  } else {
    if (item.readingMinutes) figures.push(`${item.readingMinutes} min read`);
    figures.push(plural(item.viewCount || 0, "view"));
  }
  return (
    <article className="group relative flex h-full flex-col overflow-hidden rounded-qm border border-qm-border bg-qm-surface shadow-qm-sm transition duration-200 hover:-translate-y-0.5 hover:shadow-qm-md focus-within:shadow-qm-md">
      <SecureImage src={item.coverUrl} alt="" loading="lazy" className="h-36 w-full object-cover" fallback={<div aria-hidden="true" className="h-1.5 bg-gradient-to-r from-qm-primary via-qm-primary-600 to-qm-accent" />} />
      <div className="flex flex-1 flex-col p-qm-4">
        <div className="flex flex-wrap items-center gap-1.5">
          <Badge tone={KIND_TONE[item.kind] || "neutral"}>{kindLabel(item.kind)}</Badge>
          {item.categoryTitle && <Badge tone="neutral">{item.categoryTitle}</Badge>}
          {showVisibility && item.visibility && item.visibility !== "PUBLIC" && <Badge tone="warning">{VISIBILITY_LABEL[item.visibility]}</Badge>}
        </div>
        <h3 className="mt-2 text-lg font-bold leading-snug text-qm-text">
          <Link to={to} className="text-qm-text no-underline hover:text-qm-primary">{item.title}</Link>
        </h3>
        {item.summary && (
          <p className="mt-1 flex-1 text-sm text-qm-muted-text" style={{ display: "-webkit-box", WebkitLineClamp: 3, WebkitBoxOrient: "vertical", overflow: "hidden" }} title={item.summary}>{item.summary}</p>
        )}
        <p className="mt-qm-3 text-sm text-qm-muted-text">
          {item.ownerName || item.authorName ? `By ${item.ownerName || item.authorName}` : ""}{item.publishedAt ? ` | ${fmtDate(item.publishedAt)}` : ""}
        </p>
        <ul className="mt-1 flex flex-wrap gap-x-qm-4 text-sm text-qm-muted-text">
          {figures.map((f) => <li key={f}>{f}</li>)}
        </ul>
        <div className="mt-qm-4">
          <Button to={to} aria-label={`${item.kind === "NOTE" ? "Open note" : "Read"} ${item.title}`}>{item.kind === "NOTE" ? "Open note" : "Read"}</Button>
        </div>
      </div>
    </article>
  );
};
export default LearningCard;
