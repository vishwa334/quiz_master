import { fromLocalInput, toLocalInput } from "./quizRules";

/** Quiz API view -> form values (strings for inputs). */
export const formFromQuiz = (q, defaults = {}) => ({
  title: q ? q.title || "" : "",
  slug: q ? q.slug || "" : "",
  description: q ? q.description || "" : "",
  instructions: q ? q.instructions || "" : "",
  categoryId: q && q.categoryId != null ? String(q.categoryId) : "",
  difficulty: q ? q.difficulty || "" : "",
  visibility: q ? q.visibility : defaults.visibility || "PRIVATE",
  durationMinutes: q && q.durationMinutes != null ? String(q.durationMinutes) : "",
  startsAt: q ? toLocalInput(q.startsAt) : "",
  endsAt: q ? toLocalInput(q.endsAt) : "",
  maxAttempts: q && q.maxAttempts != null ? String(q.maxAttempts) : "",
  passMarks: q && q.passMarks != null ? String(q.passMarks) : "",
  negativeMarking: q ? !!q.negativeMarking : false,
  shuffleQuestions: q ? !!q.shuffleQuestions : false,
  shuffleOptions: q ? !!q.shuffleOptions : false,
  holdResults: q ? !!q.holdResults : false,
  showGrades: q ? q.showGrades !== false : true,
  reviewMode: q && q.reviewMode ? q.reviewMode : "FULL",
  price: q && q.pricePaise ? String(q.pricePaise / 100) : "",
  currency: q ? q.currency || "INR" : "INR",
});

const num = (v) => (v === "" || v == null ? null : Number(v));

/** Form values -> request body. `version` (optimistic lock) goes along on updates. */
export const toQuizRequest = (f, version) => ({
  title: f.title.trim(),
  slug: f.slug.trim() || null,
  description: f.description.trim() || null,
  instructions: f.instructions.trim() || null,
  categoryId: num(f.categoryId),
  difficulty: f.difficulty || null,
  visibility: f.visibility,
  durationMinutes: num(f.durationMinutes),
  startsAt: fromLocalInput(f.startsAt),
  endsAt: fromLocalInput(f.endsAt),
  maxAttempts: num(f.maxAttempts),
  passMarks: num(f.passMarks),
  negativeMarking: !!f.negativeMarking,
  shuffleQuestions: !!f.shuffleQuestions,
  shuffleOptions: !!f.shuffleOptions,
  holdResults: !!f.holdResults,
  showGrades: f.showGrades !== false,
  reviewMode: f.reviewMode || "FULL",
  pricePaise: f.price === "" ? 0 : Math.round(Number(f.price) * 100),
  currency: f.currency || "INR",
  version: version != null ? version : undefined,
});

/** Quick checks while editing (the server re-checks everything). Keys match the server's field names. */
export const validateQuizForm = (f) => {
  const e = {};
  if (f.title.trim().length < 3) e.title = "Give the quiz a title of at least 3 characters";
  if (f.slug && !/^[a-z0-9]+(-[a-z0-9]+)*$/.test(f.slug.trim())) e.slug = "Use lower-case letters, digits and single hyphens";
  if (f.durationMinutes !== "" && !(Number.isInteger(Number(f.durationMinutes)) && Number(f.durationMinutes) >= 1 && Number(f.durationMinutes) <= 600)) e.durationMinutes = "Duration must be 1 to 600 minutes";
  if (f.maxAttempts !== "" && !(Number.isInteger(Number(f.maxAttempts)) && Number(f.maxAttempts) >= 1 && Number(f.maxAttempts) <= 100)) e.maxAttempts = "Attempts must be 1 to 100, or empty for unlimited";
  if (f.passMarks !== "" && !(Number(f.passMarks) >= 0)) e.passMarks = "Pass marks must be 0 or more";
  if (f.price !== "" && !(Number(f.price) >= 0)) e.pricePaise = "Price must be 0 or more";
  if (f.startsAt && f.endsAt && new Date(f.endsAt) <= new Date(f.startsAt)) e.endsAt = "The exam must end after it starts";
  return e;
};
