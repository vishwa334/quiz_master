import React from "react";
import Button from "../../components/ui/Button";
import { mediaUrl } from "../../content/useSiteContent";

const isInternal = (l) => typeof l === "string" && l.startsWith("/") && !l.startsWith("//");
const isExternal = (l) => typeof l === "string" && /^https:\/\//i.test(l);

/** Button for a link from editable content. Renders nothing when the label or link is empty/invalid. */
export const ContentButton = ({ label, link, ...rest }) => {
  if (!label) return null;
  if (isInternal(link)) return <Button to={link} {...rest}>{label}</Button>;
  if (isExternal(link)) return <Button href={link} target="_blank" {...rest}>{label}</Button>;
  return null;
};

/** Content image from the media library; alt is empty (decorative) because content has no alt-text field. */
export const ContentImage = ({ storageKey, className }) =>
  storageKey ? <img src={mediaUrl(storageKey)} alt="" loading="lazy" className={className} /> : null;

/** Standard page section: centred title + subtitle, then content. Text is always rendered as plain text. */
export const Section = ({ title, subtitle, children, tone = "plain", id }) => (
  <section id={id} className={tone === "tint" ? "bg-indigo-50/60 py-qm-12" : "py-qm-12"}>
    <div className="mx-auto max-w-6xl px-qm-4">
      {(title || subtitle) && (
        <div className="mx-auto mb-qm-8 max-w-2xl text-center">
          {title && <h2 className="text-3xl font-bold text-qm-text">{title}</h2>}
          {subtitle && <p className="mt-2 whitespace-pre-line text-qm-muted-text">{subtitle}</p>}
        </div>
      )}
      {children}
    </div>
  </section>
);

/** Page title block for the simple content pages. */
export const PageIntro = ({ title, intro, children }) => (
  <div className="mx-auto max-w-3xl px-qm-4 pt-qm-12">
    <h1 className="text-4xl font-bold text-qm-text">{title}</h1>
    {intro && <p className="mt-qm-4 whitespace-pre-line text-lg text-qm-muted-text">{intro}</p>}
    {children}
  </div>
);
