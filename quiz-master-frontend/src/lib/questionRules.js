// Per-type question rules, mirrored from the server (QuestionRules) so the editor shows problems while typing.
// The server stays the authority: its field errors are shown too. Errors are keyed like the server's: "content", "options",
// "options[1].text", "acceptedAnswers[0].answer", "marks", "negativeMarks".

export const QUESTION_TYPES = [
  { value: "SINGLE_CHOICE", label: "Single choice", hint: "One correct option" },
  { value: "MULTIPLE_CHOICE", label: "Multiple choice", hint: "One or more correct options" },
  { value: "TRUE_FALSE", label: "True / False", hint: "Two fixed options" },
  { value: "SHORT_ANSWER", label: "Short answer", hint: "Typed answer matched against accepted answers" },
  { value: "DESCRIPTIVE", label: "Descriptive", hint: "Long answer, marked by a teacher" },
];
export const typeLabel = (type) => (QUESTION_TYPES.find((t) => t.value === type) || { label: type || "-" }).label;
export const hasOptions = (type) => type === "SINGLE_CHOICE" || type === "MULTIPLE_CHOICE" || type === "TRUE_FALSE";

export const MIN_OPTIONS = 2;
export const MAX_OPTIONS = 10;
export const MAX_ACCEPTED = 10;

const blankOptions = (n) => Array.from({ length: n }, () => ({ text: "", correct: false }));

/** The options/answers a question of this type starts with. */
export const defaultsForType = (type) => {
  if (type === "TRUE_FALSE") return { options: [{ text: "True", correct: true }, { text: "False", correct: false }], acceptedAnswers: [] };
  if (type === "SHORT_ANSWER") return { options: [], acceptedAnswers: [{ answer: "", caseSensitive: false }] };
  if (type === "DESCRIPTIVE") return { options: [], acceptedAnswers: [] };
  return { options: blankOptions(4), acceptedAnswers: [] };
};

export const emptyQuestion = (type = "SINGLE_CHOICE") => ({
  type, content: "", marks: "5", negativeMarks: "0", explanation: "", imageKey: "", categoryId: "", ...defaultsForType(type),
});

/** Switching type keeps text and marks; options/answers that do not fit the new type are reset. */
export const changeType = (draft, type) => {
  if (type === draft.type) return draft;
  const keep = hasOptions(type) && hasOptions(draft.type) && type !== "TRUE_FALSE" && draft.type !== "TRUE_FALSE";
  const base = defaultsForType(type);
  let options = keep ? draft.options : base.options;
  // single choice keeps only the first correct option
  if (keep && type === "SINGLE_CHOICE") {
    let seen = false;
    options = options.map((o) => {
      const correct = o.correct && !seen;
      if (o.correct) seen = true;
      return { ...o, correct };
    });
  }
  return { ...draft, type, options, acceptedAnswers: base.acceptedAnswers };
};

/** A QuestionView from the API -> editor draft. */
export const draftFromQuestion = (q) => ({
  type: q.type,
  content: q.content || "",
  marks: q.marks != null ? String(q.marks) : "5",
  negativeMarks: q.negativeMarks != null ? String(q.negativeMarks) : "0",
  explanation: q.explanation || "",
  imageKey: q.imageKey || "",
  categoryId: q.categoryId != null ? String(q.categoryId) : "",
  options: (q.options || []).map((o) => ({ text: o.text, correct: !!o.correct })),
  acceptedAnswers: (q.acceptedAnswers || []).map((a) => ({ answer: a.answer, caseSensitive: !!a.caseSensitive })),
});

const decimalOk = (v) => /^\d+(\.\d{1,2})?$/.test(String(v).trim());

/** Every problem of a draft, keyed by field path. Empty object = valid. */
export const validateQuestion = (d) => {
  const err = {};
  if (!d.type) err.type = "Choose a question type";
  if (!String(d.content || "").trim()) err.content = "Write the question";
  else if (d.content.trim().length > 5000) err.content = "The question must be at most 5000 characters";

  const marks = String(d.marks ?? "").trim();
  if (marks === "" || !decimalOk(marks) || Number(marks) <= 0 || Number(marks) > 1000) err.marks = "Marks must be above 0 and at most 1000, with at most 2 decimals";
  const neg = String(d.negativeMarks ?? "").trim();
  if (neg !== "" && (!decimalOk(neg) || Number(neg) > 1000)) err.negativeMarks = "Negative marks must be 0 or more and at most 1000, with at most 2 decimals";
  if ((d.explanation || "").trim().length > 2000) err.explanation = "The explanation must be at most 2000 characters";

  const options = d.options || [];
  const answers = d.acceptedAnswers || [];
  if (d.type === "TRUE_FALSE") {
    const correct = options.filter((o) => o.correct).length;
    if (options.length !== 2) err.options = "A true/false question has exactly two options: True and False";
    else if (correct !== 1) err.options = "Mark exactly one option as correct";
  } else if (d.type === "SINGLE_CHOICE" || d.type === "MULTIPLE_CHOICE") {
    if (options.length < MIN_OPTIONS || options.length > MAX_OPTIONS) err.options = `Give between ${MIN_OPTIONS} and ${MAX_OPTIONS} options`;
    else {
      const seen = new Set();
      options.forEach((o, i) => {
        const t = String(o.text || "").trim();
        if (!t) err[`options[${i}].text`] = "Write the option text";
        else if (t.length > 1000) err[`options[${i}].text`] = "An option must be at most 1000 characters";
        else if (seen.has(t.toLowerCase())) err[`options[${i}].text`] = "This option repeats another one";
        seen.add(t.toLowerCase());
      });
      const correct = options.filter((o) => o.correct).length;
      if (!Object.keys(err).some((k) => k.startsWith("options["))) {
        if (d.type === "SINGLE_CHOICE" && correct !== 1) err.options = "Mark exactly one option as correct";
        if (d.type === "MULTIPLE_CHOICE" && correct < 1) err.options = "Mark at least one option as correct";
      }
    }
  } else if (d.type === "SHORT_ANSWER") {
    if (answers.length < 1 || answers.length > MAX_ACCEPTED) err.acceptedAnswers = `Give between 1 and ${MAX_ACCEPTED} accepted answers`;
    answers.forEach((a, i) => {
      const t = String(a.answer || "").trim();
      if (!t) err[`acceptedAnswers[${i}].answer`] = "Write the accepted answer";
      else if (t.length > 255) err[`acceptedAnswers[${i}].answer`] = "An answer must be at most 255 characters";
    });
  }
  return err;
};

/** Editor draft -> request body. */
export const toQuestionRequest = (d) => ({
  type: d.type,
  content: d.content.trim(),
  marks: d.marks === "" ? null : Number(d.marks),
  negativeMarks: d.negativeMarks === "" ? 0 : Number(d.negativeMarks),
  explanation: d.explanation.trim() || null,
  imageKey: d.imageKey || null,
  categoryId: d.categoryId === "" ? null : Number(d.categoryId),
  options: hasOptions(d.type) ? d.options.map((o) => ({ text: o.text.trim(), correct: !!o.correct })) : [],
  acceptedAnswers: d.type === "SHORT_ANSWER" ? d.acceptedAnswers.map((a) => ({ answer: a.answer.trim(), caseSensitive: !!a.caseSensitive })) : [],
});
