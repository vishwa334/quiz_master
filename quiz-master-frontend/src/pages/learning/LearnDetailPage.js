import React, { useEffect, useState } from "react";
import { Link, useLocation, useNavigate, useParams } from "react-router-dom";
import PublicLayout from "../public/PublicLayout";
import Badge from "../../components/ui/Badge";
import Button from "../../components/ui/Button";
import Card from "../../components/ui/Card";
import CopyButton from "../../components/ui/CopyButton";
import EmptyState from "../../components/ui/EmptyState";
import SafeHtml from "../../components/learning/SafeHtml";
import learningServices from "../../services/learningServices";
import SecureImage from "../../components/ui/SecureImage";
import useSession from "../../lib/useSession";
import { saveBlob } from "../../lib/download";
import { fmtDate } from "../../lib/format";
import { plural } from "../../lib/plural";
import { returnToQuery } from "../../lib/returnTo";
import { fmtBytes, kindFromWord, kindLabel, learningMessage, VISIBILITY_LABEL } from "../../lib/learningRules";

const VIDEO = /^https:\/\/(www\.)?(youtube\.com|youtube-nocookie\.com)\/embed\/[\w-]+$/;

/** /learn/{tutorial|blog|note}/{slug}: the content, related quizzes, download (notes) and share. Old links redirect. */
const LearnDetailPage = () => {
  const { kind, slug } = useParams();
  const navigate = useNavigate();
  const location = useLocation();
  const { loggedIn } = useSession();
  const k = kindFromWord(kind);
  const [state, setState] = useState({ status: "loading", detail: null });
  const [dl, setDl] = useState({ busy: false, error: null, login: false });

  useEffect(() => {
    let live = true;
    setState({ status: "loading", detail: null });
    if (!k) { setState({ status: "missing", detail: null }); return undefined; }
    learningServices
      .detail(k.word, slug)
      .then((d) => {
        if (!live) return;
        if (d && d.redirectTo) navigate(`/learn/${k.word}/${d.redirectTo}`, { replace: true });
        else setState({ status: "ready", detail: d });
      })
      .catch((e) => live && setState({ status: e.api && e.api.status === 404 ? "missing" : "error", detail: null }));
    return () => { live = false; };
  }, [k, slug, navigate]);

  const download = async (card) => {
    setDl({ busy: true, error: null, login: false });
    try {
      const blob = await learningServices.download(card.id);
      saveBlob(blob, `${card.slug || "note"}.pdf`);
      setDl({ busy: false, error: null, login: false });
    } catch (e) {
      const login = e.api && e.api.code === "LOGIN_REQUIRED";
      setDl({ busy: false, error: learningMessage(e, "Could not download the note."), login });
    }
  };

  const title = state.detail ? state.detail.card.title : "Learn";
  const summary = state.detail ? state.detail.card.summary : undefined;
  return (
    <PublicLayout title={title} description={summary || "Learning content on Quiz Master."}>
      <div className="mx-auto max-w-3xl px-qm-4 py-qm-8">
        {state.status === "loading" && <p role="status" className="text-qm-muted-text">Loading...</p>}
        {state.status === "missing" && <EmptyState title="We could not find that" text="It may have been removed, or it is not shared with you." action={<Button to="/learn">Browse learning content</Button>} />}
        {state.status === "error" && <p role="alert" className="font-semibold text-qm-danger">Could not load this page. Please try again.</p>}
        {state.status === "ready" && (() => {
          const { card, bodyHtml, videoUrl, relatedQuizzes, shareUrl } = state.detail;
          const link = shareUrl || `${window.location.origin}${location.pathname}`;
          return (
            <article>
              <p className="text-sm"><Link to={`/learn/${(kindFromWord(card.kind.toLowerCase()) || k).plural}`} className="font-semibold text-qm-primary">All {(kindFromWord(card.kind.toLowerCase()) || k).plural}</Link></p>
              <div className="mt-qm-2 flex flex-wrap items-center gap-1.5">
                <Badge tone="primary">{kindLabel(card.kind)}</Badge>
                {card.categoryTitle && <Badge>{card.categoryTitle}</Badge>}
                {card.visibility && card.visibility !== "PUBLIC" && <Badge tone="warning">{VISIBILITY_LABEL[card.visibility]}</Badge>}
              </div>
              <h1 className="mt-qm-2 text-3xl font-bold text-qm-text">{card.title}</h1>
              <p className="mt-1 text-sm text-qm-muted-text">
                {card.ownerName || card.authorName ? `By ${card.ownerName || card.authorName}` : ""}{card.publishedAt ? ` | ${fmtDate(card.publishedAt)}` : ""}
                {card.readingMinutes ? ` | ${card.readingMinutes} min read` : ""} | {plural(card.viewCount, "view")}
              </p>
              {card.coverUrl && <SecureImage src={card.coverUrl} alt="" className="mt-qm-4 max-h-80 w-full rounded-qm object-cover" />}
              {card.summary && <p className="mt-qm-4 text-lg text-qm-muted-text">{card.summary}</p>}

              {card.kind === "NOTE" && (
                <Card className="mt-qm-4">
                  <p className="font-semibold">PDF note{card.pageCount ? `, ${plural(card.pageCount, "page")}` : ""}{card.sizeBytes ? `, ${fmtBytes(card.sizeBytes)}` : ""}</p>
                  <p className="text-sm text-qm-muted-text">{plural(card.downloadCount, "download")}</p>
                  <div className="mt-qm-3 flex flex-wrap items-center gap-qm-2">
                    <Button loading={dl.busy} onClick={() => download(card)}>Download PDF</Button>
                    {dl.login && !loggedIn && <Button to={`/login${returnToQuery(location.pathname)}`} variant="secondary">Log in</Button>}
                  </div>
                  {dl.error && <p role="alert" className="mt-qm-2 text-sm font-semibold text-qm-danger">{dl.error}</p>}
                </Card>
              )}

              {videoUrl && VIDEO.test(videoUrl) && (
                <div className="mt-qm-4 aspect-video w-full overflow-hidden rounded-qm">
                  <iframe src={videoUrl} title={`Video: ${card.title}`} className="h-full w-full" loading="lazy" referrerPolicy="strict-origin-when-cross-origin" allow="encrypted-media; picture-in-picture" allowFullScreen />
                </div>
              )}
              {bodyHtml && <SafeHtml html={bodyHtml} className="mt-qm-6 text-qm-text" />}

              {card.tags && card.tags.length > 0 && (
                <ul className="mt-qm-6 flex flex-wrap gap-2" aria-label="Tags">
                  {card.tags.map((t) => <li key={t}><Badge tone="neutral">{t}</Badge></li>)}
                </ul>
              )}

              <div className="mt-qm-6 flex flex-wrap items-center gap-qm-2" aria-label="Share">
                <span className="text-sm font-semibold">Share:</span>
                <CopyButton value={link} label="Copy link" />
                <input readOnly aria-label="Link to share" value={link} onFocus={(e) => e.target.select()} className="min-w-[10rem] flex-1 rounded-qm border border-slate-300 px-2 py-1 text-sm" />
              </div>

              {relatedQuizzes && relatedQuizzes.length > 0 && (
                <section className="mt-qm-8" aria-labelledby="related-quizzes">
                  <h2 id="related-quizzes" className="text-xl font-bold">Practise with these quizzes</h2>
                  <ul className="mt-qm-3 grid gap-qm-3 sm:grid-cols-2">
                    {relatedQuizzes.map((q) => (
                      <li key={q.id}>
                        <Card className="flex items-center justify-between gap-qm-2 !p-qm-4">
                          <span className="font-semibold">{q.title}</span>
                          <Button size="sm" to={`/quiz/${q.slug}`} aria-label={`View quiz ${q.title}`}>View quiz</Button>
                        </Card>
                      </li>
                    ))}
                  </ul>
                </section>
              )}
            </article>
          );
        })()}
      </div>
    </PublicLayout>
  );
};
export default LearnDetailPage;
