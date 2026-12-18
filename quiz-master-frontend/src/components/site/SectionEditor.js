import React, { useEffect, useMemo, useState } from "react";
import { toast } from "react-toastify";
import Card from "../ui/Card";
import Button from "../ui/Button";
import Badge from "../ui/Badge";
import ConfirmModal from "../ui/ConfirmModal";
import SectionForm from "./SectionForm";
import SitePreview from "./SitePreview";
import SectionHistoryModal from "./SectionHistoryModal";
import siteContentServices from "../../services/siteContentServices";
import { toSaveBody, normalizeContent } from "../../content/siteContentSchema";
import { fmtDate } from "../../lib/format";

const withDefaults = (section, draft) => ({ visible: !draft || draft.visible !== false, ...normalizeContent(section.fields, draft) });

/**
 * Editor for one section: schema-driven form, Save draft, Preview, Publish (only with unpublished changes), History.
 * `view` is the server's SiteSectionView; `allDrafts` = {sectionName: draft} of the whole page for the preview.
 * `onChanged(view)` is called with every updated server view.
 */
const SectionEditor = ({ pageKey, section, view, allDrafts, onChanged, onClose }) => {
  const [value, setValue] = useState(() => withDefaults(section, view.draft));
  const [dirty, setDirty] = useState(false);
  const [errors, setErrors] = useState({});
  const [saving, setSaving] = useState(false);
  const [publishing, setPublishing] = useState(false);
  const [confirmPublish, setConfirmPublish] = useState(false);
  const [preview, setPreview] = useState(false);
  const [history, setHistory] = useState(false);

  // A new server draft (restore) replaces the form when the person has nothing unsaved.
  useEffect(() => {
    if (!dirty) setValue(withDefaults(section, view.draft));
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [view.draft]);

  const change = (next) => {
    setValue(next);
    setDirty(true);
  };

  const save = async () => {
    setSaving(true);
    setErrors({});
    try {
      const updated = await siteContentServices.saveDraft(pageKey, section.key, toSaveBody(section, value));
      setDirty(false);
      onChanged(updated);
      toast.success("Draft saved", { position: "top-center" });
      return true;
    } catch (e) {
      const api = e.api || { message: "Could not save.", fields: {} };
      setErrors(api.fields || {});
      toast.error(Object.keys(api.fields || {}).length ? "Some fields need attention." : api.message, { position: "top-center" });
      return false;
    } finally {
      setSaving(false);
    }
  };

  const publish = async () => {
    setPublishing(true);
    try {
      const updated = await siteContentServices.publish(pageKey, section.key);
      onChanged(updated);
      setConfirmPublish(false);
      toast.success("Published. Visitors now see this version.", { position: "top-center" });
    } catch (e) {
      setConfirmPublish(false);
      toast.error((e.api && e.api.message) || "Could not publish.", { position: "top-center" });
    } finally {
      setPublishing(false);
    }
  };

  const previewSections = useMemo(
    () => ({ ...allDrafts, [section.key]: toSaveBody(section, value) }),
    [allDrafts, section, value]
  );

  const canPublish = view.hasUnpublishedChanges && !dirty;

  return (
    <Card>
      <div className="mb-qm-4 flex flex-wrap items-start justify-between gap-qm-3">
        <div>
          <h2 className="text-xl font-bold">{section.label}</h2>
          <p className="text-sm text-qm-muted-text">
            {view.publishedVersion > 0 ? `Published version ${view.publishedVersion} (${fmtDate(view.publishedAt)})` : "Not published yet"}
            {" · "}Last edited {fmtDate(view.updatedAt)}{view.updatedBy ? ` by ${view.updatedBy}` : ""}
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-qm-2">
          {view.hasUnpublishedChanges && <Badge tone="warning">Unpublished changes</Badge>}
          {dirty && <Badge tone="danger">Not saved</Badge>}
          <Button variant="ghost" size="sm" onClick={onClose}>Back to sections</Button>
        </div>
      </div>

      <SectionForm section={section} value={value} errors={errors} onChange={change} />

      <div className="sticky bottom-0 mt-qm-4 flex flex-wrap gap-qm-2 border-t border-qm-border bg-qm-surface py-qm-3">
        <Button loading={saving} onClick={save} disabled={!dirty}>Save draft</Button>
        <Button variant="secondary" onClick={() => setPreview(true)}>Preview</Button>
        <Button variant="accent" disabled={!canPublish} onClick={() => setConfirmPublish(true)} title={dirty ? "Save the draft first" : !view.hasUnpublishedChanges ? "Nothing new to publish" : undefined}>Publish</Button>
        <Button variant="ghost" onClick={() => setHistory(true)}>History</Button>
      </div>
      {dirty && <p className="text-sm text-qm-muted-text">Save the draft before publishing.</p>}

      <SitePreview open={preview} page={pageKey} sections={previewSections} onClose={() => setPreview(false)} />
      <SectionHistoryModal
        open={history}
        page={pageKey}
        section={section.key}
        label={section.label}
        onClose={() => setHistory(false)}
        onRestored={(updated) => {
          setDirty(false);
          setValue(withDefaults(section, updated.draft));
          onChanged(updated);
          setHistory(false);
        }}
      />
      <ConfirmModal
        open={confirmPublish}
        title="Publish this section?"
        message="The saved draft goes live on the public website immediately. The previous version stays in the history."
        confirmLabel="Publish"
        loading={publishing}
        onConfirm={publish}
        onCancel={() => setConfirmPublish(false)}
      />
    </Card>
  );
};
export default SectionEditor;
