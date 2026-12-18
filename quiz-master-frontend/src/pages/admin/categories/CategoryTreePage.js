import React, { useCallback, useEffect, useMemo, useState } from "react";
import { toast } from "react-toastify";
import PageHeader from "../../../components/ui/PageHeader";
import Button from "../../../components/ui/Button";
import Modal from "../../../components/ui/Modal";
import FormField from "../../../components/ui/FormField";
import ActionMenu from "../../../components/ui/ActionMenu";
import StatusBadge from "../../../components/ui/StatusBadge";
import ConfirmModal from "../../../components/ui/ConfirmModal";
import CollectionView from "../../../components/ui/CollectionView";
import LoadingBlock from "../../../components/ui/LoadingBlock";
import quizManageServices from "../../../services/quizManageServices";
import { apiMessage } from "../../../lib/quizRules";
import usePageMeta from "../../../lib/usePageMeta";

/** Subjects with their subcategories as one flat, ordered list (subject row, then its subcategory rows). */
export const flattenTree = (tree) =>
  (tree || []).flatMap((s) => [{ ...s, depth: 0, parentTitle: null }, ...(s.children || []).map((c) => ({ ...c, depth: 1, parentTitle: s.title }))]);

const slugify = (t) => t.toLowerCase().replace(/[^a-z0-9]+/g, "-").replace(/^-+|-+$/g, "").slice(0, 80);

const CategoryForm = ({ open, node, parent, onClose, onSaved }) => {
  const [form, setForm] = useState({ title: "", description: "", slug: "", sortOrder: "0" });
  const [errors, setErrors] = useState({});
  const [saving, setSaving] = useState(false);
  useEffect(() => {
    if (open) {
      setForm(node ? { title: node.title, description: node.description || "", slug: node.slug || "", sortOrder: String(node.sortOrder || 0) } : { title: "", description: "", slug: "", sortOrder: "0" });
      setErrors({});
    }
  }, [open, node]);
  if (!open) return null;
  const set = (p) => setForm((f) => ({ ...f, ...p }));
  const submit = async (e) => {
    e.preventDefault();
    const problems = {};
    if (!form.title.trim()) problems.title = "Write the name";
    if (form.slug && !/^[a-z0-9]+(-[a-z0-9]+)*$/.test(form.slug)) problems.slug = "Use lower-case letters, digits and single hyphens (3 to 80 characters)";
    setErrors(problems);
    if (Object.keys(problems).length) return;
    setSaving(true);
    const body = { title: form.title.trim(), description: form.description.trim() || null, slug: form.slug || slugify(form.title) || null, sortOrder: Number(form.sortOrder) || 0, parentId: node ? undefined : parent ? parent.id : undefined };
    try {
      if (node) await quizManageServices.updateCategory(node.id, body);
      else await quizManageServices.createCategory(body);
      toast.success(node ? "Category saved." : "Category added.", { position: "top-center" });
      onSaved();
    } catch (err) {
      const api = err.api || {};
      setErrors(Object.keys(api.fields || {}).length ? api.fields : { title: apiMessage(api) });
    } finally {
      setSaving(false);
    }
  };
  return (
    <Modal open title={node ? "Edit category" : parent ? `New subcategory of ${parent.title}` : "New subject"} onClose={onClose} labelledBy="qm-cat-title">
      <form onSubmit={submit} noValidate aria-label="Category form">
        <FormField label="Name" required value={form.title} error={errors.title} onChange={(e) => set({ title: e.target.value })} maxLength={255} />
        <FormField label="Link name" value={form.slug} error={errors.slug} hint="Optional. Made from the name when empty." onChange={(e) => set({ slug: e.target.value.toLowerCase() })} />
        <FormField label="Description" value={form.description} error={errors.description} onChange={(e) => set({ description: e.target.value })} maxLength={255} />
        <FormField label="Order" inputMode="numeric" value={form.sortOrder} error={errors.sortOrder} hint="Lower numbers come first." onChange={(e) => set({ sortOrder: e.target.value })} />
        <div className="flex justify-end gap-qm-2">
          <Button variant="ghost" onClick={onClose}>Cancel</Button>
          <Button type="submit" loading={saving}>Save</Button>
        </div>
      </form>
    </Modal>
  );
};

