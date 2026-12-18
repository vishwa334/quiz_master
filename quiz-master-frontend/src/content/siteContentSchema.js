// Mirror of the backend SiteContentSchema (quiz-master-backend/.../support/SiteContentSchema.java).
// The admin editor builds its forms from this structure. The server stays the authority: it re-validates every save.
// Field types: text, longtext, image, link, boolean, list (items = the fields of one list entry).

const text = (name, label, max, extra = {}) => ({ name, label, type: "text", max, ...extra });
const longtext = (name, label, max, extra = {}) => ({ name, label, type: "longtext", max, ...extra });
const image = (name, label = "Image") => ({ name, label, type: "image", max: 200 });
const link = (name, label = "Link") => ({ name, label, type: "link", max: 500 });
const bool = (name, label) => ({ name, label, type: "boolean" });
const list = (name, label, max, itemLabel, items) => ({ name, label, type: "list", max, itemLabel, items });
const section = (key, label, fields) => ({ key, label, fields });
const legal = (title) => [
  section("main", title, [
    text("title", "Title", 120), longtext("notice", "Notice", 300), text("lastUpdated", "Last updated (YYYY-MM-DD)", 20),
    list("sections", "Sections", 30, "Section", [text("heading", "Heading", 120), longtext("text", "Text", 5000)]),
  ]),
];

export const LINK_HINT = "A page on this site starting with / (for example /pricing) or a full https:// address.";
export const IMAGE_RULES = "PNG, JPEG or WebP, up to 2 MB.";
export const MAX_UPLOAD_BYTES = 2 * 1024 * 1024;
export const ALLOWED_IMAGE_TYPES = ["image/png", "image/jpeg", "image/webp"];

export const SITE_PAGES = [
  {
    key: "home", label: "Home", route: "/",
    sections: [
      section("hero", "Hero banner", [
        text("headline", "Headline", 120), longtext("subheadline", "Sub-headline", 400), image("image"),
        list("ctas", "Buttons", 4, "Button", [text("label", "Button label", 40), link("link")]),
      ]),
      section("audiences", "Who it is for", [
        text("title", "Title", 120), longtext("subtitle", "Subtitle", 300),
        list("items", "Audience cards", 6, "Card", [
          text("title", "Title", 60), longtext("text", "Text", 300), image("image"), text("linkLabel", "Link label", 40), link("link"),
        ]),
      ]),
      section("subjects", "Subjects", [
        text("heading", "Heading", 120), longtext("intro", "Introduction", 300),
        list("items", "Subjects", 12, "Subject", [text("title", "Title", 60), longtext("description", "Description", 300), image("image")]),
      ]),
      section("how_it_works", "How it works", [
        text("title", "Title", 120), longtext("subtitle", "Subtitle", 300),
        list("steps", "Steps", 6, "Step", [text("title", "Title", 80), longtext("text", "Text", 300), image("image")]),
      ]),
      section("features", "Features", [
        text("title", "Title", 120), longtext("subtitle", "Subtitle", 300),
        list("items", "Features", 12, "Feature", [text("title", "Title", 80), longtext("text", "Text", 300), bool("comingSoon", "Mark as coming soon"), image("image")]),
      ]),
      section("faq", "Frequently asked questions", [
        text("heading", "Heading", 120),
        list("items", "Questions", 12, "Question", [text("question", "Question", 200), longtext("answer", "Answer", 1000)]),
      ]),
      section("cta", "Closing call to action", [
        text("headline", "Headline", 120), longtext("text", "Text", 300), text("buttonLabel", "Button label", 40), link("buttonLink", "Button link"),
      ]),
      section("footer", "Footer", [
        longtext("tagline", "Tagline", 200), text("copyright", "Copyright line", 120),
        list("links", "Footer links", 12, "Link", [text("label", "Label", 40), link("link")]),
      ]),
    ],
  },
  {
    key: "about", label: "About", route: "/about",
    sections: [
      section("main", "About page", [
        text("title", "Title", 120), longtext("intro", "Introduction", 600), image("image"),
        list("sections", "Sections", 8, "Section", [text("heading", "Heading", 120), longtext("text", "Text", 1500)]),
      ]),
    ],
  },
  {
    key: "pricing", label: "Pricing", route: "/pricing",
    sections: [
      section("main", "Pricing page", [
        text("title", "Title", 120), longtext("subtitle", "Subtitle", 400), longtext("note", "Note", 400),
        list("plans", "Plans", 6, "Plan", [
          text("name", "Plan name", 60), text("priceLabel", "Price label", 60), longtext("description", "Description", 300),
          longtext("features", "Features (one per line)", 600), text("ctaLabel", "Button label", 40), link("ctaLink", "Button link"),
          bool("highlighted", "Highlight this plan"),
        ]),
      ]),
    ],
  },
  {
    key: "contact", label: "Contact", route: "/contact",
    sections: [
      section("main", "Contact page", [
        text("title", "Title", 120), longtext("intro", "Introduction", 600), text("email", "Email", 120), text("phone", "Phone", 40),
        longtext("address", "Address", 300), text("hours", "Opening hours", 120), longtext("formNotice", "Form notice", 300),
      ]),
    ],
  },
  { key: "terms", label: "Terms of use", route: "/terms", sections: legal("Terms of use") },
  { key: "privacy", label: "Privacy policy", route: "/privacy", sections: legal("Privacy policy") },
  { key: "refund", label: "Refund policy", route: "/refund-policy", sections: legal("Refund policy") },
  {
    key: "become_creator", label: "Become a creator", route: "/become-a-creator",
    sections: [
      section("main", "Become a creator page", [
        text("title", "Title", 120), longtext("intro", "Introduction", 600), image("image"),
        list("benefits", "Benefits", 8, "Benefit", [text("title", "Title", 80), longtext("text", "Text", 300)]),
        text("ctaLabel", "Button label", 40), link("ctaLink", "Button link"), longtext("comingSoonNote", "Coming soon note", 300),
      ]),
    ],
  },
  {
    key: "college_registration", label: "College registration", route: "/college-registration",
    sections: [
      section("intro", "Registration page text", [
        text("title", "Title", 120), longtext("intro", "Introduction", 600), longtext("notice", "Notice", 300), longtext("successMessage", "Success message", 300), image("image"),
      ]),
    ],
  },
];

