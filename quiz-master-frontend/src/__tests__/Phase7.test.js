import React from "react";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import axios from "axios";
import { MemoryRouter, Route, Routes, useLocation } from "react-router-dom";
import { Provider } from "react-redux";
import store from "../store";
import { renderAt, setSession } from "../testUtils";
import { clearSiteContentCache } from "../content/useSiteContent";
import publicQuizServices from "../services/publicQuizServices";
import creatorServices from "../services/creatorServices";
import QuizLandingPage from "../pages/public/QuizLandingPage";
import ExplorePage from "../pages/public/ExplorePage";
import HomeQuizRows from "../components/quiz/HomeQuizRows";
import PublicCreatorPage from "../pages/creator/PublicCreatorPage";
import PublicLinkField from "../components/quiz/builder/PublicLinkField";
import AdminFeaturedQuizzesPage from "../pages/admin/AdminFeaturedQuizzesPage";
import LoginPage from "../pages/LoginPage";
import { safeReturnTo } from "../lib/returnTo";

jest.mock("axios");
jest.mock("../services/publicQuizServices");
jest.mock("../services/creatorServices");
jest.mock("../services/quizzesServices", () => ({ __esModule: true, default: { fetchQuizzes: jest.fn().mockResolvedValue([]) } }));

const quiz = (o = {}) => ({
  id: 7, slug: "abc", title: "Algebra Basics", description: "Warm up", instructions: "Be quick", owner: { type: "INDIVIDUAL", name: "Asha Rao", slug: "asha" },
  categoryId: 3, categoryTitle: "Maths", difficulty: "EASY", questionCount: 10, durationMinutes: 30, totalMarks: 20, passMarks: 8, negativeMarking: false,
  pricePaise: 0, currency: "INR", free: true, maxAttempts: 2, window: { startsAt: null, endsAt: null, state: "OPEN" }, requiresExamEngine: false, ...o,
});
const card = (id, o = {}) => ({ id, slug: `q-${id}`, title: `Quiz ${id}`, summary: "s", categoryId: 3, categoryTitle: "Maths", difficulty: "EASY", questionCount: 5, durationMinutes: 10, totalMarks: 10, pricePaise: 0, currency: "INR", free: true, owner: { name: "Asha" }, ...o });
const apiError = (status, code, message, extra = {}) => Object.assign(new Error(message), { api: { status, code, message, fields: {}, data: {}, ...extra } });

const Landing = ({ path }) => (
  <Provider store={store}>
    <MemoryRouter initialEntries={[path]}>
      <Routes>
        <Route path="/quiz/:slug" element={<QuizLandingPage />} />
        <Route path="*" element={<p>elsewhere</p>} />
      </Routes>
    </MemoryRouter>
  </Provider>
);

beforeEach(() => {
  localStorage.clear();
  clearSiteContentCache();
  jest.resetAllMocks();
  axios.get.mockRejectedValue(new Error("down"));
  publicQuizServices.listQuizzes.mockResolvedValue({ items: [], nextCursor: null });
});

