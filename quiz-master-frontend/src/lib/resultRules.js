import { toast } from "react-toastify";
import { saveBlob } from "./download";

/** Friendly text for the 409/429/404 codes of the results APIs (the server message is the fallback). */
export const RESULT_ERRORS = {
  RESULT_NOT_PUBLISHED: "Your result has not been published yet. You will get an email when it is.",
  RESULT_NOT_READY: "This attempt has not been evaluated yet.",
  REVIEW_NOT_AVAILABLE: "The teacher has turned off answer review for this quiz. Your score is shown on your result card.",
  ATTEMPT_NOT_PUBLISHED: "A certificate can only be issued once the result is published.",
  NOT_PASSED: "A certificate can only be issued for a student who passed.",
  ALREADY_ISSUED: "A certificate has already been issued for this attempt.",
  CERTIFICATE_REVOKED: "This certificate has been revoked.",
  RATE_LIMITED: "Too many checks. Please wait a minute and try again.",
};
export const resultMessage = (api, fallback = "That did not work. Please try again.") =>
  (api && (RESULT_ERRORS[api.code] || (api.status === 429 && RESULT_ERRORS.RATE_LIMITED) || api.message)) || fallback;

/** Reasons a bulk issue skipped an attempt. */
export const SKIP_REASONS = {
  NOT_FOUND: "Not found",
  NOT_PUBLISHED: "Result not published",
  NOT_PASSED: "Did not pass",
  ALREADY_ISSUED: "Already has a certificate",
};

export const REVIEW_MODES = [
  { value: "FULL", label: "Answers, correct answers and explanations" },
  { value: "MY_ANSWERS", label: "Only the student's own answers and marks" },
  { value: "SCORE_ONLY", label: "Score only (no answer review)" },
];

/** Runs a Blob fetch and saves the file (token travels in the request header, never in a link). Resolves true on success. */
export const downloadBlob = async (fetchBlob, fileName) => {
  const blob = await fetchBlob();
  saveBlob(blob, fileName);
  return true;
};

export const pct = (v) => (v === null || v === undefined ? "-" : `${Number(v).toFixed(2).replace(/\.?0+$/, "")}%`);
export const marks = (v) => (v === null || v === undefined ? "-" : String(Number(v)));
export const timeTaken = (seconds) => {
  if (seconds === null || seconds === undefined) return "-";
  const m = Math.floor(seconds / 60);
  const s = seconds % 60;
  return m ? `${m} min ${s} s` : `${s} s`;
};
export const TYPE_LABEL = { SINGLE_CHOICE: "Single choice", MULTIPLE_CHOICE: "Multiple choice", MCQ_SINGLE: "Single choice", MCQ_MULTIPLE: "Multiple choice", TRUE_FALSE: "True / False", SHORT_ANSWER: "Short answer", DESCRIPTIVE: "Written answer" };

/** Staff may issue a certificate for a published, passed attempt that has none yet; revoke an issued one. */
export const canIssue = (a) => a.status === "PUBLISHED" && a.passed === true && !a.certificateId;
export const canRevoke = (a) => !!a.certificateId;

/** Grade scale checks that mirror the server's (1-12 bands, unique grades up to 5 characters, strictly descending, last band 0). */
export const validateBands = (bands) => {
  const errors = {};
  if (bands.length < 1 || bands.length > 12) errors.form = "A grade scale has 1 to 12 grades.";
  const seen = new Set();
  bands.forEach((b, i) => {
    const g = String(b.grade || "").trim();
    if (!g) errors[`bands[${i}].grade`] = "Enter the grade";
    else if (g.length > 5) errors[`bands[${i}].grade`] = "A grade has at most 5 characters";
    else if (seen.has(g.toLowerCase())) errors[`bands[${i}].grade`] = "Each grade can be used once";
    seen.add(g.toLowerCase());
    const raw = b.minPercent;
    const n = Number(raw);
    if (raw === "" || raw === null || raw === undefined || Number.isNaN(n) || n < 0 || n > 100) errors[`bands[${i}].minPercent`] = "Enter a percentage from 0 to 100";
    else if (i > 0 && !(n < Number(bands[i - 1].minPercent))) errors[`bands[${i}].minPercent`] = "Must be lower than the grade above";
    else if (i === bands.length - 1 && n !== 0) errors[`bands[${i}].minPercent`] = "The last grade must start at 0";
  });
  return errors;
};

/** downloadBlob that shows the friendly error as a toast (for menu actions that have no place for an inline message). */
export const downloadWithToast = async (fetchBlob, fileName, failure = "Could not download the file.") => {
  try {
    await downloadBlob(fetchBlob, fileName);
    return true;
  } catch (e) {
    toast.error(resultMessage(e.api, failure), { position: "top-center" });
    return false;
  }
};
