import React, { useMemo } from "react";
import { cleanHtml } from "../../lib/learningRules";

/** Rendered rich text. Always cleaned with DOMPurify first (never raw server or editor HTML). */
const SafeHtml = ({ html, className = "" }) => {
  const safe = useMemo(() => cleanHtml(html), [html]);
  return <div className={`qm-richtext ${className}`} dangerouslySetInnerHTML={{ __html: safe }} />;
};
export default SafeHtml;
