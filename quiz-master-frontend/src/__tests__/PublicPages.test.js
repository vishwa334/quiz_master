import React from "react";
import { screen, waitFor } from "@testing-library/react";
import axios from "axios";
import { AboutPage, LegalView, TermsPage } from "../pages/public/ContentPages";
import HomePage from "../pages/public/HomePage";
import { clearSiteContentCache } from "../content/useSiteContent";
import { renderAt } from "../testUtils";

jest.mock("axios");

beforeEach(() => {
  localStorage.clear();
  clearSiteContentCache();
  jest.resetAllMocks();
});

test("home page falls back to built-in content when the API fails", async () => {
  axios.get.mockRejectedValue(new Error("down"));
  renderAt(<HomePage />);
  expect(await screen.findByRole("heading", { level: 1, name: /Semester exams, placement practice and class quizzes/ })).toBeInTheDocument();
  expect(screen.getAllByRole("link", { name: "Register your college" }).length).toBeGreaterThan(0);
  expect(screen.getAllByText(/Coming soon/).length).toBeGreaterThan(0);
});

test("sections with visible=false are not rendered", async () => {
  axios.get.mockResolvedValue({ data: { page: "home", sections: { hero: { visible: false, headline: "HIDDEN HERO" }, cta: { visible: true, headline: "Edited call to action", text: "t", buttonLabel: "Go", buttonLink: "/register" } } } });
  renderAt(<HomePage />);
  expect(await screen.findByText("Edited call to action")).toBeInTheDocument();
  expect(screen.queryByText("HIDDEN HERO")).not.toBeInTheDocument();
  expect(screen.queryByText(/Semester exams, placement practice/)).not.toBeInTheDocument();
});

test("published content is used and rendered as plain text, never as HTML", async () => {
  axios.get.mockResolvedValue({ data: { page: "about", sections: { main: { visible: true, title: "About us", intro: "<b>bold?</b>", sections: [] } } } });
  const { container } = renderAt(<AboutPage />);
  expect(await screen.findByText("<b>bold?</b>")).toBeInTheDocument();
  expect(container.querySelector("b")).toBeNull();
});

test("legal pages show the draft notice", async () => {
  axios.get.mockRejectedValue(new Error("down"));
  renderAt(<TermsPage />);
  await waitFor(() => expect(screen.getByRole("note")).toHaveTextContent(/to be reviewed by a lawyer/));
});

test("LegalView renders sections as text", () => {
  renderAt(<LegalView main={{ title: "T", notice: "N", sections: [{ heading: "H", text: "x" }] }} />);
  expect(screen.getByText("H")).toBeInTheDocument();
});
