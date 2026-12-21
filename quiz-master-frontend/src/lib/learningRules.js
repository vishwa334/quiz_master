import DOMPurify from "dompurify";

export const KINDS = [
  { value: "TUTORIAL", word: "tutorial", plural: "tutorials", label: "Tutorial", pluralLabel: "Tutorials" },
  { value: "BLOG", word: "blog", plural: "blogs", label: "Blog", pluralLabel: "Blogs" },
  { value: "NOTE", word: "note", plural: "notes", label: "PDF note", pluralLabel: "PDF notes" },
];
export const kindLabel = (k) => (KINDS.find((x) => x.value === String(k).toUpperCase()) || { label: k || "-" }).label;
export const kindFromWord = (w) => KINDS.find((x) => x.word === w || x.plural === w || x.value === String(w).toUpperCase()) || null;
export const hasBody = (kind) => kind !== "NOTE";

export const VISIBILITY_LABEL = { PUBLIC: "Public", COLLEGE: "My college", DEPARTMENT: "Departments" };
export const STATUS_LABEL = {
  DRAFT: "Draft", IN_REVIEW: "In review", PUBLISHED: "Published", REJECTED: "Rejected", UNPUBLISHED: "Unpublished", ARCHIVED: "Archived", TAKEN_DOWN: "Taken down",
};
export const STATUSES = Object.keys(STATUS_LABEL);

/** What each role may choose as visibility (the server decides; this is used before an item exists). */
export const visibilityFor = (roleKey) => {
  if (roleKey === "COLLEGE_ADMIN") return ["COLLEGE", "DEPARTMENT"];
  if (roleKey === "TEACHER") return ["DEPARTMENT"];
  return ["PUBLIC"];
};
export const needsDepartments = (visibility) => visibility === "DEPARTMENT";

export const authorPath = (item) => `/studio/learning/${item.id}`;
export const readPath = (kind, slug) => `/learn/${kindFromWord(String(kind).toLowerCase()) ? kindFromWord(String(kind).toLowerCase()).word : kind}/${slug}`;
export const cardPath = (c) => c.path || readPath(c.kind, c.slug);
export const listPathFor = (kind) => `/learn/${(kindFromWord(kind) || KINDS[0]).plural}`;

/** Server action names present for an item (ItemView.allowedActions). */
export const can = (item, action) => !!item && (item.allowedActions || []).includes(action);

export const fmtBytes = (n) => {
  const v = Number(n) || 0;
  if (v < 1024) return `${v} B`;
  if (v < 1024 * 1024) return `${(v / 1024).toFixed(1)} KB`;
  return `${(v / 1024 / 1024).toFixed(1)} MB`;
};

export const MAX_PDF_BYTES = 20 * 1024 * 1024;
/** Returns a message when the file cannot be a note, else null. `maxMb` follows the admin setting when known. */
export const checkPdf = (file, maxMb = 20) => {
  if (!file) return "Choose a PDF file.";
  const okType = file.type === "application/pdf" || /\.pdf$/i.test(file.name || "");
  if (!okType) return "Only PDF files can be uploaded as notes.";
  if (file.size > maxMb * 1024 * 1024) return `The PDF must be ${maxMb} MB or smaller.`;
  return null;
};

let hooked = false;
/** Every link in cleaned HTML opens safely. */
const hook = () => {
  if (hooked) return;
  hooked = true;
  DOMPurify.addHook("afterSanitizeAttributes", (node) => {
    if (node.tagName === "A") {
      node.setAttribute("rel", "nofollow noopener noreferrer");
      if (node.getAttribute("href") && /^https?:/i.test(node.getAttribute("href"))) node.setAttribute("target", "_blank");
    }
  });
};

/** Rendered body HTML always goes through here before dangerouslySetInnerHTML. No scripts, styles, iframes, forms or event handlers. */
export const cleanHtml = (html) => {
  hook();
  return DOMPurify.sanitize(String(html || ""), {
    ALLOWED_TAGS: ["h1", "h2", "h3", "h4", "p", "br", "hr", "strong", "b", "em", "i", "u", "s", "ul", "ol", "li", "a", "img", "blockquote", "pre", "code", "table", "thead", "tbody", "tr", "th", "td", "span", "div"],
    ALLOWED_ATTR: ["href", "src", "alt", "title", "colspan", "rowspan"],
    ALLOWED_URI_REGEXP: /^(?:(?:https?|mailto):|\/(?!\/)|#)/i,
    FORBID_TAGS: ["style", "script", "iframe", "form", "input", "object", "embed"],
  });
};

/** Body to JSON-ready request from the editor's draft. */
export const toRequest = (d) => ({
  kind: d.kind,
  title: d.title.trim(),
  summary: d.summary.trim() || null,
  bodyHtml: hasBody(d.kind) ? d.bodyHtml : null,
  videoUrl: d.videoUrl.trim() || null,
  categoryId: d.categoryId ? Number(d.categoryId) : null,
  tags: d.tags,
  visibility: d.visibility,
  departmentIds: needsDepartments(d.visibility) ? d.departmentIds : [],
  quizIds: d.quizIds,
});

export const draftFromItem = (item, defaults = {}) => ({
  kind: item ? item.kind : defaults.kind || "TUTORIAL",
  title: item ? item.title || "" : "",
  summary: item ? item.summary || "" : "",
  bodyHtml: item ? item.bodyHtml || "" : "",
  videoUrl: item ? item.videoUrl || "" : "",
  categoryId: item && item.categoryId ? String(item.categoryId) : "",
  tags: item ? item.tags || [] : [],
  visibility: item ? item.visibility : defaults.visibility || "PUBLIC",
  departmentIds: item ? (item.departments || []).map((d) => d.id) : [],
  quizIds: item ? (item.relatedQuizzes || []).map((q) => q.id) : [],
});

export const validateDraft = (d) => {
  const e = {};
  if (!d.title.trim()) e.title = "Give it a title.";
  if (d.visibility === "DEPARTMENT" && d.departmentIds.length === 0) e.departmentIds = "Choose at least one department.";
  if (d.videoUrl.trim() && !/^https?:\/\//i.test(d.videoUrl.trim())) e.videoUrl = "Use a full web address (https://...).";
  return e;
};

export const ERROR_TEXT = {
  REVIEW_REQUIRED: "This content needs the platform admin's review. Use Submit for review.",
  MEDIA_QUOTA_EXCEEDED: "Your college's image storage is full. Remove an image or ask the platform admin for more space.",
  LOGIN_REQUIRED: "Log in to download this note.",
  SLUG_TAKEN: "This link is already taken. Choose another.",
};
export const learningMessage = (err, fallback = "Something went wrong. Please try again.") => {
  const a = err && err.api;
  if (!a) return fallback;
  return ERROR_TEXT[a.code] || a.message || fallback;
};
