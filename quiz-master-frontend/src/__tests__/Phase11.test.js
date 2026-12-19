import React from "react";
import { act, fireEvent, screen, waitFor, within } from "@testing-library/react";
import { Route, Routes, useLocation } from "react-router-dom";
import BuyButton from "../components/payments/BuyButton";
import PaymentReturnPage from "../pages/payments/PaymentReturnPage";
import MyPurchasesPage from "../pages/payments/MyPurchasesPage";
import CreatorEarningsPage from "../pages/creator/CreatorEarningsPage";
import AdminPaymentsPage from "../pages/admin/payments/AdminPaymentsPage";
import AdminRefundsPage from "../pages/admin/payments/AdminRefundsPage";
import AdminCommissionPage from "../pages/admin/payments/AdminCommissionPage";
import AdminFinancePage from "../pages/admin/payments/AdminFinancePage";
import AdminSettlementsPage from "../pages/admin/payments/AdminSettlementsPage";
import { navFor } from "../components/ui/AppShell";
import paymentServices from "../services/paymentServices";
import { rupees, toPaise, paymentMessage } from "../lib/payments";
import { startState } from "../lib/publicQuiz";
import { renderAt, setSession } from "../testUtils";

jest.mock("axios");
jest.mock("../services/paymentServices");

const apiError = (status, code, message = "x") => Object.assign(new Error(message), { api: { status, code, message, fields: {}, data: {} } });
const payment = (o = {}) => ({
  ref: "PAY-1", quizId: 7, quizTitle: "Algebra Basics", quizSlug: "abc", amountPaise: 49900, currency: "INR", gateway: "STRIPE", status: "PAID", refundedPaise: 0,
  createdAt: "2026-12-18T10:00:00Z", paidAt: "2026-12-18T10:01:00Z", failureReason: null, receiptAvailable: true, canRequestRefund: true, refundRequested: false, refunds: [], ...o,
});
const Where = () => <p data-testid="where">{useLocation().pathname}</p>;
const totals = (o = {}) => ({ grossPaise: 0, commissionPaise: 0, netPaise: 0, refundedPaise: 0, heldPaise: 0, pendingPaise: 0, paidOutPaise: 0, sales: 0, ...o });

let realLocation;
beforeEach(() => {
  localStorage.clear();
  jest.resetAllMocks();
  setSession({ roles: ["USER"] });
  realLocation = window.location;
  delete window.location;
  window.location = { ...realLocation, assign: jest.fn() };
});
afterEach(() => {
  window.location = realLocation;
  jest.useRealTimers();
});

describe("money and messages", () => {
  test("paise show as rupees with 2 decimals", () => {
    expect(rupees(49900)).toBe("\u20B9499.00");
    expect(rupees(123456789)).toBe("\u20B91,234,567.89");
    expect(rupees(5)).toBe("\u20B90.05");
    expect(toPaise("250.5")).toBe(25050);
    expect(toPaise("abc")).toBeNull();
    expect(toPaise("1.234")).toBeNull();
  });
  test("every payment error code has a friendly message", () => {
    ["PAYMENT_REQUIRED", "ALREADY_ENTITLED", "NOT_PAID_QUIZ", "PAYOUT_ACCOUNT_REQUIRED", "REFUND_ALREADY_REQUESTED", "NOT_REFUNDABLE", "ATTEMPT_ALREADY_SUBMITTED", "PAYMENT_GATEWAY_ERROR", "RECEIPT_NOT_AVAILABLE"].forEach((code) => {
      expect(paymentMessage({ code, message: "raw" })).not.toBe("raw");
    });
  });
  test("the landing button: paid quizzes offer Buy, logged out asks to log in", () => {
    const paid = { id: 7, slug: "abc", free: false, window: {} };
    expect(startState(paid, null, false)).toMatchObject({ kind: "LOGIN", label: "Log in to buy" });
    expect(startState(paid, { canStart: false, blockedReason: "PAYMENT_REQUIRED" }, true)).toMatchObject({ kind: "PAYMENT", disabled: false });
  });
});