describe("quiz landing page", () => {
  test("logged out: Log in to start goes to login with returnTo", async () => {
    publicQuizServices.getQuiz.mockResolvedValue(quiz());
    render(<Landing path="/quiz/abc" />);
    const start = await screen.findByTestId("start-button");
    expect(start).toHaveTextContent("Log in to start");
    expect(start).toHaveAttribute("href", "/login?returnTo=%2Fquiz%2Fabc");
    expect(screen.getByRole("link", { name: "Asha Rao" })).toHaveAttribute("href", "/creator/asha");
    expect(screen.getByRole("link", { name: /Create a free account/ })).toHaveAttribute("href", "/register?returnTo=%2Fquiz%2Fabc");
    await waitFor(() => expect(document.title).toBe("Algebra Basics | Quiz Master"));
  });

  test("logged in and allowed: Start quiz opens the instructions page", async () => {
    setSession();
    publicQuizServices.getQuiz.mockResolvedValue(quiz());
    publicQuizServices.myStatus.mockResolvedValue({ attemptsUsed: 1, maxAttempts: 2, canStart: true, blockedReason: null });
    render(<Landing path="/quiz/abc" />);
    await waitFor(() => expect(screen.getByTestId("start-button")).toHaveTextContent("Start quiz"));
    expect(screen.getByTestId("start-button")).toHaveAttribute("href", "/quizManual?quizId=7&minutes=30");
    expect(screen.getByText(/1 attempt used of 2/)).toBeInTheDocument();
  });

  test.each([
    [{ canStart: false, blockedReason: "ATTEMPTS" }, {}, "Attempts used up"],
    [{ canStart: false, blockedReason: "REQUIRES_EXAM_ENGINE" }, {}, "Opens with the new exam engine"],
    [{ canStart: false, blockedReason: "WINDOW", windowState: "UPCOMING" }, { window: { startsAt: "2030-05-06T10:30:00", endsAt: null, state: "UPCOMING" } }, "Opens on 2030-05-06 10:30"],
  ])("logged in, blocked %#: disabled button says the reason", async (status, over, label) => {
    setSession();
    publicQuizServices.getQuiz.mockResolvedValue(quiz(over));
    publicQuizServices.myStatus.mockResolvedValue({ attemptsUsed: 2, ...status });
    render(<Landing path="/quiz/abc" />);
    await waitFor(() => expect(screen.getByTestId("start-button")).toHaveTextContent(label));
    expect(screen.getByTestId("start-button")).toBeDisabled();
  });

  test("logged in, payment required: the Buy button replaces the disabled button", async () => {
    setSession();
    publicQuizServices.getQuiz.mockResolvedValue(quiz({ free: false, pricePaise: 49900 }));
    publicQuizServices.myStatus.mockResolvedValue({ attemptsUsed: 0, canStart: false, blockedReason: "PAYMENT_REQUIRED" });
    render(<Landing path="/quiz/abc" />);
    await waitFor(() => expect(screen.getByTestId("start-button")).toHaveTextContent("Buy now"));
    expect(screen.getByTestId("start-button")).toBeEnabled();
  });

  test("logged out paid quiz shows the price and Log in to buy", async () => {
    publicQuizServices.getQuiz.mockResolvedValue(quiz({ free: false, pricePaise: 49900 }));
    render(<Landing path="/quiz/abc" />);
    expect(await screen.findByTestId("start-button")).toHaveTextContent("Log in to buy");
    expect(screen.getAllByText("\u20B9499").length).toBeGreaterThan(0);
  });

  test("an old link replaces the address with the new slug", async () => {
    publicQuizServices.getQuiz.mockImplementation(async (slug) => (slug === "old" ? { redirectTo: "abc" } : quiz()));
    render(<Landing path="/quiz/old" />);
    await screen.findByRole("heading", { name: "Algebra Basics" });
    expect(publicQuizServices.getQuiz).toHaveBeenCalledWith("old");
    expect(publicQuizServices.getQuiz).toHaveBeenCalledWith("abc");
  });

  test("unknown quiz shows a friendly not found page", async () => {
    publicQuizServices.getQuiz.mockRejectedValue(apiError(404, "NOT_FOUND", "nope"));
    render(<Landing path="/quiz/nothing" />);
    expect(await screen.findByRole("heading", { name: "Quiz not found" })).toBeInTheDocument();
    expect(screen.getAllByRole("link", { name: "Explore quizzes" }).length).toBeGreaterThan(0);
  });

  test("share: copy link writes the full address; related quizzes show 4 at most, without itself", async () => {
    const writeText = jest.fn().mockResolvedValue();
    Object.assign(navigator, { clipboard: { writeText } });
    publicQuizServices.getQuiz.mockResolvedValue(quiz());
    publicQuizServices.listQuizzes.mockResolvedValue({ items: [card(1, { slug: "abc" }), card(2), card(3), card(4), card(5)], nextCursor: null });
    render(<Landing path="/quiz/abc" />);
    const share = await screen.findByRole("group", { name: "Share this quiz" });
    await userEvent.click(within(share).getByRole("button", { name: "Copy link" }));
    expect(writeText).toHaveBeenCalledWith(`${window.location.origin}/quiz/abc`);
    expect(within(share).getByRole("link", { name: "WhatsApp" }).getAttribute("href")).toContain("https://wa.me/?text=");
    const related = await screen.findByRole("heading", { name: /More quizzes in Maths/ });
    expect(within(related.closest("section")).getAllByRole("article")).toHaveLength(4);
  });
});

