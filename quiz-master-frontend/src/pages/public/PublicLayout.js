import React from "react";
import PublicNavbar from "../../components/ui/PublicNavbar";
import PublicFooter from "../../components/ui/PublicFooter";
import useSiteContent, { visibleSection } from "../../content/useSiteContent";
import usePageMeta from "../../lib/usePageMeta";

/** Navbar + footer around a public page. Sets the tab title and meta description. */
const PublicLayout = ({ title, description, children, narrow = false }) => {
  usePageMeta(title, description);
  const { sections } = useSiteContent("home");
  return (
    <div className="min-h-screen bg-qm-bg">
      <PublicNavbar />
      <main id="qm-main" className={narrow ? "mx-auto max-w-2xl px-qm-4 py-qm-8" : ""}>{children}</main>
      <PublicFooter content={visibleSection(sections, "footer")} />
    </div>
  );
};
export default PublicLayout;
