import React from "react";
import SafeLink from "./SafeLink";

/** Footer content comes from the home page "footer" section (admin editable); `content` null = nothing to show. */
const PublicFooter = ({ content }) => {
  if (!content || content.visible === false) return null;
  const links = content.links || [];
  return (
    <footer className="mt-qm-12 border-t border-qm-border bg-qm-surface">
      <div className="mx-auto flex max-w-6xl flex-col gap-qm-4 px-qm-4 py-qm-8 md:flex-row md:items-start md:justify-between">
        <div className="max-w-md">
          <p className="font-heading text-lg font-bold text-qm-primary">Quiz Master</p>
          {content.tagline && <p className="mt-1 text-sm text-qm-muted-text">{content.tagline}</p>}
        </div>
        {links.length > 0 && (
          <nav aria-label="Footer">
            <ul className="flex flex-wrap gap-x-qm-6 gap-y-qm-2">
              {links.map((l, i) => (
                <li key={i}>
                  <SafeLink to={l.link} className="text-sm font-semibold text-qm-text hover:text-qm-primary">{l.label}</SafeLink>
                </li>
              ))}
            </ul>
          </nav>
        )}
      </div>
      {content.copyright && (
        <p className="border-t border-qm-border py-qm-4 text-center text-xs text-qm-muted-text">
          &copy; {new Date().getFullYear()} {content.copyright}
        </p>
      )}
    </footer>
  );
};
export default PublicFooter;
