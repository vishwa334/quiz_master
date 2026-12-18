import React from "react";
import Modal from "../ui/Modal";
import Button from "../ui/Button";
import HomePage from "../../pages/public/HomePage";
import CollegeRegistrationPage from "../../pages/public/CollegeRegistrationPage";
import {
  AboutPage, PricingPage, ContactPage, TermsPage, PrivacyPage, RefundPage, BecomeCreatorPage,
} from "../../pages/public/ContentPages";

const PAGE_COMPONENTS = {
  home: HomePage,
  about: AboutPage,
  pricing: PricingPage,
  contact: ContactPage,
  terms: TermsPage,
  privacy: PrivacyPage,
  refund: RefundPage,
  become_creator: BecomeCreatorPage,
  college_registration: CollegeRegistrationPage,
};

/**
 * Renders the real public page component with draft content (`sections` = {sectionName: content}).
 * Clearly labelled PREVIEW; links and buttons inside are inert so the admin cannot leave by accident.
 */
const SitePreview = ({ open, page, sections, onClose }) => {
  const Page = PAGE_COMPONENTS[page];
  return (
    <Modal open={open} title="Preview of unpublished changes" onClose={onClose} wide labelledBy="qm-preview-title" footer={<Button onClick={onClose}>Close preview</Button>}>
      <p role="note" className="mb-qm-3 rounded-qm bg-amber-100 p-qm-2 text-center text-sm font-bold uppercase tracking-wide text-amber-900">
        PREVIEW - this is how the page will look. Visitors do not see it until you publish.
      </p>
      <div
        data-testid="site-preview"
        className="pointer-events-none select-none rounded-qm border border-qm-border"
        onClickCapture={(e) => e.preventDefault()}
        aria-label="Page preview"
      >
        {Page ? <Page sections={sections} /> : <p className="p-qm-4">No preview is available for this page.</p>}
      </div>
    </Modal>
  );
};
export default SitePreview;
