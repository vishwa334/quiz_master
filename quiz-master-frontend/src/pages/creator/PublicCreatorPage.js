import React, { useEffect, useState } from "react";
import { useNavigate, useParams } from "react-router-dom";
import PublicLayout from "../public/PublicLayout";
import Card from "../../components/ui/Card";
import Button from "../../components/ui/Button";
import Badge from "../../components/ui/Badge";
import { ILLUSTRATIONS } from "../../assets/illustrations";
import { fmtDate } from "../../lib/format";
import PublicQuizExplorer from "../../components/quiz/PublicQuizExplorer";
import creatorServices from "../../services/creatorServices";

const LINKS = [
  ["website", "Website"],
  ["youtube", "YouTube"],
  ["linkedin", "LinkedIn"],
];
const isHttps = (u) => /^https:\/\//i.test(u || "");
const short = (t, n) => (t && t.length > n ? `${t.slice(0, n - 1).trim()}...` : t || "");

/** A creator's public page: /creator/:slug. Old links redirect, suspended creators show "not available". */
const PublicCreatorPage = () => {
  const { slug } = useParams();
  const navigate = useNavigate();
  const [state, setState] = useState({ status: "loading", creator: null });

  useEffect(() => {
    let alive = true;
    setState({ status: "loading", creator: null });
    creatorServices
      .getPublic(slug)
      .then((data) => {
        if (!alive) return;
        if (data && data.redirectTo) navigate(`/creator/${data.redirectTo}`, { replace: true });
        else setState({ status: "ready", creator: data });
      })
      .catch((e) => {
        if (!alive) return;
        const api = e.api || {};
        setState({ status: api.code === "CREATOR_UNAVAILABLE" ? "unavailable" : api.status === 404 ? "missing" : "error", creator: null });
      });
    return () => {
      alive = false;
    };
  }, [slug, navigate]);

  const { status, creator } = state;
  const title = creator ? `${creator.displayName} - creator` : status === "ready" ? "Creator" : "Creator page";
  const description = creator ? short(creator.bio, 150) || `${creator.displayName} on Quiz Master.` : "A creator on Quiz Master.";

  return (
    <PublicLayout title={title} description={description}>
      <div className="mx-auto max-w-3xl px-qm-4 py-qm-8">
        {status === "loading" && <p role="status" className="py-qm-8 text-center text-qm-muted-text">Loading...</p>}
        {status === "unavailable" && (
          <Card className="text-center">
            <h1 className="text-2xl font-bold">This creator page is not available</h1>
            <p className="mt-2 text-qm-muted-text">The creator may have paused their page. Please check back later.</p>
            <div className="mt-qm-4"><Button to="/">Back to home</Button></div>
          </Card>
        )}
        {status === "missing" && (
          <Card className="text-center">
            <h1 className="text-2xl font-bold">Page not found</h1>
            <p className="mt-2 text-qm-muted-text">We could not find a creator at this address. Check the link and try again.</p>
            <div className="mt-qm-4"><Button to="/">Back to home</Button></div>
          </Card>
        )}
        {status === "error" && <p role="alert" className="py-qm-8 text-center font-semibold text-qm-danger">Could not load this page. Please try again.</p>}
        {status === "ready" && creator && (
          <article>
            <div className="flex flex-wrap items-center gap-qm-6">
              <img src={creator.photoUrl || ILLUSTRATIONS.audiences[3]} alt={creator.photoUrl ? `Photo of ${creator.displayName}` : ""} className="h-32 w-32 rounded-full border border-qm-border bg-white object-cover" />
              <div>
                <h1 className="text-3xl font-bold text-qm-text">{creator.displayName}</h1>
                <p className="mt-1 text-sm text-qm-muted-text">Creator since {fmtDate(creator.memberSince)}</p>
              </div>
            </div>
            {creator.bio && <p className="mt-qm-6 whitespace-pre-line text-lg">{creator.bio}</p>}
            {creator.qualifications && (
              <section className="mt-qm-6" aria-labelledby="qm-quals">
                <h2 id="qm-quals" className="text-lg font-bold">Qualifications</h2>
                <p className="mt-1 whitespace-pre-line text-qm-muted-text">{creator.qualifications}</p>
              </section>
            )}
            {creator.subjects && creator.subjects.length > 0 && (
              <section className="mt-qm-6" aria-labelledby="qm-subjects">
                <h2 id="qm-subjects" className="text-lg font-bold">Subjects</h2>
                <ul className="mt-2 flex flex-wrap gap-2">{creator.subjects.map((s) => <li key={s}><Badge tone="primary">{s}</Badge></li>)}</ul>
              </section>
            )}
            {creator.links && LINKS.some(([k]) => isHttps(creator.links[k])) && (
              <section className="mt-qm-6" aria-labelledby="qm-links">
                <h2 id="qm-links" className="text-lg font-bold">Find me online</h2>
                <ul className="mt-2 space-y-1">
                  {LINKS.filter(([k]) => isHttps(creator.links[k])).map(([k, label]) => (
                    <li key={k}>
                      <a href={creator.links[k]} target="_blank" rel="noopener noreferrer nofollow" className="font-semibold text-qm-primary underline">{label}</a>
                    </li>
                  ))}
                </ul>
              </section>
            )}
            <section className="mt-qm-8" aria-labelledby="qm-quizzes">
              <h2 id="qm-quizzes" className="mb-qm-3 text-lg font-bold">Quizzes by {creator.displayName}</h2>
              <PublicQuizExplorer ownerSlug={creator.slug || slug} filters={false} storageKey="creator-public-quizzes" emptyText="No public quizzes yet." />
            </section>
          </article>
        )}
      </div>
    </PublicLayout>
  );
};
export default PublicCreatorPage;