export const findPage = (key) => SITE_PAGES.find((p) => p.key === key);
export const findSection = (pageKey, sectionKey) => {
  const page = findPage(pageKey);
  return page ? page.sections.find((s) => s.key === sectionKey) : undefined;
};

/** An empty entry for a list: every field blank (booleans false). */
export const blankItem = (fields) => Object.fromEntries(fields.map((f) => [f.name, f.type === "boolean" ? false : f.type === "list" ? [] : ""]));

/** Client-side hint check only (the server decides). Returns an error message or null. */
export const checkLinkHint = (value) => {
  if (!value) return null;
  if (value.startsWith("/") && !value.startsWith("//") && !/[\s\\<>"']/.test(value)) return null;
  if (/^https:\/\/[^\s/]+/i.test(value) && !/[\s\\<>"']/.test(value)) return null;
  return "Must be a page on this site starting with / or an https:// link";
};

/** Client-side image pre-check before upload. Returns an error message or null. */
export const checkImageFile = (file) => {
  if (!file) return "Choose a file";
  if (!ALLOWED_IMAGE_TYPES.includes(file.type)) return "Only PNG, JPEG or WebP images are allowed";
  if (file.size > MAX_UPLOAD_BYTES) return "The image is larger than 2 MB";
  return null;
};

/** Keeps only the fields the schema knows (the server rejects unknown keys) and fills missing ones with blanks. */
export const normalizeContent = (fields, value) => {
  const out = {};
  fields.forEach((f) => {
    const v = value ? value[f.name] : undefined;
    if (f.type === "list") out[f.name] = (Array.isArray(v) ? v : []).map((item) => normalizeContent(f.items, item));
    else if (f.type === "boolean") out[f.name] = v === true;
    else out[f.name] = typeof v === "string" ? v : "";
  });
  return out;
};

/** The body for PUT: visible + normalized fields. */
export const toSaveBody = (section, value) => ({ visible: value.visible !== false, ...normalizeContent(section.fields, value) });
