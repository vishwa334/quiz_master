import React, { useEffect, useId, useRef } from "react";
import { cleanHtml } from "../../lib/learningRules";

const TOOLS = [
  { key: "bold", label: "Bold", cmd: "bold", text: "B", cls: "font-bold" },
  { key: "italic", label: "Italic", cmd: "italic", text: "I", cls: "italic" },
  { key: "h2", label: "Heading", cmd: "formatBlock", arg: "H2", text: "H2" },
  { key: "h3", label: "Subheading", cmd: "formatBlock", arg: "H3", text: "H3" },
  { key: "p", label: "Paragraph", cmd: "formatBlock", arg: "P", text: "P" },
  { key: "ul", label: "Bulleted list", cmd: "insertUnorderedList", text: "List" },
  { key: "ol", label: "Numbered list", cmd: "insertOrderedList", text: "1. List" },
  { key: "quote", label: "Quote", cmd: "formatBlock", arg: "BLOCKQUOTE", text: "Quote" },
  { key: "code", label: "Code block", cmd: "formatBlock", arg: "PRE", text: "Code" },
];

const exec = (cmd, arg) => {
  if (typeof document.execCommand === "function") document.execCommand(cmd, false, arg);
};

/**
 * Small rich-text editor: a toolbar over a contentEditable area (no extra editor library).
 * `value` / `onChange(html)`: what is emitted is already cleaned with DOMPurify; the server cleans it again.
 * `onPickImage()` (optional) resolves to an image address from the media library; shown as an "Add image" button.
 */
const RichTextEditor = ({ label, value, onChange, onPickImage, disabled = false, error, hint }) => {
  const id = `rt${useId().replace(/:/g, "")}`;
  const area = useRef(null);
  const last = useRef(null);

  useEffect(() => {
    if (area.current && value !== last.current) {
      area.current.innerHTML = cleanHtml(value);
      last.current = value;
    }
  }, [value]);

  const emit = () => {
    if (!area.current) return;
    const html = cleanHtml(area.current.innerHTML);
    last.current = html;
    onChange(html);
  };
  const focus = () => { if (area.current) area.current.focus(); };
  const run = (t) => { focus(); exec(t.cmd, t.arg); emit(); };
  const link = () => {
    const url = window.prompt("Link address (https://...)");
    if (url && /^(https?:\/\/|mailto:)/i.test(url.trim())) { focus(); exec("createLink", url.trim()); emit(); }
  };
  const image = async () => {
    if (!onPickImage) return;
    const url = await onPickImage();
    if (url) { focus(); exec("insertImage", url); emit(); }
  };
  const onPaste = (e) => {
    // pasted as plain text: markup copied from other sites never lands in the body
    e.preventDefault();
    const text = (e.clipboardData && e.clipboardData.getData("text/plain")) || "";
    exec("insertText", text);
  };

  const btn = "rounded-qm border border-slate-300 bg-qm-surface px-2.5 py-1 text-sm font-semibold hover:bg-slate-100 disabled:opacity-50";
  return (
    <div className="mb-qm-4">
      <label id={`${id}-label`} htmlFor={id} className="mb-1 block text-sm font-semibold text-qm-text">{label}</label>
      <div role="toolbar" aria-label={`${label} formatting`} className="mb-1 flex flex-wrap gap-1">
        {TOOLS.map((t) => (
          <button key={t.key} type="button" className={`${btn} ${t.cls || ""}`} disabled={disabled} aria-label={t.label} onMouseDown={(e) => e.preventDefault()} onClick={() => run(t)}>{t.text}</button>
        ))}
        <button type="button" className={btn} disabled={disabled} aria-label="Add link" onMouseDown={(e) => e.preventDefault()} onClick={link}>Link</button>
        {onPickImage && <button type="button" className={btn} disabled={disabled} aria-label="Add image" onMouseDown={(e) => e.preventDefault()} onClick={image}>Image</button>}
      </div>
      <div
        id={id}
        ref={area}
        role="textbox"
        aria-labelledby={`${id}-label`}
        aria-multiline="true"
        aria-invalid={error ? "true" : undefined}
        contentEditable={!disabled}
        suppressContentEditableWarning
        onInput={emit}
        onBlur={emit}
        onPaste={onPaste}
        className="qm-richtext min-h-[14rem] w-full overflow-auto rounded-qm border border-slate-400 bg-qm-surface px-3 py-2 text-qm-text focus:border-qm-primary-600"
      />
      {hint && <p className="mt-1 text-sm text-qm-muted-text">{hint}</p>}
      {error && <p role="alert" className="mt-1 text-sm font-semibold text-qm-danger">{error}</p>}
    </div>
  );
};
export default RichTextEditor;
