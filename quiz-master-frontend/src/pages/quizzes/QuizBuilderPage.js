import React, { useCallback, useEffect, useMemo, useState } from "react";
import { Link, useNavigate, useParams, useSearchParams } from "react-router-dom";
import { toast } from "react-toastify";
import PageHeader from "../../components/ui/PageHeader";
import Button from "../../components/ui/Button";
import ActionMenu from "../../components/ui/ActionMenu";
import StatusBadge from "../../components/ui/StatusBadge";
import LoadingBlock from "../../components/ui/LoadingBlock";
import Tabs, { TabPanel } from "../../components/ui/Tabs";
import useQuizActions, { FAILURE_TAB, failureLabel } from "../../components/quiz/QuizActions";
import QuizDetailsTab from "../../components/quiz/builder/QuizDetailsTab";
import QuizSettingsTab from "../../components/quiz/builder/QuizSettingsTab";
import QuizQuestionsTab, { toItems, toRequestList } from "../../components/quiz/builder/QuizQuestionsTab";
import QuizAssignTab from "../../components/quiz/builder/QuizAssignTab";
import QuizPreviewTab from "../../components/quiz/builder/QuizPreviewTab";
import QuizAttemptsTab from "../../components/attempts/QuizAttemptsTab";
import quizManageServices from "../../services/quizManageServices";
import useSession from "../../lib/useSession";
import useCategoryOptions from "../../lib/useCategoryOptions";
import { formFromQuiz, toQuizRequest, validateQuizForm } from "../../lib/quizForm";
import { ACTION_LABEL, allowedVisibility, apiMessage, canAssign, workspaceKind } from "../../lib/quizRules";
import usePageMeta from "../../lib/usePageMeta";

const SAME = (a, b) => JSON.stringify(a) === JSON.stringify(b);

/**
 * Quiz builder (new and existing quiz). Tabs: Details, Questions, Settings, Assign (college quizzes), Preview.
 * One form holds Details + Settings and is saved with one button; Publish saves anything unsaved first, then runs the
 * server's publish checks and shows every failed check next to its field (and a count on its tab).
 */
