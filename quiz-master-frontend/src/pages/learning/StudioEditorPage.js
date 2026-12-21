import React, { useEffect, useMemo, useRef, useState } from "react";
import { useNavigate, useParams, useSearchParams, Link } from "react-router-dom";
import { toast } from "react-toastify";
import PageHeader from "../../components/ui/PageHeader";
import Button from "../../components/ui/Button";
import FormField from "../../components/ui/FormField";
import TagInput from "../../components/ui/TagInput";
import StatusBadge from "../../components/ui/StatusBadge";
import ActionMenu from "../../components/ui/ActionMenu";
import ImageUploader from "../../components/ui/ImageUploader";
import Tabs from "../../components/ui/Tabs";
import MediaLibraryModal from "../../components/site/MediaLibraryModal";
import RichTextEditor from "../../components/learning/RichTextEditor";
import PdfUploader from "../../components/learning/PdfUploader";
import RelatedQuizPicker from "../../components/learning/RelatedQuizPicker";
import LearningDepartmentPicker from "../../components/learning/LearningDepartmentPicker";
import LearningPreview from "../../components/learning/LearningPreview";
import useLearningActions from "../../components/learning/useLearningActions";
import learningServices from "../../services/learningServices";
import useSession from "../../lib/useSession";
import useCategoryOptions from "../../lib/useCategoryOptions";
import useDepartmentOptions from "../../lib/useDepartmentOptions";
import usePageMeta from "../../lib/usePageMeta";
import { MEDIA } from "../../lib/mediaSources";
import { workspaceKind } from "../../lib/quizRules";
import { mediaUrl } from "../../content/useSiteContent";
import {
  can, draftFromItem, hasBody, kindFromWord, kindLabel, KINDS, learningMessage, needsDepartments, readPath, toRequest, validateDraft,
  VISIBILITY_LABEL, visibilityFor,
} from "../../lib/learningRules";

const Banner = ({ tone = "warning", title, children, action }) => (
  <div role="status" className={`mb-qm-4 rounded-qm border p-qm-4 ${tone === "danger" ? "border-red-300 bg-red-50" : "border-amber-300 bg-amber-50"}`}>
    <div className="flex flex-wrap items-start justify-between gap-qm-3">
      <div>
        <p className="font-bold">{title}</p>
        {children && <p className="mt-1 text-sm">{children}</p>}
      </div>
      {action}
    </div>
  </div>
);