describe("explore", () => {
  test("filters go to the server and Load more sends the string cursor back unchanged", async () => {
    publicQuizServices.listQuizzes
      .mockResolvedValueOnce({ items: [card(1), card(2)], nextCursor: "opaque.cursor==" })
      .mockResolvedValue({ items: [card(3)], nextCursor: null });
    renderAt(<ExplorePage />, "/explore");
    expect(await screen.findByText("Quiz 1")).toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "Load more" }));
    await screen.findByText("Quiz 3");
    expect(publicQuizServices.listQuizzes).toHaveBeenLastCalledWith(expect.objectContaining({ cursor: "opaque.cursor==" }));
    expect(screen.queryByRole("button", { name: "Load more" })).not.toBeInTheDocument();

    await userEvent.selectOptions(screen.getByLabelText("Difficulty"), "HARD");
    await waitFor(() => expect(publicQuizServices.listQuizzes).toHaveBeenLastCalledWith(expect.objectContaining({ difficulty: "HARD", cursor: null })));
    await userEvent.selectOptions(screen.getByLabelText("Price"), "free");
    await waitFor(() => expect(publicQuizServices.listQuizzes).toHaveBeenLastCalledWith(expect.objectContaining({ free: true })));
    await userEvent.selectOptions(screen.getByLabelText("Sort by"), "popular");
    await waitFor(() => expect(publicQuizServices.listQuizzes).toHaveBeenLastCalledWith(expect.objectContaining({ sort: "popular" })));
    fireEvent.change(screen.getByLabelText("Search"), { target: { value: "algebra" } });
    await waitFor(() => expect(publicQuizServices.listQuizzes).toHaveBeenLastCalledWith(expect.objectContaining({ q: "algebra" })), { timeout: 2000 });
    expect(screen.getByRole("group", { name: "View" })).toBeInTheDocument();
  });
});

describe("home rows", () => {
  test("a row with no quizzes is hidden", async () => {
    publicQuizServices.home.mockResolvedValue({ featured: [], popular: [card(1)], latest: [card(2)] });
    renderAt(<HomeQuizRows />);
    expect(await screen.findByRole("heading", { name: "Popular quizzes" })).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "Latest quizzes" })).toBeInTheDocument();
    expect(screen.queryByRole("heading", { name: "Featured quizzes" })).not.toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Quiz 1" })).toHaveAttribute("href", "/quiz/q-1");
  });
  test("nothing at all when every row is empty", async () => {
    publicQuizServices.home.mockResolvedValue({ featured: [], popular: [], latest: [] });
    const { container } = renderAt(<HomeQuizRows />);
    await waitFor(() => expect(publicQuizServices.home).toHaveBeenCalled());
    expect(container).toBeEmptyDOMElement();
  });
});

test("creator page lists the creator's public quizzes", async () => {
  creatorServices.getPublic.mockResolvedValue({ slug: "asha", displayName: "Asha Rao", bio: "Hi", memberSince: "2026-01-01", subjects: [], links: {} });
  publicQuizServices.listQuizzes.mockResolvedValue({ items: [card(1)], nextCursor: null });
  render(
    <Provider store={store}><MemoryRouter initialEntries={["/creator/asha"]}><Routes><Route path="/creator/:slug" element={<PublicCreatorPage />} /></Routes></MemoryRouter></Provider>
  );
  expect(await screen.findByRole("heading", { name: "Quizzes by Asha Rao" })).toBeInTheDocument();
  expect(await screen.findByText("Quiz 1")).toBeInTheDocument();
  expect(publicQuizServices.listQuizzes).toHaveBeenCalledWith(expect.objectContaining({ ownerSlug: "asha" }));
});

