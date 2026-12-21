/** Money and wording helpers for paid quizzes. All amounts arrive as whole paise. */

/** 49900 -> "₹499.00" (always 2 decimals, thousands separated). */
export const rupees = (paise, currency = "INR") => {
  const n = Number(paise);
  const value = Number.isFinite(n) ? n : 0;
  const sign = value < 0 ? "-" : "";
  const [whole, frac] = (Math.abs(value) / 100).toFixed(2).split(".");
  const grouped = whole.replace(/\B(?=(\d{3})+(?!\d))/g, ",");
  const sym = !currency || currency === "INR" ? "\u20B9" : `${currency} `;
  return `${sign}${sym}${grouped}.${frac}`;
};

/** "499" or "499.50" typed by a person -> paise, or null when it is not a valid positive amount with at most 2 decimals. */
export const toPaise = (text) => {
  const s = String(text == null ? "" : text).trim();
  if (!/^\d+(\.\d{1,2})?$/.test(s)) return null;
  const paise = Math.round(Number(s) * 100);
  return paise > 0 ? paise : null;
};

export const PAYMENT_ERRORS = {
  PAYMENT_REQUIRED: "This quiz is paid. Buy it to start.",
  ALREADY_ENTITLED: "You already have access to this quiz.",
  NOT_PAID_QUIZ: "This quiz is not for sale.",
  PAYOUT_ACCOUNT_REQUIRED: "Connect your payout account before you publish a paid quiz. Open Earnings to connect payouts.",
  REFUND_ALREADY_REQUESTED: "A refund request for this payment is already waiting for review.",
  NOT_REFUNDABLE: "This payment cannot be refunded.",
  ATTEMPT_ALREADY_SUBMITTED: "The buyer has already submitted an attempt. Turn on \"Refund anyway\" to refund after an attempt.",
  PAYMENT_GATEWAY_ERROR: "The payment provider could not be reached. Nothing was charged. Please try again.",
  RECEIPT_NOT_AVAILABLE: "A receipt is available once the payment has been received.",
  PAYMENT_NOT_PENDING: "This payment can no longer be completed. Start a new purchase.",
};
export const paymentMessage = (api, fallback = "That did not work. Please try again.") =>
  (api && (PAYMENT_ERRORS[api.code] || api.message)) || fallback;

/** Payment, refund, earning and settlement states: label and badge tone. */
export const PAY_STATES = {
  CREATED: ["Started", "neutral"], PENDING: ["Waiting for payment", "warning"], PAID: ["Paid", "success"], FAILED: ["Failed", "danger"],
  CANCELLED: ["Cancelled", "neutral"], PARTIALLY_REFUNDED: ["Partly refunded", "warning"], REFUNDED: ["Refunded", "neutral"],
  REQUESTED: ["Requested", "warning"], APPROVED: ["Approved", "primary"], PROCESSED: ["Refunded", "success"], REJECTED: ["Rejected", "danger"],
  HELD: ["Held until payouts are connected", "warning"], AVAILABLE: ["Available", "primary"], PAID_OUT: ["Paid out", "success"], REVERSED: ["Reversed", "neutral"],
  SIMULATED: ["Simulated", "neutral"],
};

/** Only http(s) addresses are followed after checkout. */
export const safeRedirect = (url) => typeof url === "string" && /^https?:\/\//i.test(url);
export const goTo = (url) => window.location.assign(url);

export const GATEWAYS = ["STRIPE", "DEMO"];
