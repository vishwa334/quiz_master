import React from "react";
import { screen, within } from "@testing-library/react";
import axios from "axios";
import HomePage, { HomeView } from "../pages/public/HomePage";
import { BecomeCreatorView } from "../pages/public/ContentPages";
import { defaultSections, clearSiteContentCache } from "../content/useSiteContent";
import { ILLUSTRATIONS } from "../assets/illustrations";
import { renderAt } from "../testUtils";

jest.mock("axios");

beforeEach(() => {
  localStorage.clear();
  clearSiteContentCache();
  jest.resetAllMocks();
});

const defaults = () => JSON.parse(JSON.stringify(defaultSections("home")));

test("default illustrations are shown when no image is set, and they are decorative", async () => {
  axios.get.mockRejectedValue(new Error("down"));
  const { container } = renderAt(<HomePage />);
  await screen.findByRole("heading", { level: 1 });
  const imgs = Array.from(container.querySelectorAll("img"));
  expect(imgs.length).toBeGreaterThanOrEqual(1 + 4 + 6 + 3 + 6);
  imgs.forEach((img) => expect(img).toHaveAttribute("alt", ""));
  expect(imgs.some((i) => i.getAttribute("src") === ILLUSTRATIONS.hero)).toBe(true);
  expect(imgs.some((i) => i.getAttribute("src") === ILLUSTRATIONS.subjects[0])).toBe(true);
  expect(container.querySelector('img[src*="/api/public/media/"]')).toBeNull();
});

test("an uploaded image replaces the default illustration, an empty one restores it", () => {
  const s = defaults();
  s.hero.image = "abc-123.png";
  s.subjects.items[0].image = "subj one.png";
  const first = renderAt(<HomeView sections={s} />);
  const { container } = first;
  expect(container.querySelector('img[src="/api/public/media/abc-123.png"]')).not.toBeNull();
  expect(container.querySelector('img[src="/api/public/media/subj%20one.png"]')).not.toBeNull();
  expect(container.querySelector(`img[src="${ILLUSTRATIONS.hero}"]`)).toBeNull();
  first.unmount();
  s.hero.image = "";
  const second = renderAt(<HomeView sections={s} />);
  expect(second.container.querySelector(`img[src="${ILLUSTRATIONS.hero}"]`)).not.toBeNull();
});

test("subjects and FAQ render from the content", () => {
  renderAt(<HomeView sections={defaults()} />);
  expect(screen.getByRole("heading", { name: /Subjects and topics/ })).toBeInTheDocument();
  ["Mathematics", "Physics", "Computer Science", "English", "General Knowledge", "Aptitude"].forEach((t) =>
    expect(screen.getByRole("heading", { level: 3, name: t })).toBeInTheDocument());
  expect(screen.getByRole("heading", { name: "Frequently asked questions" })).toBeInTheDocument();
  expect(screen.getByText("What does it cost?")).toBeInTheDocument();
  expect(screen.getAllByText(/Coming soon/).length).toBeGreaterThanOrEqual(2);
});

test("subjects and FAQ are hidden when visible=false", () => {
  const s = defaults();
  s.subjects.visible = false;
  s.faq.visible = false;
  renderAt(<HomeView sections={s} />);
  expect(screen.queryByRole("heading", { name: /Subjects and topics/ })).not.toBeInTheDocument();
  expect(screen.queryByText("What does it cost?")).not.toBeInTheDocument();
});

test("a published page without the new sections still shows the built-in subjects and FAQ", async () => {
  axios.get.mockResolvedValue({ data: { page: "home", sections: { cta: { visible: true, headline: "Edited", text: "t", buttonLabel: "Go", buttonLink: "/register" } } } });
  renderAt(<HomePage />);
  expect(await screen.findByText("Edited")).toBeInTheDocument();
  expect(screen.getByText("What does it cost?")).toBeInTheDocument();
});

test("become-a-creator page uses its bundled illustration, or the uploaded one", () => {
  const main = { title: "T", intro: "i", benefits: [], image: "" };
  const first = renderAt(<BecomeCreatorView main={main} />);
  expect(first.container.querySelector(`img[src="${ILLUSTRATIONS.becomeCreator}"]`)).not.toBeNull();
  first.unmount();
  const second = renderAt(<BecomeCreatorView main={{ ...main, image: "x.png" }} />);
  expect(second.container.querySelector('img[src="/api/public/media/x.png"]')).not.toBeNull();
});
