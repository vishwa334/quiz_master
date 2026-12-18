import React from "react";
import PublicLayout from "./PublicLayout";
import Card from "../../components/ui/Card";
import Badge from "../../components/ui/Badge";
import FormField from "../../components/ui/FormField";
import Button from "../../components/ui/Button";
import { ContentButton, ContentImage, PageIntro } from "./parts";
import useSiteContent, { visibleSection } from "../../content/useSiteContent";
import { ILLUSTRATIONS } from "../../assets/illustrations";
import useSession from "../../lib/useSession";
import { creatorWorkspace } from "../../lib/session";

/** Wraps a content page: fetches the page content (or uses `sections` for previews) and renders `View`. */
const makePage = (page, label, View) => {
  const Page = ({ sections: override }) => {
    const { sections } = useSiteContent(page, override);
    const main = visibleSection(sections, "main");
    return (
      <PublicLayout title={(main && main.title) || label} description={main && (main.intro || main.subtitle || main.notice)}>
        {main ? <View main={main} /> : <PageIntro title={label} />}
      </PublicLayout>
    );
  };
  Page.displayName = `${label.replace(/\s/g, "")}Page`;
  return Page;
};

export const AboutView = ({ main }) => (
  <>
    <PageIntro title={main.title} intro={main.intro} />
    <div className="mx-auto max-w-3xl px-qm-4 pb-qm-8">
      <ContentImage storageKey={main.image} fallback={ILLUSTRATIONS.about} className="mt-qm-6 w-full rounded-qm shadow-qm-sm" />
      {(main.sections || []).map((s, i) => (
        <section key={i} className="mt-qm-8">
          <h2 className="text-2xl font-bold">{s.heading}</h2>
          <p className="mt-2 whitespace-pre-line text-qm-muted-text">{s.text}</p>
        </section>
      ))}
    </div>
  </>
);
export const AboutPage = makePage("about", "About", AboutView);

export const PricingView = ({ main }) => (
  <>
    <PageIntro title={main.title} intro={main.subtitle} />
    <div className="mx-auto max-w-5xl px-qm-4 pb-qm-8">
      <div className="mt-qm-8 grid gap-qm-4 md:grid-cols-2">
        {(main.plans || []).map((p, i) => (
          <Card key={i} className={p.highlighted ? "border-2 border-qm-primary" : ""}>
            <div className="flex items-center justify-between gap-2">
              <h2 className="text-xl font-bold">{p.name}</h2>
              {p.highlighted && <Badge tone="primary">For colleges</Badge>}
            </div>
            <p className="mt-1 text-lg font-semibold text-qm-accent-700">{p.priceLabel}</p>
            <p className="mt-2 text-qm-muted-text">{p.description}</p>
            <ul className="mt-qm-4 space-y-1 text-sm">
              {String(p.features || "").split("\n").filter(Boolean).map((f, j) => (
                <li key={j} className="flex gap-2"><span aria-hidden="true" className="text-qm-success-700">&#10003;</span>{f}</li>
              ))}
            </ul>
            <div className="mt-qm-6"><ContentButton label={p.ctaLabel} link={p.ctaLink} variant={p.highlighted ? "primary" : "secondary"} /></div>
          </Card>
        ))}
      </div>
      {main.note && <p className="mt-qm-6 whitespace-pre-line text-center text-sm text-qm-muted-text">{main.note}</p>}
    </div>
  </>
);
export const PricingPage = makePage("pricing", "Pricing", PricingView);

