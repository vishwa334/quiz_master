import React, { useEffect, useState } from "react";
import PublicLayout from "./PublicLayout";
import Card from "../../components/ui/Card";
import Badge from "../../components/ui/Badge";
import Button from "../../components/ui/Button";
import SafeLink from "../../components/ui/SafeLink";
import { ContentButton, ContentImage, Section } from "./parts";
import useSiteContent, { visibleSection } from "../../content/useSiteContent";
import useSession from "../../lib/useSession";
import { getToken } from "../../lib/session";
import quizzesServices from "../../services/quizzesServices";

const LatestQuizzes = () => {
  const { loggedIn } = useSession();
  const [quizzes, setQuizzes] = useState(null);
  useEffect(() => {
    if (!loggedIn) return undefined;
    let live = true;
    quizzesServices
      .fetchQuizzes(getToken(), null)
      .then((data) => live && setQuizzes(Array.isArray(data) ? data.slice(0, 3) : []))
      .catch(() => live && setQuizzes([]));
    return () => {
      live = false;
    };
  }, [loggedIn]);

  if (!loggedIn) {
    return (
      <Section title="Quizzes" subtitle="Create a free account to see and take the quizzes available to you.">
        <div className="text-center"><Button to="/register">Create an account</Button></div>
      </Section>
    );
  }
  if (!quizzes || quizzes.length === 0) return null;
  return (
    <Section title="Latest quizzes">
      <div className="grid gap-qm-4 md:grid-cols-3">
        {quizzes.map((q) => (
          <Card key={q.quizId}>
            <h3 className="text-lg font-bold">{q.title}</h3>
            <p className="text-sm text-qm-muted-text">{q.category && q.category.title}</p>
            <Button to={`/quizManual?quizId=${q.quizId}`} size="sm" className="mt-qm-4">Start</Button>
          </Card>
        ))}
      </div>
    </Section>
  );
};

/** The home page; `sections` lets the admin preview render it with draft content. */
export const HomeView = ({ sections }) => {
  const hero = visibleSection(sections, "hero");
  const audiences = visibleSection(sections, "audiences");
  const how = visibleSection(sections, "how_it_works");
  const features = visibleSection(sections, "features");
  const cta = visibleSection(sections, "cta");
  return (
    <>
      {hero && (
        <section className="bg-gradient-to-b from-indigo-50 to-qm-bg">
          <div className="mx-auto grid max-w-6xl items-center gap-qm-8 px-qm-4 py-qm-12 md:grid-cols-2 md:py-24">
            <div>
              <h1 className="text-4xl font-bold leading-tight text-qm-text md:text-5xl">{hero.headline}</h1>
              <p className="mt-qm-4 whitespace-pre-line text-lg text-qm-muted-text">{hero.subheadline}</p>
              <div className="mt-qm-6 flex flex-wrap gap-qm-3">
                {(hero.ctas || []).map((c, i) => (
                  <ContentButton key={i} label={c.label} link={c.link} size="lg" variant={i === 0 ? "primary" : i === 1 ? "accent" : "secondary"} />
                ))}
              </div>
            </div>
            <ContentImage storageKey={hero.image} className="w-full rounded-qm shadow-qm-md" />
          </div>
        </section>
      )}
      {audiences && (
        <Section title={audiences.title} subtitle={audiences.subtitle}>
          <div className="grid gap-qm-4 sm:grid-cols-2 lg:grid-cols-4">
            {(audiences.items || []).map((a, i) => (
              <Card key={i} className="flex flex-col">
                <ContentImage storageKey={a.image} className="mb-qm-3 h-32 w-full rounded-qm object-cover" />
                <h3 className="text-lg font-bold">{a.title}</h3>
                <p className="mt-2 flex-1 whitespace-pre-line text-sm text-qm-muted-text">{a.text}</p>
                {a.linkLabel && (
                  <SafeLink to={a.link} className="mt-qm-4 text-sm font-semibold text-qm-primary">{a.linkLabel}</SafeLink>
                )}
              </Card>
            ))}
          </div>
        </Section>
      )}
      {how && (
        <Section title={how.title} subtitle={how.subtitle} tone="tint">
          <ol className="grid gap-qm-4 md:grid-cols-3">
            {(how.steps || []).map((s, i) => (
              <li key={i} className="rounded-qm bg-qm-surface p-qm-6 shadow-qm-sm">
                <span className="flex h-9 w-9 items-center justify-center rounded-full bg-qm-primary font-heading font-bold text-white" aria-hidden="true">{i + 1}</span>
                <h3 className="mt-qm-3 text-lg font-bold">{s.title}</h3>
                <p className="mt-1 whitespace-pre-line text-sm text-qm-muted-text">{s.text}</p>
              </li>
            ))}
          </ol>
        </Section>
      )}
      {features && (
        <Section title={features.title} subtitle={features.subtitle}>
          <div className="grid gap-qm-4 sm:grid-cols-2 lg:grid-cols-3">
            {(features.items || []).map((f, i) => (
              <Card key={i}>
                <div className="flex items-center justify-between gap-2">
                  <h3 className="text-lg font-bold">{f.title}</h3>
                  {f.comingSoon && <Badge tone="warning">Coming soon</Badge>}
                </div>
                <p className="mt-2 whitespace-pre-line text-sm text-qm-muted-text">{f.text}</p>
              </Card>
            ))}
          </div>
        </Section>
      )}
      <LatestQuizzes />
      {cta && (
        <section className="bg-qm-primary py-qm-12 text-white">
          <div className="mx-auto max-w-3xl px-qm-4 text-center">
            <h2 className="text-3xl font-bold">{cta.headline}</h2>
            <p className="mt-2 whitespace-pre-line text-indigo-100">{cta.text}</p>
            <div className="mt-qm-6">
              <ContentButton label={cta.buttonLabel} link={cta.buttonLink} size="lg" variant="secondary" />
            </div>
          </div>
        </section>
      )}
    </>
  );
};

const HomePage = ({ sections: override }) => {
  const { sections } = useSiteContent("home", override);
  return (
    <PublicLayout title="Home" description="Quiz Master: quizzes, exams and learning for colleges, teachers and creators.">
      <HomeView sections={sections} />
    </PublicLayout>
  );
};
export default HomePage;