const QuizBuilder = () => {
  const { id } = useParams();
  const isNew = !id || id === "new";
  const navigate = useNavigate();
  const [search, setSearch] = useSearchParams();
  const { roleKey } = useSession();
  const kind = workspaceKind(roleKey);
  const categories = useCategoryOptions();

  const [quiz, setQuiz] = useState(null);
  const [form, setForm] = useState(() => formFromQuiz(null, { visibility: allowedVisibility(kind)[0] }));
  const [saved, setSaved] = useState(form);
  const [items, setItems] = useState([]);
  const [savedItems, setSavedItems] = useState([]);
  const [loading, setLoading] = useState(!isNew);
  const [loadError, setLoadError] = useState(null);
  const [saving, setSaving] = useState(false);
  const [serverFields, setServerFields] = useState({});
  const [failures, setFailures] = useState({});
  usePageMeta(isNew ? "New quiz" : quiz ? quiz.title : "Quiz");

  const load = useCallback(async () => {
    setLoading(true);
    setLoadError(null);
    try {
      const [view, questions] = await Promise.all([quizManageServices.getQuiz(id), quizManageServices.listQuizQuestions(id)]);
      const f = formFromQuiz(view);
      setQuiz(view);
      setForm(f);
      setSaved(f);
      setItems(toItems(questions));
      setSavedItems(toItems(questions));
    } catch (e) {
      setLoadError(apiMessage(e.api, "Could not load this quiz."));
    } finally {
      setLoading(false);
    }
  }, [id]);
  useEffect(() => { if (!isNew) load(); }, [isNew, load]);

  const tab = search.get("tab") || "details";
  const setTab = (t) => setSearch({ tab: t }, { replace: true });

  const clientErrors = useMemo(() => validateQuizForm(form), [form]);
  // Client-side problems show once the person has changed that field; server and publish problems always show.
  const dirtyKeys = new Set(Object.keys(form).filter((k) => !SAME(form[k], saved[k])));
  const clientShown = {};
  Object.entries(clientErrors).forEach(([k, v]) => {
    const field = k === "pricePaise" ? "price" : k;
    if (dirtyKeys.has(field) || (k === "endsAt" && dirtyKeys.has("startsAt"))) clientShown[k] = v;
  });
  const shownErrors = { ...clientShown, ...serverFields, ...failures };

  const set = (patch) => {
    setForm((f) => ({ ...f, ...patch }));
    setServerFields((s) => {
      const keys = Object.keys(patch);
      if (!keys.length) return s;
      const next = { ...s };
      keys.forEach((k) => { delete next[k]; if (k === "price") delete next.pricePaise; });
      return next;
    });
    setFailures({});
  };

  const formDirty = !SAME(form, saved);
  const itemsDirty = !SAME(toRequestList(items), toRequestList(savedItems));
  const status = quiz ? quiz.status : "DRAFT";
  const detailsLocked = !isNew && (!quiz || !quiz.editable || status === "ARCHIVED");
  const questionsLocked = !isNew && (detailsLocked || status === "PUBLISHED");
  const lockedReason = status === "PUBLISHED" ? "This quiz is published. Unpublish it to change its questions or marks." : status === "ARCHIVED" ? "This quiz is archived. Restore it to edit." : "You can view this quiz but not change it.";

  const saveForm = async () => {
    const problems = validateQuizForm(form);
    if (Object.keys(problems).length) {
      setServerFields(problems);
      toast.error("Fix the highlighted fields first.", { position: "top-center" });
      return null;
    }
    setSaving(true);
    try {
      const body = toQuizRequest(form, quiz ? quiz.version : undefined);
      const view = isNew ? await quizManageServices.createQuiz(body) : await quizManageServices.updateQuiz(id, body);
      setServerFields({});
      if (isNew) {
        toast.success("Quiz created. Now add questions.", { position: "top-center" });
        navigate(`/manage/quizzes/${view.id}?tab=questions`, { replace: true });
        return view;
      }
      const f = formFromQuiz(view);
      setQuiz(view);
      setForm(f);
      setSaved(f);
      toast.success("Changes saved.", { position: "top-center" });
      return view;
    } catch (e) {
      const api = e.api || {};
      setServerFields(api.fields || {});
      toast.error(Object.keys(api.fields || {}).length ? "Fix the highlighted fields." : apiMessage(api, "Could not save the quiz."), { position: "top-center" });
      return null;
    } finally {
      setSaving(false);
    }
  };

  const onChanged = useCallback((view, action) => {
    if (action === "duplicate") { navigate(`/manage/quizzes/${view.id}`); return; }
    const f = formFromQuiz(view);
    setQuiz(view);
    setForm(f);
    setSaved(f);
    setFailures({});
    if (action === "publish" && view.visibility === "ORGANISATION" && kind === "COLLEGE") setTab("assign");
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [navigate, kind]);
  const onPublishFailed = useCallback((data) => setFailures(data || {}), []);
  const lifecycle = useQuizActions({ onChanged, onPublishFailed, onEdit: () => {} });

  const publish = async () => {
    if (formDirty) { const v = await saveForm(); if (!v) return; }
    if (itemsDirty) {
      try {
        const out = await quizManageServices.setQuizQuestions(quiz.id, toRequestList(items));
        setItems(toItems(out));
        setSavedItems(toItems(out));
      } catch (e) {
        toast.error(apiMessage(e.api, "Could not save the questions."), { position: "top-center" });
        return;
      }
    }
    lifecycle.run("publish", quiz);
  };

  if (!isNew && (loading || loadError)) {
    return <LoadingBlock loading={loading} error={loadError} onRetry={load} />;
  }

  const failureCount = (t) => Object.keys(failures).filter((k) => FAILURE_TAB(k) === t).length + (t === "details" || t === "settings" ? Object.keys(serverFields).filter((k) => FAILURE_TAB(k) === t).length : 0);
  const showAssign = !isNew && canAssign(kind, quiz);
  const tabs = [
    { id: "details", label: "Details", count: failureCount("details") },
    { id: "questions", label: "Questions", count: failureCount("questions"), disabled: isNew },
    { id: "settings", label: "Settings", count: failureCount("settings") },
    ...(showAssign ? [{ id: "assign", label: "Assign" }] : []),
    { id: "preview", label: "Preview", disabled: isNew },
    { id: "attempts", label: "Attempts", disabled: isNew || status === "DRAFT", title: status === "DRAFT" ? "Attempts appear once the quiz is published" : undefined },
  ];
  const active = tabs.find((t) => t.id === tab && !t.disabled) ? tab : "details";

  const menuKeys = quiz && quiz.editable ? (status === "ARCHIVED" ? ["duplicate"] : ["archive", "duplicate"]) : [];
  const menu = quiz ? lifecycle.itemsFor(quiz).filter((a) => menuKeys.includes(a.key)) : [];

  return (
    <div>
      <PageHeader
        title={isNew ? "New quiz" : quiz.title}
        subtitle={isNew ? "Fill in the details, save, then add questions." : <span className="inline-flex items-center gap-2"><StatusBadge status={status} /> <span>{quiz.questionCount} questions - {quiz.ownerName}</span></span>}
        actions={
          <>
            <Button variant="ghost" to="/manage/quizzes">All quizzes</Button>
            {!isNew && quiz.editable && status === "DRAFT" && <Button onClick={publish} loading={lifecycle.busy || saving}>Publish</Button>}
            {!isNew && quiz.editable && status === "PUBLISHED" && <Button variant="secondary" onClick={() => lifecycle.run("unpublish", quiz)}>Unpublish</Button>}
            {!isNew && quiz.editable && status === "ARCHIVED" && <Button onClick={() => lifecycle.run("restore", quiz)}>{ACTION_LABEL.restore}</Button>}
            {!isNew && menu.length > 0 && <ActionMenu label={`More actions for ${quiz.title}`} actions={menu} />}
          </>
        }
      />

      {lifecycle.feedback}
      {Object.keys(failures).length > 0 && (
        <div role="alert" className="mb-qm-4 rounded-qm border border-red-200 bg-red-50 p-qm-4 text-red-900">
          <p className="font-semibold">This quiz cannot be published yet. Fix these and publish again:</p>
          <ul className="mt-2 list-disc pl-5 text-sm">
            {Object.entries(failures).map(([k, m]) => (
              <li key={k}>
                <button type="button" className="font-semibold underline" onClick={() => setTab(FAILURE_TAB(k))}>{failureLabel(k)}</button>: {m}
              </li>
            ))}
          </ul>
        </div>
      )}
      {detailsLocked && <p role="status" className="mb-qm-4 rounded-qm bg-amber-50 p-qm-3 text-sm text-amber-900">{lockedReason}</p>}

      <Tabs tabs={tabs} value={active} onChange={setTab} label="Quiz sections" />

      {(active === "details" || active === "settings") && (
        <TabPanel id={active}>
          {active === "details"
            ? <QuizDetailsTab form={form} set={set} errors={shownErrors} categories={categories.options} kind={kind} disabled={detailsLocked} quiz={quiz} onQuizChanged={(view) => setQuiz(view)} />
            : <QuizSettingsTab form={form} set={set} errors={shownErrors} kind={kind} disabled={detailsLocked} />}
          {!detailsLocked && (
            <div className="mt-qm-4 flex flex-wrap items-center gap-qm-3">
              <Button onClick={saveForm} loading={saving}>{isNew ? "Create quiz" : "Save changes"}</Button>
              {formDirty && !isNew && <span role="status" className="text-sm font-semibold text-amber-800">Unsaved changes</span>}
              {isNew && <Link to="/manage/quizzes" className="text-sm font-semibold">Cancel</Link>}
            </div>
          )}
        </TabPanel>
      )}
      {active === "questions" && (
        <TabPanel id="questions">
          <QuizQuestionsTab
            quizId={quiz.id}
            items={items}
            setItems={setItems}
            dirty={itemsDirty}
            onSaved={(list) => { setItems(list); setSavedItems(list); setQuiz((q) => ({ ...q, questionCount: list.length })); setFailures((f) => { const n = { ...f }; Object.keys(n).forEach((k) => FAILURE_TAB(k) === "questions" && delete n[k]); return n; }); }}
            locked={questionsLocked}
            lockedReason={lockedReason}
            kind={kind}
            failures={failures}
          />
        </TabPanel>
      )}
      {active === "assign" && <TabPanel id="assign"><QuizAssignTab quizId={quiz.id} published={status === "PUBLISHED"} /></TabPanel>}
      {active === "preview" && <TabPanel id="preview"><QuizPreviewTab quiz={quiz} items={items} /></TabPanel>}
      {active === "attempts" && <TabPanel id="attempts"><QuizAttemptsTab quizId={quiz.id} /></TabPanel>}
      {lifecycle.dialogs}
    </div>
  );
};

/** Fresh state per quiz: opening another quiz (or the new quiz after Create) never reuses the previous one's form. */
const QuizBuilderPage = () => {
  const { id } = useParams();
  return <QuizBuilder key={id || "new"} />;
};
export default QuizBuilderPage;
