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

/**
 * Content image: the uploaded media-library image when `storageKey` is set, otherwise the bundled default
 * illustration (`fallback`), otherwise nothing. Alt is empty (decorative) because content has no alt-text field.
 */
export const ContentImage = ({ storageKey, fallback, className }) => {
  const src = mediaUrl(storageKey) || fallback;
  return src ? <img src={src} alt="" loading="lazy" className={className} /> : null;
};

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

/** Question and answer list. Native disclosure elements: keyboard and screen-reader friendly, no script state. */
export const FaqList = ({ items }) => (
  <div className="mx-auto max-w-3xl divide-y divide-slate-200 rounded-qm border border-slate-200 bg-qm-surface">
    {(items || []).map((q, i) => (
      <details key={i} className="group px-qm-4 py-qm-3">
        <summary className="cursor-pointer list-none text-lg font-semibold text-qm-text focus:outline-none focus-visible:ring-2 focus-visible:ring-qm-primary">
          <span className="flex items-center justify-between gap-3">
            {q.question}
            <span aria-hidden="true" className="text-qm-primary transition-transform group-open:rotate-45">+</span>
          </span>
        </summary>
        <p className="mt-2 whitespace-pre-line text-qm-muted-text">{q.answer}</p>
      </details>
    ))}
  </div>
);