export const ContactView = ({ main }) => {
  const details = [["Email", main.email], ["Phone", main.phone], ["Address", main.address], ["Hours", main.hours]].filter(([, v]) => v);
  return (
    <>
      <PageIntro title={main.title} intro={main.intro} />
      <div className="mx-auto max-w-3xl px-qm-4 pb-qm-8">
        {details.length > 0 && (
          <Card className="mt-qm-6">
            <dl className="space-y-2">
              {details.map(([k, v]) => (
                <div key={k}><dt className="text-sm font-semibold text-qm-muted-text">{k}</dt><dd className="whitespace-pre-line">{v}</dd></div>
              ))}
            </dl>
          </Card>
        )}
        <Card className="mt-qm-6">
          <h2 className="text-lg font-bold">Send us a message</h2>
          <p className="mt-1 text-sm text-qm-muted-text" role="status">{main.formNotice || "Email support is coming soon."}</p>
          <form className="mt-qm-4" onSubmit={(e) => e.preventDefault()} aria-label="Contact form (not available yet)">
            <fieldset disabled>
              <FormField label="Your name" />
              <FormField label="Email" type="email" />
              <FormField label="Message" as="textarea" rows={4} />
              <Button disabled>Send message</Button>
            </fieldset>
          </form>
        </Card>
      </div>
    </>
  );
};
export const ContactPage = makePage("contact", "Contact", ContactView);

export const LegalView = ({ main }) => (
  <>
    <PageIntro title={main.title} />
    <div className="mx-auto max-w-3xl px-qm-4 pb-qm-8">
      {main.notice && (
        <p role="note" className="mt-qm-4 rounded-qm border border-amber-300 bg-amber-50 px-qm-4 py-qm-3 font-semibold text-amber-900">{main.notice}</p>
      )}
      {main.lastUpdated && <p className="mt-qm-3 text-sm text-qm-muted-text">Last updated: {main.lastUpdated}</p>}
      {(main.sections || []).map((s, i) => (
        <section key={i} className="mt-qm-6">
          <h2 className="text-xl font-bold">{s.heading}</h2>
          <p className="mt-2 whitespace-pre-line text-qm-muted-text">{s.text}</p>
        </section>
      ))}
    </div>
  </>
);
export const TermsPage = makePage("terms", "Terms of use", LegalView);
export const PrivacyPage = makePage("privacy", "Privacy policy", LegalView);
export const RefundPage = makePage("refund", "Refund policy", LegalView);

/**
 * "Become a creator" button. The default content link (/register) is smart: logged in -> create the creator profile
 * (or open the existing one); logged out -> register, then continue to creating the profile. A different link
 * set by an administrator is used as written.
 */
export const CreatorCta = ({ label, link }) => {
  const { loggedIn, memberships } = useSession();
  if (!label) return null;
  if (link && link !== "/register") return <ContentButton label={label} link={link} size="lg" />;
  if (loggedIn) {
    return creatorWorkspace(memberships)
      ? <Button to="/creator/dashboard" size="lg">Go to my creator dashboard</Button>
      : <Button to="/become-a-creator/start" size="lg">{label}</Button>;
  }
  return <Button to="/register" state={{ from: "/become-a-creator/start" }} size="lg">{label}</Button>;
};

export const BecomeCreatorView = ({ main }) => (
  <>
    <PageIntro title={main.title} intro={main.intro} />
    <div className="mx-auto max-w-4xl px-qm-4 pb-qm-8">
      <ContentImage storageKey={main.image} fallback={ILLUSTRATIONS.becomeCreator} className="mt-qm-6 w-full rounded-qm shadow-qm-sm" />
      <div className="mt-qm-8 grid gap-qm-4 md:grid-cols-3">
        {(main.benefits || []).map((b, i) => (
          <Card key={i}><h2 className="text-lg font-bold">{b.title}</h2><p className="mt-2 whitespace-pre-line text-sm text-qm-muted-text">{b.text}</p></Card>
        ))}
      </div>
      {main.comingSoonNote && <p role="note" className="mt-qm-6 whitespace-pre-line rounded-qm bg-teal-50 px-qm-4 py-qm-3 text-teal-900">{main.comingSoonNote}</p>}
      <div className="mt-qm-6"><CreatorCta label={main.ctaLabel} link={main.ctaLink} /></div>
    </div>
  </>
);
export const BecomeCreatorPage = makePage("become_creator", "Become a creator", BecomeCreatorView);
