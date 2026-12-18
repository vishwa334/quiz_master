import React from "react";
import Button from "../ui/Button";
import CopyButton from "../ui/CopyButton";

/** Share a link: copy, WhatsApp, and the phone's own share sheet when the browser has one. */
const ShareButtons = ({ url, title }) => {
  const text = `${title} - ${url}`;
  const canShare = typeof navigator !== "undefined" && typeof navigator.share === "function";
  return (
    <div className="flex flex-wrap items-center gap-qm-2" role="group" aria-label="Share this quiz">
      <CopyButton value={url} label="Copy link" />
      <Button size="sm" variant="secondary" href={`https://wa.me/?text=${encodeURIComponent(text)}`} target="_blank">WhatsApp</Button>
      {canShare && <Button size="sm" variant="secondary" onClick={() => navigator.share({ title, url }).catch(() => {})}>Share...</Button>}
    </div>
  );
};
export default ShareButtons;