describe("builder public link", () => {
  const view = (o = {}) => ({ id: 9, visibility: "PUBLIC", publicSlug: "my-quiz", canChangePublicSlug: true, nextPublicSlugChangeAt: null, ...o });

  test("checks availability while typing and saves", async () => {
    publicQuizServices.slugAvailable.mockResolvedValue({ available: true });
    publicQuizServices.changeSlug.mockResolvedValue(view({ publicSlug: "fresh" }));
    const onSaved = jest.fn();
    render(<PublicLinkField quiz={view()} savedPublic onSaved={onSaved} />);
    fireEvent.change(screen.getByLabelText(/Link name/), { target: { value: "Fresh" } });
    expect(await screen.findByText("This link is available.")).toBeInTheDocument();
    expect(publicQuizServices.slugAvailable).toHaveBeenCalledWith("fresh", 9);
    await userEvent.click(screen.getByRole("button", { name: "Save link" }));
    await waitFor(() => expect(onSaved).toHaveBeenCalled());
    expect(publicQuizServices.changeSlug).toHaveBeenCalledWith(9, "fresh");
  });

  test("a taken link cannot be saved; the 30-day rule message shows the date", async () => {
    publicQuizServices.slugAvailable.mockResolvedValueOnce({ available: false, reason: "TAKEN", message: "Already taken" });
    render(<PublicLinkField quiz={view()} savedPublic onSaved={jest.fn()} />);
    fireEvent.change(screen.getByLabelText(/Link name/), { target: { value: "taken" } });
    expect(await screen.findByText("Already taken")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Save link" })).toBeDisabled();

    publicQuizServices.slugAvailable.mockResolvedValue({ available: true });
    publicQuizServices.changeSlug.mockRejectedValue(apiError(409, "SLUG_CHANGE_TOO_SOON", "too soon", { data: { nextChangeAt: "2027-02-01" } }));
    fireEvent.change(screen.getByLabelText(/Link name/), { target: { value: "other" } });
    await screen.findByText("This link is available.");
    await userEvent.click(screen.getByRole("button", { name: "Save link" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("You can change it again on 2027-02-01");
  });

  test("QUIZ_NOT_PUBLIC error is explained", async () => {
    publicQuizServices.slugAvailable.mockResolvedValue({ available: true });
    publicQuizServices.changeSlug.mockRejectedValue(apiError(409, "QUIZ_NOT_PUBLIC", "x"));
    render(<PublicLinkField quiz={view()} savedPublic onSaved={jest.fn()} />);
    fireEvent.change(screen.getByLabelText(/Link name/), { target: { value: "other" } });
    await screen.findByText("This link is available.");
    await userEvent.click(screen.getByRole("button", { name: "Save link" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("Save the quiz as Public first");
  });
});

test("featured quizzes: reorder, unpin, pin from candidates and save", async () => {
  setSession({ roles: ["ADMIN"] });
  const fq = (id, o = {}) => ({ id, title: `Quiz ${id}`, publicSlug: `q-${id}`, categoryTitle: "Maths", ownerName: "Asha", publishedAt: "2026-12-01T00:00:00Z", featuredRank: id, ...o });
  publicQuizServices.featured.mockResolvedValue({ items: [fq(1), fq(2)], max: 12 });
  publicQuizServices.featuredCandidates.mockResolvedValue({ items: [fq(3, { featuredRank: null })], nextCursor: null });
  publicQuizServices.saveFeatured.mockImplementation(async (ids) => ({ items: ids.map((id) => fq(id)), max: 12 }));
  renderAt(<AdminFeaturedQuizzesPage />);
  await screen.findByRole("button", { name: "Pin Quiz 3" });
  await userEvent.click(screen.getByRole("button", { name: "Move Quiz 1 down" }));
  await userEvent.click(screen.getByRole("button", { name: "Pin Quiz 3" }));
  await userEvent.click(screen.getByRole("button", { name: "Unpin Quiz 2" }));
  await userEvent.click(screen.getByRole("button", { name: "Save order" }));
  await waitFor(() => expect(publicQuizServices.saveFeatured).toHaveBeenCalledWith([1, 3]));
});

test("returnTo only accepts same-site relative paths", () => {
  expect(safeReturnTo("/quiz/abc")).toBe("/quiz/abc");
  expect(safeReturnTo("/quiz/abc?x=1")).toBe("/quiz/abc?x=1");
  ["//evil.com", "https://evil.com", "http://evil.com/x", "/\\evil.com", "javascript:alert(1)", "quiz/abc", "", null, undefined, "/a\nb"].forEach((bad) => expect(safeReturnTo(bad)).toBeNull());
});

describe("login honours returnTo", () => {
  const Where = () => <p data-testid="where">{useLocation().pathname}</p>;
  const open = (search) => {
    setSession();
    render(
      <Provider store={store}>
        <MemoryRouter initialEntries={[`/login${search}`]}>
          <Routes><Route path="/login" element={<LoginPage />} /><Route path="*" element={<Where />} /></Routes>
        </MemoryRouter>
      </Provider>
    );
  };
  test("a safe path is followed", async () => {
    open("?returnTo=%2Fquiz%2Fabc");
    expect(await screen.findByTestId("where")).toHaveTextContent("/quiz/abc");
  });
  test("an absolute or protocol-relative address is ignored", async () => {
    open("?returnTo=%2F%2Fevil.com");
    expect(await screen.findByTestId("where")).not.toHaveTextContent("evil");
  });
});

test("legacy /quiz sends a signed-in person to the quiz list", async () => {
  setSession();
  window.history.pushState({}, "", "/quiz");
  const App = require("../App").default;
  render(<Provider store={store}><App /></Provider>);
  await waitFor(() => expect(window.location.pathname).toBe("/quizzes"));
  window.history.pushState({}, "", "/");
});