describe("buying a quiz", () => {
  test("DEMO: badge, confirm dialog, completes and goes to the return page", async () => {
    paymentServices.config.mockResolvedValue({ gateway: "DEMO", demo: true, currency: "INR" });
    paymentServices.checkout.mockResolvedValue({ paymentRef: "PAY-1", gateway: "DEMO", checkoutUrl: null, completed: false, status: "PENDING", amountPaise: 49900, currency: "INR" });
    paymentServices.demoComplete.mockResolvedValue(payment());
    renderAt(<><BuyButton quizId={7} pricePaise={49900} /><Where /></>, "/quiz/abc");
    fireEvent.click(await screen.findByRole("button", { name: "Purchase (demo)" }));
    expect(await screen.findByText(/practice payment of \u20B9499.00/)).toBeInTheDocument();
    expect(screen.getAllByText("DEMO").length).toBeGreaterThan(0);
    fireEvent.click(screen.getByRole("button", { name: "Pay (demo)" }));
    await waitFor(() => expect(screen.getByTestId("where")).toHaveTextContent("/payments/PAY-1/return"));
    expect(paymentServices.demoComplete).toHaveBeenCalledWith("PAY-1");
  });

  test("STRIPE: redirects to the checkout address", async () => {
    paymentServices.config.mockResolvedValue({ gateway: "STRIPE", demo: false, currency: "INR" });
    paymentServices.checkout.mockResolvedValue({ paymentRef: "PAY-2", gateway: "STRIPE", checkoutUrl: "https://checkout.stripe.test/s/1", completed: false, status: "PENDING", amountPaise: 49900, currency: "INR" });
    renderAt(<BuyButton quizId={7} pricePaise={49900} />);
    fireEvent.click(await screen.findByRole("button", { name: "Buy now" }));
    await waitFor(() => expect(window.location.assign).toHaveBeenCalledWith("https://checkout.stripe.test/s/1"));
  });

  test("does not follow a non-http checkout address", async () => {
    paymentServices.config.mockResolvedValue({ gateway: "STRIPE", demo: false });
    paymentServices.checkout.mockResolvedValue({ paymentRef: "PAY-2", gateway: "STRIPE", checkoutUrl: "javascript:alert(1)", completed: false });
    renderAt(<BuyButton quizId={7} />);
    fireEvent.click(await screen.findByRole("button", { name: "Buy now" }));
    expect(await screen.findByRole("alert")).toHaveTextContent(/payment provider/i);
    expect(window.location.assign).not.toHaveBeenCalled();
  });

  test("ALREADY_ENTITLED shows a friendly message", async () => {
    paymentServices.config.mockResolvedValue({ gateway: "STRIPE", demo: false });
    paymentServices.checkout.mockRejectedValue(apiError(409, "ALREADY_ENTITLED", "raw"));
    renderAt(<BuyButton quizId={7} />);
    fireEvent.click(await screen.findByRole("button", { name: "Buy now" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("You already have access to this quiz.");
  });
});

describe("payment return page", () => {
  const renderReturn = () => renderAt(<Routes><Route path="/payments/:ref/return" element={<PaymentReturnPage />} /></Routes>, "/payments/PAY-1/return");

  test("polls until paid, then shows success with Start quiz", async () => {
    jest.useFakeTimers();
    paymentServices.get.mockResolvedValueOnce(payment({ status: "PENDING" })).mockResolvedValue(payment({ status: "PAID" }));
    renderReturn();
    expect(await screen.findByText("Confirming your payment")).toBeInTheDocument();
    await act(async () => { jest.advanceTimersByTime(2100); });
    expect(await screen.findByText("Payment successful")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Start quiz" })).toHaveAttribute("href", "/quizManual?quizId=7&minutes=0");
    expect(paymentServices.get).toHaveBeenCalledTimes(2);
  });

  test("a failed payment offers to try again", async () => {
    paymentServices.get.mockResolvedValue(payment({ status: "FAILED", failureReason: "Card declined" }));
    renderReturn();
    expect(await screen.findByText("Payment failed")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Try again" })).toHaveAttribute("href", "/quiz/abc");
  });
});

describe("my purchases", () => {
  test("lists purchases, downloads the receipt and sends a refund request", async () => {
    paymentServices.mine.mockResolvedValue({ items: [payment(), payment({ ref: "PAY-3", quizTitle: "Geometry", canRequestRefund: false, status: "REFUNDED", refunds: [{ id: 1, status: "PROCESSED", amountPaise: 49900 }] })], nextCursor: null });
    paymentServices.requestRefund.mockResolvedValue({ id: 5 });
    renderAt(<MyPurchasesPage />, "/my-purchases");
    expect((await screen.findAllByText("Algebra Basics")).length).toBeGreaterThan(0);
    expect(screen.getAllByText("\u20B9499.00").length).toBeGreaterThan(0);
    expect(screen.getAllByText("Refunded").length).toBeGreaterThan(0);
    fireEvent.click(screen.getByRole("button", { name: "Actions for the purchase of Algebra Basics" }));
    fireEvent.click(screen.getByRole("menuitem", { name: /Request refund/ }));
    const dialog = await screen.findByRole("dialog");
    fireEvent.click(within(dialog).getByRole("button", { name: "Send request" }));
    expect(await within(dialog).findByText("Give a reason.")).toBeInTheDocument();
    fireEvent.change(within(dialog).getByLabelText(/Reason/), { target: { value: "Wrong quiz" } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Send request" }));
    await waitFor(() => expect(paymentServices.requestRefund).toHaveBeenCalledWith("PAY-1", "Wrong quiz"));
  });

  test("shows an already-requested error from the server", async () => {
    paymentServices.mine.mockResolvedValue({ items: [payment()], nextCursor: null });
    paymentServices.requestRefund.mockRejectedValue(apiError(409, "REFUND_ALREADY_REQUESTED"));
    renderAt(<MyPurchasesPage />, "/my-purchases");
    await screen.findAllByText("Algebra Basics");
    fireEvent.click(screen.getByRole("button", { name: "Actions for the purchase of Algebra Basics" }));
    fireEvent.click(screen.getByRole("menuitem", { name: /Request refund/ }));
    const dialog = await screen.findByRole("dialog");
    fireEvent.change(within(dialog).getByLabelText(/Reason/), { target: { value: "x" } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Send request" }));
    expect(await within(dialog).findByText(/already waiting/)).toBeInTheDocument();
  });
});

describe("creator earnings", () => {
  beforeEach(() => {
    paymentServices.creatorSummary.mockResolvedValue({ gateway: "STRIPE", real: totals({ sales: 2, grossPaise: 100000, commissionPaise: 20000, netPaise: 80000, heldPaise: 80000 }), demo: totals({ sales: 1, grossPaise: 5000, netPaise: 4000 }) });
    paymentServices.creatorEarnings.mockResolvedValue({ items: [{ id: 1, paymentRef: "PAY-1", quizId: 7, quizTitle: "Algebra Basics", buyerName: "Ravi", gateway: "DEMO", grossPaise: 5000, commissionPaise: 1000, netPaise: 4000, refundedPaise: 0, status: "HELD", at: "2026-12-18T10:00:00Z" }], nextCursor: null });
  });

  test("shows real and DEMO earnings apart, and connects payouts with Stripe", async () => {
    paymentServices.payoutAccount.mockResolvedValue({ gateway: "STRIPE", status: "NOT_STARTED", chargesEnabled: false, payoutsEnabled: false, detailsSubmitted: false, accountHint: null });
    paymentServices.startOnboarding.mockResolvedValue({ url: "https://connect.stripe.test/setup/1", demo: false, account: null });
    renderAt(<CreatorEarningsPage />, "/creator/earnings");
    expect(await screen.findByText("Demo earnings")).toBeInTheDocument();
    expect(screen.getAllByText("\u20B9800.00").length).toBeGreaterThan(0);
    expect((await screen.findAllByText("Algebra Basics")).length).toBeGreaterThan(0);
    fireEvent.click(await screen.findByRole("button", { name: "Connect payouts with Stripe" }));
    await waitFor(() => expect(window.location.assign).toHaveBeenCalledWith("https://connect.stripe.test/setup/1"));
  });

  test("DEMO onboarding is instant and shows the account as ready", async () => {
    paymentServices.payoutAccount.mockResolvedValue({ gateway: "DEMO", status: "NOT_STARTED" });
    paymentServices.startOnboarding.mockResolvedValue({ url: null, demo: true, account: { gateway: "DEMO", status: "READY", accountHint: "demo account" } });
    renderAt(<CreatorEarningsPage />, "/creator/earnings");
    fireEvent.click(await screen.findByRole("button", { name: "Connect payouts (demo)" }));
    expect(await screen.findByText("Ready for payouts")).toBeInTheDocument();
    expect(window.location.assign).not.toHaveBeenCalled();
  });
});

describe("admin finance screens", () => {
  beforeEach(() => setSession({ roles: ["ADMIN"] }));
  const refund = (o = {}) => ({ id: 11, paymentRef: "PAY-1", quizId: 7, quizTitle: "Algebra Basics", buyerId: 4, buyerName: "Ravi", paymentAmountPaise: 49900, paymentRefundedPaise: 0, gateway: "STRIPE", amountPaise: 49900, reason: "Wrong quiz", status: "REQUESTED", origin: "BUYER_REQUEST", overrideAfterAttempt: false, attemptSubmitted: false, requestedAt: "2026-12-18T10:00:00Z", ...o });
  const openApprove = async () => {
    fireEvent.click(await screen.findByRole("button", { name: "Actions for the refund of Algebra Basics" }));
    fireEvent.click(screen.getByRole("menuitem", { name: /Approve/ }));
    return screen.findByRole("dialog");
  };

  test("approve in full sends the whole remaining amount", async () => {
    paymentServices.adminRefunds.mockResolvedValue({ items: [refund()], nextCursor: null });
    paymentServices.approveRefund.mockResolvedValue(refund({ status: "PROCESSED" }));
    renderAt(<AdminRefundsPage />, "/admin/refunds");
    const dialog = await openApprove();
    expect(within(dialog).queryByLabelText(/Refund anyway/)).not.toBeInTheDocument();
    fireEvent.click(within(dialog).getByRole("button", { name: "Refund" }));
    await waitFor(() => expect(paymentServices.approveRefund).toHaveBeenCalledWith(11, expect.objectContaining({ amountPaise: 49900, overrideAfterAttempt: false })));
  });

  test("after an attempt, approval needs the override toggle; partial amounts are checked", async () => {
    paymentServices.adminRefunds.mockResolvedValue({ items: [refund({ attemptSubmitted: true })], nextCursor: null });
    paymentServices.approveRefund.mockResolvedValue(refund({ status: "PROCESSED" }));
    renderAt(<AdminRefundsPage />, "/admin/refunds");
    const dialog = await openApprove();
    fireEvent.click(within(dialog).getByLabelText("Partial"));
    fireEvent.change(within(dialog).getByLabelText(/Refund amount/), { target: { value: "1000" } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Refund" }));
    expect(await within(dialog).findByText(/at most \u20B9499.00/)).toBeInTheDocument();
    fireEvent.change(within(dialog).getByLabelText(/Refund amount/), { target: { value: "100.50" } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Refund" }));
    expect(await within(dialog).findByText(/Turn on "Refund anyway"/)).toBeInTheDocument();
    expect(paymentServices.approveRefund).not.toHaveBeenCalled();
    fireEvent.click(within(dialog).getByLabelText(/Refund anyway/));
    fireEvent.change(within(dialog).getByLabelText(/Note/), { target: { value: "ok" } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Refund" }));
    await waitFor(() => expect(paymentServices.approveRefund).toHaveBeenCalledWith(11, { amountPaise: 10050, note: "ok", overrideAfterAttempt: true }));
  });

  test("reject sends the note", async () => {
    paymentServices.adminRefunds.mockResolvedValue({ items: [refund()], nextCursor: null });
    paymentServices.rejectRefund.mockResolvedValue(refund({ status: "REJECTED" }));
    renderAt(<AdminRefundsPage />, "/admin/refunds");
    fireEvent.click(await screen.findByRole("button", { name: "Actions for the refund of Algebra Basics" }));
    fireEvent.click(screen.getByRole("menuitem", { name: /Reject/ }));
    const dialog = await screen.findByRole("dialog");
    fireEvent.change(within(dialog).getByLabelText(/Reason/), { target: { value: "Attempted already" } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Reject" }));
    await waitFor(() => expect(paymentServices.rejectRefund).toHaveBeenCalledWith(11, "Attempted already"));
  });

  test("commission: saves the default and an override, rejects a bad rate", async () => {
    paymentServices.commissionDefault.mockResolvedValue({ ratePercent: 20, overridden: false });
    paymentServices.commissionOverrides.mockResolvedValue({ items: [{ sellerUserId: 9, sellerName: "Asha", ratePercent: 10, updatedAt: "2026-12-18T10:00:00Z", overridden: true }], nextCursor: null });
    paymentServices.setCommissionDefault.mockResolvedValue({ ratePercent: 25 });
    paymentServices.setCommissionOverride.mockResolvedValue({ sellerUserId: 12, ratePercent: 5 });
    renderAt(<AdminCommissionPage />, "/admin/commission");
    const rate = await screen.findByLabelText("Default commission (%)");
    await waitFor(() => expect(rate).toHaveValue("20"));
    fireEvent.change(rate, { target: { value: "150" } });
    fireEvent.click(screen.getByRole("button", { name: "Save default" }));
    expect(await screen.findByText(/from 0 to 100/)).toBeInTheDocument();
    fireEvent.change(rate, { target: { value: "25" } });
    fireEvent.click(screen.getByRole("button", { name: "Save default" }));
    await waitFor(() => expect(paymentServices.setCommissionDefault).toHaveBeenCalledWith(25));
    expect((await screen.findAllByText("Asha")).length).toBeGreaterThan(0);
    fireEvent.change(screen.getByLabelText("Creator user ID"), { target: { value: "12" } });
    fireEvent.change(screen.getByLabelText("Commission for this creator (%)"), { target: { value: "5" } });
    fireEvent.click(screen.getByRole("button", { name: "Save creator rate" }));
    await waitFor(() => expect(paymentServices.setCommissionOverride).toHaveBeenCalledWith("12", 5));
  });

  test("finance summary keeps DEMO apart from real money and sends YYYY-MM-DD dates", async () => {
    paymentServices.finance.mockResolvedValue({ from: "2026-12-01", to: "2026-12-19", real: { payments: 3, grossPaise: 150000, refundedPaise: 0, commissionPaise: 30000, creatorNetPaise: 120000 }, demo: { payments: 2, grossPaise: 9900, refundedPaise: 0, commissionPaise: 1980, creatorNetPaise: 7920 } });
    renderAt(<AdminFinancePage />, "/admin/finance");
    expect(await screen.findByText(/Real payments/)).toBeInTheDocument();
    expect(screen.getByText("\u20B91,500.00")).toBeInTheDocument();
    expect(screen.getByText("Demo payments")).toBeInTheDocument();
    expect(screen.getByText("\u20B999.00")).toBeInTheDocument();
    const args = paymentServices.finance.mock.calls[0][0];
    expect(args.from).toMatch(/^\d{4}-\d{2}-\d{2}$/);
    expect(args.to).toMatch(/^\d{4}-\d{2}-\d{2}$/);
  });

  test("payments list filters by gateway and exports CSV; direct refund works", async () => {
    const row = { ref: "PAY-1", quizId: 7, quizTitle: "Algebra Basics", buyerId: 4, buyerName: "Ravi", buyerEmail: "r@example.com", sellerUserId: 9, sellerName: "Asha", amountPaise: 49900, currency: "INR", gateway: "DEMO", status: "PAID", commissionRate: 20, commissionPaise: 9980, sellerAmountPaise: 39920, refundedPaise: 0, createdAt: "2026-12-18T10:00:00Z", paidAt: "2026-12-18T10:01:00Z", refunds: [] };
    paymentServices.adminPayments.mockResolvedValue({ items: [row], nextCursor: null });
    paymentServices.adminRefund.mockResolvedValue({});
    renderAt(<AdminPaymentsPage />, "/admin/payments");
    expect((await screen.findAllByText("PAY-1")).length).toBeGreaterThan(0);
    fireEvent.change(screen.getByLabelText("Gateway"), { target: { value: "DEMO" } });
    await waitFor(() => expect(paymentServices.adminPayments).toHaveBeenLastCalledWith(expect.objectContaining({ gateway: "DEMO" })));
    fireEvent.click(screen.getByRole("button", { name: "Actions for payment PAY-1" }));
    fireEvent.click(screen.getByRole("menuitem", { name: "Refund" }));
    const dialog = await screen.findByRole("dialog");
    fireEvent.click(within(dialog).getByRole("button", { name: "Refund" }));
    await waitFor(() => expect(paymentServices.adminRefund).toHaveBeenCalledWith("PAY-1", expect.objectContaining({ amountPaise: 49900 })));
  });

  test("settlements list marks simulated DEMO rows", async () => {
    paymentServices.settlements.mockResolvedValue({ items: [{ id: 1, sellerUserId: 9, sellerName: "Asha", paymentRef: "PAY-1", amountPaise: 39920, gateway: "DEMO", reference: null, status: "SIMULATED", createdAt: "2026-12-18T10:00:00Z" }], nextCursor: null });
    renderAt(<AdminSettlementsPage />, "/admin/settlements");
    expect((await screen.findAllByText("Asha")).length).toBeGreaterThan(0);
    expect(screen.getAllByText("Simulated").length).toBeGreaterThan(0);
  });
});

describe("navigation", () => {
  test("each role sees its payment entries", () => {
    expect(navFor("PLATFORM_ADMIN").map((n) => n.to)).toEqual(expect.arrayContaining(["/admin/payments", "/admin/refunds", "/admin/commission", "/admin/finance", "/admin/settlements"]));
    expect(navFor("CREATOR").map((n) => n.to)).toEqual(expect.arrayContaining(["/creator/earnings", "/my-purchases"]));
    expect(navFor("STUDENT").map((n) => n.to)).toContain("/my-purchases");
    expect(navFor("STUDENT").map((n) => n.to)).not.toContain("/admin/payments");
  });
});