/** Platform admin: the subject tree (subjects and subcategories) - add, edit, archive, restore. */
const CategoryTreePage = () => {
  usePageMeta("Subjects and categories");
  const [tree, setTree] = useState(null);
  const [error, setError] = useState(null);
  const [form, setForm] = useState(null); // {node?, parent?}
  const [archiving, setArchiving] = useState(null);

  const load = useCallback(async () => {
    setError(null);
    try {
      setTree(await quizManageServices.adminCategoryTree());
    } catch (e) {
      setError(apiMessage(e.api, "Could not load the categories."));
    }
  }, []);
  useEffect(() => { load(); }, [load]);
  const rows = useMemo(() => flattenTree(tree), [tree]);

  const restore = async (n) => {
    try {
      await quizManageServices.restoreCategory(n.id);
      toast.success("Category restored.", { position: "top-center" });
      load();
    } catch (e) {
      toast.error(apiMessage(e.api), { position: "top-center" });
    }
  };
  const archive = async () => {
    try {
      await quizManageServices.archiveCategory(archiving.id);
      toast.success("Category archived.", { position: "top-center" });
      setArchiving(null);
      load();
    } catch (e) {
      toast.error(apiMessage(e.api), { position: "top-center" });
      setArchiving(null);
    }
  };

  const actions = (n) => [
    ...(n.depth === 0 && n.status === "ACTIVE" ? [{ key: "add", label: "Add subcategory", ariaLabel: `Add subcategory to ${n.title}`, onClick: () => setForm({ parent: n }) }] : []),
    { key: "edit", label: "Edit", ariaLabel: `Edit ${n.title}`, onClick: () => setForm({ node: n }) },
    n.status === "ACTIVE"
      ? { key: "archive", label: "Archive", danger: true, ariaLabel: `Archive ${n.title}`, onClick: () => setArchiving(n) }
      : { key: "restore", label: "Restore", ariaLabel: `Restore ${n.title}`, onClick: () => restore(n) },
  ];
  const columns = [
    { key: "title", header: "Name", render: (n) => <span className={n.depth ? "ml-qm-6 inline-block" : "font-bold"}>{n.depth ? "- " : ""}{n.title}</span> },
    { key: "parent", header: "Subject", render: (n) => n.parentTitle || "-" },
    { key: "slug", header: "Link name", render: (n) => n.slug || "-" },
    { key: "order", header: "Order", render: (n) => n.sortOrder },
    { key: "status", header: "Status", render: (n) => <StatusBadge status={n.status} /> },
    { key: "actions", header: "Actions", render: (n) => <ActionMenu label={`Actions for ${n.title}`} actions={actions(n)} /> },
  ];

  return (
    <div>
      <PageHeader title="Subjects and categories" subtitle="The shared subject tree used by every college and creator." actions={<Button onClick={() => setForm({})}>New subject</Button>} />
      <LoadingBlock loading={tree === null && !error} error={error} onRetry={load}>
        <CollectionView
          storageKey="category-tree"
          caption="Categories"
          columns={columns}
          items={rows}
          getKey={(n) => n.id}
          emptyTitle="No subjects yet"
          emptyText="Add a subject, then subcategories under it."
          emptyAction={<Button onClick={() => setForm({})}>New subject</Button>}
        />
      </LoadingBlock>
      <CategoryForm open={!!form} node={form && form.node} parent={form && form.parent} onClose={() => setForm(null)} onSaved={() => { setForm(null); load(); }} />
      <ConfirmModal open={!!archiving} title={`Archive ${archiving ? archiving.title : ""}?`} message="It disappears from pickers. Quizzes and questions that use it keep it. You can restore it later." confirmLabel="Archive" danger onConfirm={archive} onCancel={() => setArchiving(null)} />
    </div>
  );
};
export default CategoryTreePage;
