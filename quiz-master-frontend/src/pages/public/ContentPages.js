import React, { useEffect, useState } from "react";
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
import recoveryServices from "../../services/recoveryServices";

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

const EMPTY_CONTACT = { name: "", email: "", subject: "", message: "", website: "" };

/** The public contact form. Hidden while the platform admin has it switched off. "website" is a honeypot real visitors never see. */
export const ContactForm = () => {
  const [enabled, setEnabled] = useState(null);
  const [form, setForm] = useState(EMPTY_CONTACT);
  const [errors, setErrors] = useState({});
  const [busy, setBusy] = useState(false);
  const [sent, setSent] = useState(false);
  const set = (k) => (e) => setForm((f) => ({ ...f, [k]: e.target.value }));

  useEffect(() => {
    let live = true;
    (async () => {
      try {
        const r = await recoveryServices.contactStatus();
        if (live) setEnabled(!!(r && r.enabled));
      } catch (e) {
        if (live) setEnabled(false);
      }
    })();
    return () => { live = false; };
  }, []);

  if (!enabled) return null;

  const submit = async (e) => {
    e.preventDefault();
    const next = {};
    if (!form.name.trim()) next.name = "Enter your name.";
    if (!/^\S+@\S+\.\S+$/.test(form.email.trim())) next.email = "Enter a valid email address.";
    if (!form.subject.trim()) next.subject = "Enter a subject.";
    if (!form.message.trim()) next.message = "Write your message.";
    setErrors(next);
    if (Object.keys(next).length) return;
    setBusy(true);
    try {
      await recoveryServices.sendContact({ name: form.name.trim(), email: form.email.trim(), subject: form.subject.trim(), message: form.message.trim(), website: form.website });
      setSent(true);
      setForm(EMPTY_CONTACT);
    } catch (err) {
      const api = (err && err.api) || {};
      if (api.code === "CONTACT_DISABLED" || api.status === 404) setEnabled(false);
      else setErrors({ ...(api.fields || {}), form: api.status === 429 ? "Too many messages from your network. Please try again later." : api.message || "Could not send your message. Please try again." });
    } finally {
      setBusy(false);
    }
  };

  return (
    <Card className="mt-qm-6">
      <h2 className="text-lg font-bold">Send us a message</h2>
      {sent ? (
        <div role="status" className="mt-qm-4">
          <p className="rounded-qm bg-green-50 px-qm-4 py-qm-3 font-semibold text-green-900">Thank you. Your message has been sent. We will reply by email.</p>
          <Button variant="secondary" className="mt-qm-4" onClick={() => setSent(false)}>Send another message</Button>
        </div>
      ) : (
        <form className="mt-qm-4" onSubmit={submit} noValidate aria-label="Contact form">
          <FormField label="Your name" required maxLength={200} autoComplete="name" value={form.name} onChange={set("name")} error={errors.name} />
          <FormField label="Email" type="email" required maxLength={255} autoComplete="email" value={form.email} onChange={set("email")} error={errors.email} />
          <FormField label="Subject" required maxLength={200} value={form.subject} onChange={set("subject")} error={errors.subject} />
          <FormField label="Message" as="textarea" rows={5} required maxLength={5000} value={form.message} onChange={set("message")} error={errors.message} />
          {/* Honeypot: off-screen and out of the tab order; a robot fills it in, a person never sees it. */}
          <div aria-hidden="true" style={{ position: "absolute", left: "-10000px", width: 1, height: 1, overflow: "hidden" }}>
            <label>Website<input type="text" name="website" tabIndex={-1} autoComplete="off" value={form.website} onChange={set("website")} data-testid="contact-honeypot" /></label>
          </div>
          {errors.form && <p role="alert" className="mb-qm-4 font-semibold text-qm-danger">{errors.form}</p>}
          <Button type="submit" loading={busy}>Send message</Button>
        </form>
      )}
    </Card>
  );
};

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
        <ContactForm />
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
