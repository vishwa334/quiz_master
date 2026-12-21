import React, { useState } from "react";
import FormField from "../ui/FormField";
import Button from "../ui/Button";
import MediaLibraryModal from "./MediaLibraryModal";
import { mediaUrl } from "../../content/useSiteContent";
import { blankItem, checkLinkHint, IMAGE_RULES, LINK_HINT } from "../../content/siteContentSchema";

const move = (arr, from, to) => {
  const next = arr.slice();
  const [x] = next.splice(from, 1);
  next.splice(to, 0, x);
  return next;
};

const ImageField = ({ field, value, error, onChange, path }) => {
  const [open, setOpen] = useState(false);
  return (
    <div className="mb-qm-4">
      <p className="mb-1 text-sm font-semibold">{field.label}</p>
      {value ? (
        <img src={mediaUrl(value)} alt="" className="mb-qm-2 h-24 rounded-qm border border-qm-border object-cover" />
      ) : (
        <p className="mb-qm-2 text-sm text-qm-muted-text">No image selected. {IMAGE_RULES}</p>
      )}
      <div className="flex flex-wrap gap-qm-2">
        <Button size="sm" variant="secondary" onClick={() => setOpen(true)} aria-label={`${value ? "Change" : "Choose"} ${field.label} (${path})`}>{value ? "Change image" : "Choose image"}</Button>
        {value && <Button size="sm" variant="ghost" onClick={() => onChange("")} aria-label={`Remove ${field.label} (${path})`}>Remove image</Button>}
      </div>
      {error && <p role="alert" className="mt-1 text-sm font-semibold text-qm-danger">{error}</p>}
      <MediaLibraryModal open={open} onClose={() => setOpen(false)} onSelect={(key) => { onChange(key); setOpen(false); }} />
    </div>
  );
};

/** Renders the inputs for a list of schema fields. `path` prefixes error keys exactly like the server ("ctas[1].link"). */
export const FieldList = ({ fields, value, errors, onChange, path = "" }) =>
  fields.map((f) => {
    const p = `${path}${f.name}`;
    const v = value[f.name];
    const err = errors[p];
    const set = (nv) => onChange({ ...value, [f.name]: nv });
    switch (f.type) {
      case "text":
        return <FormField key={p} label={f.label} value={v || ""} maxLength={f.max} error={err} hint={`${(v || "").length}/${f.max}`} onChange={(e) => set(e.target.value)} />;
      case "longtext":
        return <FormField key={p} as="textarea" rows={3} label={f.label} value={v || ""} maxLength={f.max} error={err} hint={`${(v || "").length}/${f.max}`} onChange={(e) => set(e.target.value)} />;
      case "link":
        return <FormField key={p} label={f.label} value={v || ""} maxLength={f.max} error={err || checkLinkHint(v)} hint={LINK_HINT} onChange={(e) => set(e.target.value)} />;
      case "boolean":
        return (
          <div key={p} className="mb-qm-4">
            <label className="flex items-center gap-qm-2 text-sm font-semibold">
              <input type="checkbox" checked={!!v} onChange={(e) => set(e.target.checked)} className="h-4 w-4" />
              {f.label}
            </label>
            {err && <p role="alert" className="mt-1 text-sm font-semibold text-qm-danger">{err}</p>}
          </div>
        );
      case "image":
        return <ImageField key={p} field={f} path={p} value={v || ""} error={err} onChange={set} />;
      case "list": {
        const items = Array.isArray(v) ? v : [];
        const update = (i, item) => set(items.map((x, j) => (j === i ? item : x)));
        return (
          <fieldset key={p} className="mb-qm-4 rounded-qm border border-qm-border p-qm-4">
            <legend className="px-2 text-sm font-bold">{f.label} <span className="font-normal text-qm-muted-text">({items.length}/{f.max})</span></legend>
            {err && <p role="alert" className="mb-qm-2 text-sm font-semibold text-qm-danger">{err}</p>}
            {items.length === 0 && <p className="mb-qm-3 text-sm text-qm-muted-text">None yet.</p>}
            {items.map((item, i) => (
              <div key={i} className="mb-qm-3 rounded-qm bg-slate-50 p-qm-3" role="group" aria-label={`${f.itemLabel} ${i + 1}`}>
                <div className="mb-qm-2 flex flex-wrap items-center justify-between gap-qm-2">
                  <p className="text-sm font-bold">{f.itemLabel} {i + 1}</p>
                  <div className="flex gap-qm-1">
                    <Button size="sm" variant="ghost" disabled={i === 0} onClick={() => set(move(items, i, i - 1))} aria-label={`Move ${f.itemLabel} ${i + 1} up`}>Move up</Button>
                    <Button size="sm" variant="ghost" disabled={i === items.length - 1} onClick={() => set(move(items, i, i + 1))} aria-label={`Move ${f.itemLabel} ${i + 1} down`}>Move down</Button>
                    <Button size="sm" variant="ghost" className="text-qm-danger" onClick={() => set(items.filter((_, j) => j !== i))} aria-label={`Remove ${f.itemLabel} ${i + 1}`}>Remove</Button>
                  </div>
                </div>
                <FieldList fields={f.items} value={item} errors={errors} path={`${p}[${i}].`} onChange={(it) => update(i, it)} />
              </div>
            ))}
            <Button size="sm" variant="secondary" disabled={items.length >= f.max} onClick={() => set([...items, blankItem(f.items)])}>Add {f.itemLabel.toLowerCase()}</Button>
          </fieldset>
        );
      }
      default:
        return null;
    }
  });

/** Schema-driven form for one website section: visibility toggle, then every field. */
const SectionForm = ({ section, value, errors = {}, onChange }) => (
  <div>
    <div className="mb-qm-4 rounded-qm bg-indigo-50 p-qm-3">
      <label className="flex items-center gap-qm-2 font-semibold">
        <input type="checkbox" checked={value.visible !== false} onChange={(e) => onChange({ ...value, visible: e.target.checked })} className="h-4 w-4" />
        Show this section on the website
      </label>
      {errors.visible && <p role="alert" className="mt-1 text-sm font-semibold text-qm-danger">{errors.visible}</p>}
    </div>
    <FieldList fields={section.fields} value={value} errors={errors} onChange={onChange} />
  </div>
);
export default SectionForm;
