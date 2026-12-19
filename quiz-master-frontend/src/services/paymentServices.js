import axios from "axios";
import { del, get, getBlob, post, put, readApi } from "./apiClient";

const query = (params) => {
  const q = new URLSearchParams();
  Object.entries(params || {}).forEach(([k, v]) => {
    if (v !== undefined && v !== null && v !== "") q.set(k, v);
  });
  const s = q.toString();
  return s ? `?${s}` : "";
};

/** Paid quizzes: checkout, my purchases, receipts, refund requests, creator earnings and the admin finance screens. Money is whole paise. */
const paymentServices = {
  /** Public (no token): which gateway is active, so a DEMO badge can show. */
  config: async () => {
    try {
      return (await axios.get("/api/public/payments/config")).data;
    } catch (error) {
      error.api = readApi(error);
      throw error;
    }
  },
  checkout: (quizId) => post(`/api/quizzes/${quizId}/checkout`),
  demoComplete: (ref) => post(`/api/payments/demo/${encodeURIComponent(ref)}/complete`),
  get: (ref) => get(`/api/payments/${encodeURIComponent(ref)}`),
  mine: (params) => get("/api/me/payments", params),
  receipt: (ref) => getBlob(`/api/payments/${encodeURIComponent(ref)}/receipt.pdf`),
  requestRefund: (ref, reason) => post(`/api/payments/${encodeURIComponent(ref)}/refund-requests`, { reason }),

  creatorSummary: () => get("/api/creator/earnings/summary"),
  creatorEarnings: (params) => get("/api/creator/earnings", params),
  payoutAccount: () => get("/api/creator/payout-account"),
  startOnboarding: () => post("/api/creator/payout-account/onboarding-link"),

  adminPayments: (params) => get("/api/admin/payments", params),
  adminPayment: (ref) => get(`/api/admin/payments/${encodeURIComponent(ref)}`),
  adminExport: (params) => getBlob(`/api/admin/payments/export.csv${query(params)}`),
  adminRefund: (ref, body) => post(`/api/admin/payments/${encodeURIComponent(ref)}/refund`, body),
  adminRefunds: (params) => get("/api/admin/refunds", params),
  approveRefund: (id, body) => post(`/api/admin/refunds/${id}/approve`, body),
  rejectRefund: (id, note) => post(`/api/admin/refunds/${id}/reject`, { note: note || undefined }),
  finance: (params) => get("/api/admin/finance/summary", params),
  settlements: (params) => get("/api/admin/settlements", params),
  commissionDefault: () => get("/api/admin/commission/default"),
  setCommissionDefault: (ratePercent) => put("/api/admin/commission/default", { ratePercent }),
  commissionOverrides: (params) => get("/api/admin/commission/creators", params),
  setCommissionOverride: (userId, ratePercent) => put(`/api/admin/commission/creators/${userId}`, { ratePercent }),
  removeCommissionOverride: (userId) => del(`/api/admin/commission/creators/${userId}`),
};
export default paymentServices;