/** Editor for one tutorial, blog or PDF note: content, audience, cover, PDF and the status actions allowed for the role. */
const StudioEditorPage = () => {
  const { id } = useParams();
  const [search] = useSearchParams();
  const navigate = useNavigate();
  const { roleKey, memberships, activeOrganisationId } = useSession();
  const isNew = !id || id === "new";
  const startKind = (kindFromWord(search.get("kind") || "") || KINDS[0]).value;
  usePageMeta(isNew ? "New learning content" : "Edit learning content");

  const [item, setItem] = useState(null);
  const [draft, setDraft] = useState(() => draftFromItem(null, { kind: startKind, visibility: visibilityFor(roleKey)[0] }));
  const [quizzes, setQuizzes] = useState([]);
  const [loading, setLoading] = useState(!isNew);
  const [loadError, setLoadError] = useState(null);
  const [saving, setSaving] = useState(false);
  const [errors, setErrors] = useState({});
  const [formError, setFormError] = useState(null);
  const [tab, setTab] = useState("edit");
  const [dirty, setDirty] = useState(false);
  const [picker, setPicker] = useState(false);
  const pickResolve = useRef(null);

  const wsKind = workspaceKind(roleKey);
  const media = MEDIA[wsKind];
  const categories = useCategoryOptions();
  const isCollegeAdmin = roleKey === "COLLEGE_ADMIN";
  const collegeDepartments = useDepartmentOptions(isCollegeAdmin);
  const teacherDepartments = useMemo(() => {
    const m = (memberships || []).find((x) => x.organisationId === activeOrganisationId && x.status === "ACTIVE");
    return (m && m.departments) || [];
  }, [memberships, activeOrganisationId]);
  const departments = isCollegeAdmin ? collegeDepartments.departments : teacherDepartments;

  const apply = (it) => {
    setItem(it);
    setDraft(draftFromItem(it));
    setQuizzes((it.relatedQuizzes || []).map((q) => ({ id: q.id, title: q.title })));
    setDirty(false);
  };

  useEffect(() => {
    if (isNew || (item && String(item.id) === String(id))) return undefined; // just created or saved here: nothing to fetch
    let live = true;
    setLoading(true);
    learningServices
      .get(id)
      .then((it) => { if (live) { apply(it); setLoading(false); } })
      .catch((e) => { if (live) { setLoadError(learningMessage(e, "Could not load this item.")); setLoading(false); } });
    return () => { live = false; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [id, isNew]);

  const change = (patch) => {
    setDraft((d) => ({ ...d, ...patch }));
    setDirty(true);
    setErrors((e) => {
      const next = { ...e };
      Object.keys(patch).forEach((k) => delete next[k]);
      return next;
    });
  };

  const allowedVisibility = item && item.allowedVisibility && item.allowedVisibility.length ? item.allowedVisibility : visibilityFor(roleKey);
  const editable = isNew || can(item, "EDIT");
  const body = { ...draft, quizIds: quizzes.map((q) => q.id) };

  /** Saves the draft (creates it first when new). Resolves to the saved item, or null when it failed. */
  const save = async ({ quiet = false } = {}) => {
    const found = validateDraft(draft);
    setErrors(found);
    setFormError(null);
    if (Object.keys(found).length) return null;
    setSaving(true);
    try {
      const req = toRequest(body);
      const saved = isNew ? await learningServices.create(req) : await learningServices.save(item.id, req);
      apply(saved);
      if (!quiet) toast.success(isNew ? "Draft created." : saved.pendingRevision ? "Changes saved and waiting for review." : "Saved.", { position: "top-center" });
      if (isNew) navigate(`/studio/learning/${saved.id}`, { replace: true });
      return saved;
    } catch (e) {
      const api = e.api || {};
      setErrors(api.fields || {});
      setFormError(learningMessage(e));
      return null;
    } finally {
      setSaving(false);
    }
  };

  const saveAnd = async (call, done) => {
    const saved = await save({ quiet: true });
    if (!saved) return;
    try {
      apply(await call(saved.id));
      toast.success(done, { position: "top-center" });
    } catch (e) {
      setFormError(learningMessage(e));
    }
  };

  const { itemsFor, dialogs } = useLearningActions({
    onChanged: (updated) => { if (updated) apply(updated); else navigate("/studio/learning", { replace: true }); },
    onError: setFormError,
  });
  const more = item ? itemsFor(item).filter((a) => !["edit", "submit", "publish"].includes(a.key)) : [];

  const discard = more.find((a) => a.key === "discard");
  const pickImage = () => new Promise((resolve) => { pickResolve.current = resolve; setPicker(true); });
  const closePicker = (url) => { setPicker(false); if (pickResolve.current) pickResolve.current(url || null); pickResolve.current = null; };

  const previewItem = {
    ...(item || {}), kind: draft.kind, title: draft.title || "(untitled)", summary: draft.summary, bodyHtml: draft.bodyHtml, videoUrl: draft.videoUrl,
    status: item ? item.status : "DRAFT", visibility: draft.visibility, tags: draft.tags, ownerName: item ? item.ownerName : "You",
    categoryTitle: (categories.options.find((o) => String(o.id) === draft.categoryId) || {}).label,
  };

  if (loading) return <p role="status" className="text-qm-muted-text">Loading...</p>;
  if (loadError) return <p role="alert" className="font-semibold text-qm-danger">{loadError}</p>;

  const dis = !editable || saving;
  const kind = draft.kind;
  const pending = item && item.pendingRevision;
  return (
    <div>
      <PageHeader
        title={isNew ? `New ${kindLabel(kind).toLowerCase()}` : item.title || "Edit"}
        subtitle={item ? undefined : "Save it as a draft first; then add a cover or PDF and publish."}
        actions={
          <>
            <Button variant="secondary" to="/studio/learning">Back to list</Button>
            {item && item.status === "PUBLISHED" && item.publicPath && <Button variant="secondary" to={item.publicPath || readPath(item.kind, item.slug)}>View live page</Button>}
          </>
        }
      />
      {item && (
        <p className="mb-qm-4 flex flex-wrap items-center gap-qm-2 text-sm">
          <StatusBadge status={item.status} /> <span>{kindLabel(item.kind)} | {VISIBILITY_LABEL[item.visibility]}</span>
          {item.publicPath && item.status === "PUBLISHED" && <Link to={item.publicPath} className="font-semibold text-qm-primary">{item.publicPath}</Link>}
        </p>
      )}
      {item && item.status === "REJECTED" && item.reviewNote && <Banner tone="danger" title="Rejected by the reviewer">{item.reviewNote}</Banner>}
      {item && item.status === "TAKEN_DOWN" && <Banner tone="danger" title="Taken down by the platform admin">{item.takenDownReason || "No reason given."}</Banner>}
      {item && item.revisionRejectedNote && !pending && <Banner tone="danger" title="Your last edit was not approved">{item.revisionRejectedNote}</Banner>}
      {pending && (
        <Banner title="Pending changes under review" action={discard && <Button size="sm" variant="secondary" onClick={discard.onClick}>Discard changes</Button>}>
          The live version stays visible until the admin approves your edit.
        </Banner>
      )}
      {item && item.status === "IN_REVIEW" && <Banner title="Waiting for review">You can withdraw it from the actions menu to edit again.</Banner>}

      <Tabs label="Editor sections" value={tab} onChange={setTab} tabs={[{ id: "edit", label: "Edit" }, { id: "preview", label: "Preview" }]} />
      {tab === "preview" ? (
        <div id="panel-preview" role="tabpanel" className="mt-qm-4"><LearningPreview item={previewItem} /></div>
      ) : (
        <form id="panel-edit" role="tabpanel" aria-label="Learning content editor" className="mt-qm-4 max-w-3xl" noValidate onSubmit={(e) => { e.preventDefault(); save(); }}>
          {isNew && (
            <FormField label="Type" as="select" value={kind} onChange={(e) => change({ kind: e.target.value })}>
              {KINDS.map((k) => <option key={k.value} value={k.value}>{k.label}</option>)}
            </FormField>
          )}
          <FormField label="Title" required maxLength={200} value={draft.title} disabled={dis} error={errors.title} onChange={(e) => change({ title: e.target.value })} />
          <FormField as="textarea" rows={3} label="Summary" maxLength={500} value={draft.summary} disabled={dis} error={errors.summary} hint="A short line shown on cards and in search results." onChange={(e) => change({ summary: e.target.value })} />
          <FormField as="select" label="Category" value={draft.categoryId} disabled={dis} error={errors.categoryId} onChange={(e) => change({ categoryId: e.target.value })}>
            <option value="">No category</option>
            {categories.options.map((c) => <option key={c.id} value={c.id}>{c.label}</option>)}
          </FormField>
          <TagInput label="Tags" tags={draft.tags} onChange={(tags) => change({ tags })} error={errors.tags} />

          {allowedVisibility.length > 1 ? (
            <FormField as="select" label="Who can read it" value={draft.visibility} disabled={dis} error={errors.visibility} onChange={(e) => change({ visibility: e.target.value })}>
              {allowedVisibility.map((v) => <option key={v} value={v}>{VISIBILITY_LABEL[v] || v}</option>)}
            </FormField>
          ) : (
            <p className="mb-qm-4 text-sm"><span className="font-semibold">Who can read it:</span> {VISIBILITY_LABEL[allowedVisibility[0]] || allowedVisibility[0]}</p>
          )}
          {needsDepartments(draft.visibility) && (
            <LearningDepartmentPicker departments={departments} value={draft.departmentIds} onChange={(departmentIds) => change({ departmentIds })} disabled={dis} error={errors.departmentIds} />
          )}

          {hasBody(kind) && (
            <>
              <FormField label="Video address (YouTube, optional)" value={draft.videoUrl} disabled={dis} error={errors.videoUrl} hint="Videos are added with this link, not pasted into the text." onChange={(e) => change({ videoUrl: e.target.value })} />
              <RichTextEditor label="Content" value={draft.bodyHtml} disabled={dis} error={errors.bodyHtml} hint="Cleaned before it is saved: scripts and unsafe markup are removed." onChange={(bodyHtml) => change({ bodyHtml })} onPickImage={media ? pickImage : undefined} />
            </>
          )}

          <RelatedQuizPicker value={quizzes} disabled={dis} error={errors.quizIds} onChange={(list) => { setQuizzes(list); setDirty(true); }} />

          {item ? (
            <>
              <div className="mb-qm-4">
                <p className="mb-1 text-sm font-semibold">Cover image</p>
                <ImageUploader
                  label="Cover"
                  round={false}
                  imageUrl={item.coverUrl}
                  disabled={!editable}
                  fallback={<span className="flex h-full w-full items-center justify-center text-xs text-qm-muted-text">No cover</span>}
                  onUpload={async (file) => { const it = await learningServices.uploadCover(item.id, file); setItem(it); return { url: it.coverUrl }; }}
                  onRemove={async () => { const it = await learningServices.removeCover(item.id); setItem(it); return { url: it.coverUrl }; }}
                />
              </div>
              {kind === "NOTE" && <PdfUploader itemId={item.id} file={item.file} disabled={!can(item, "UPLOAD_FILE")} onUploaded={(it) => { setItem(it); toast.success("PDF uploaded.", { position: "top-center" }); }} />}
            </>
          ) : (
            <p className="mb-qm-4 text-sm text-qm-muted-text">Save the draft to add a cover image{kind === "NOTE" ? " and the PDF" : ""}.</p>
          )}

          {formError && <p role="alert" className="mb-qm-3 font-semibold text-qm-danger">{formError}</p>}
          <div className="flex flex-wrap items-center gap-qm-2">
            {editable && <Button type="submit" loading={saving}>{isNew ? "Save draft" : item && item.status === "PUBLISHED" ? "Save changes" : "Save draft"}</Button>}
            {item && can(item, "SUBMIT") && editable && <Button variant="accent" disabled={saving} onClick={() => saveAnd(learningServices.submit, "Submitted for review.")}>Submit for review</Button>}
            {item && can(item, "PUBLISH") && editable && <Button variant="accent" disabled={saving} onClick={() => saveAnd(learningServices.publish, "Published.")}>Publish</Button>}
            {item && !editable && can(item, "SUBMIT") && <Button variant="accent" onClick={() => saveAnd(learningServices.submit, "Submitted for review.")}>Submit for review</Button>}
            {more.length > 0 && <ActionMenu label="More actions" actions={more} />}
            {dirty && <span className="text-sm text-qm-muted-text" aria-live="polite">Unsaved changes</span>}
          </div>
        </form>
      )}
      {dialogs}
      {media && (
        <MediaLibraryModal
          open={picker}
          onClose={() => closePicker(null)}
          onSelect={(key) => closePicker(mediaUrl(key))}
          listMedia={media.listMedia}
          uploadMedia={media.uploadMedia}
          title="My images"
          emptyText="Upload an image to use it in your content."
        />
      )}
    </div>
  );
};
export default StudioEditorPage;
