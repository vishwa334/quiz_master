import React from "react";
import { screen, fireEvent, waitFor, within } from "@testing-library/react";
import axios from "axios";
import WebsiteContentPage from "../pages/admin/website/WebsiteContentPage";
import siteContentServices from "../services/siteContentServices";
import { renderAt, setSession } from "../testUtils";
import { SITE_PAGES } from "../content/siteContentSchema";

jest.mock("axios");
jest.mock("../services/siteContentServices");

const heroView = (over = {}) => ({
  page: "home", section: "hero",
  draft: { visible: true, headline: "Welcome", subheadline: "Sub", image: "", ctas: [{ label: "Join", link: "/register" }, { label: "Explore", link: "/explore" }] },
  published: null, publishedVersion: 1, hasUnpublishedChanges: false, updatedAt: "2026-12-10T08:00:00Z", updatedBy: "admin", publishedAt: "2026-12-09T08:00:00Z", publishedBy: "admin",
  ...over,
});
const pageView = (hero) => ({ page: "home", sections: [hero, ...["audiences", "how_it_works", "features", "cta", "footer"].map((s) => ({ page: "home", section: s, draft: { visible: true }, publishedVersion: 1, hasUnpublishedChanges: false }))] });

beforeEach(() => {
  localStorage.clear();
  jest.resetAllMocks();
  axios.get.mockRejectedValue(new Error("down"));
  setSession({ roles: ["ADMIN", "USER"] });
});

const openHero = async (hero = heroView()) => {
  siteContentServices.getPage.mockResolvedValue(pageView(hero));
  renderAt(<WebsiteContentPage />, "/admin/website");
  fireEvent.click(await screen.findByRole("button", { name: "Edit Hero banner" }));
  await screen.findByLabelText("Headline");
};

test("lists the sections with the unpublished-changes badge and published version", async () => {
  siteContentServices.getPage.mockResolvedValue(pageView(heroView({ hasUnpublishedChanges: true, publishedVersion: 3 })));
  renderAt(<WebsiteContentPage />, "/admin/website");
  expect(await screen.findByText("Unpublished changes")).toBeInTheDocument();
  expect(screen.getByText(/Published version 3/)).toBeInTheDocument();
  expect(screen.getByText(/Updated 2026-12-10 by admin/)).toBeInTheDocument();
});

test("every page of the schema offers at least one section", () => {
  SITE_PAGES.forEach((p) => expect(p.sections.length).toBeGreaterThan(0));
});

test("builds the form from the schema: text, longtext, image, list items with add / remove / reorder", async () => {
  await openHero();
  expect(screen.getByLabelText("Headline")).toHaveValue("Welcome");
  expect(screen.getByLabelText("Sub-headline")).toHaveValue("Sub");
  expect(screen.getByRole("button", { name: /Choose Image/ })).toBeInTheDocument();
  expect(screen.getByRole("group", { name: "Button 1" })).toBeInTheDocument();
  expect(screen.getByRole("group", { name: "Button 2" })).toBeInTheDocument();
  expect(screen.getByLabelText("Show this section on the website")).toBeChecked();

  fireEvent.click(screen.getByRole("button", { name: "Move Button 1 down" }));
  const first = within(screen.getByRole("group", { name: "Button 1" }));
  expect(first.getByLabelText("Button label")).toHaveValue("Explore");

  fireEvent.click(screen.getByRole("button", { name: "Remove Button 2" }));
  expect(screen.queryByRole("group", { name: "Button 2" })).not.toBeInTheDocument();

  fireEvent.click(screen.getByRole("button", { name: "Add button" }));
  expect(screen.getByRole("group", { name: "Button 2" })).toBeInTheDocument();
});

test("Publish is disabled when there are no unpublished changes", async () => {
  await openHero();
  expect(screen.getByRole("button", { name: "Publish" })).toBeDisabled();
});

test("Publish is enabled with unpublished changes, and disabled again while the form has unsaved edits", async () => {
  await openHero(heroView({ hasUnpublishedChanges: true }));
  expect(screen.getByRole("button", { name: "Publish" })).toBeEnabled();
  fireEvent.change(screen.getByLabelText("Headline"), { target: { value: "New headline" } });
  expect(screen.getByRole("button", { name: "Publish" })).toBeDisabled();
});

test("shows the server's field errors next to the fields", async () => {
  await openHero();
  siteContentServices.saveDraft.mockRejectedValue({ api: { message: "Invalid", status: 400, fields: { headline: "Must be at most 120 characters", "ctas[0].link": "Must be a relative path starting with / or an https:// link" } } });
  fireEvent.change(screen.getByLabelText("Headline"), { target: { value: "x" } });
  fireEvent.click(screen.getByRole("button", { name: "Save draft" }));
  expect(await screen.findByText("Must be at most 120 characters")).toBeInTheDocument();
  const group = within(screen.getByRole("group", { name: "Button 1" }));
  expect(group.getByText(/Must be a relative path/)).toBeInTheDocument();
});

test("Save draft sends only schema fields and clears the unsaved state", async () => {
  await openHero();
  siteContentServices.saveDraft.mockResolvedValue(heroView({ hasUnpublishedChanges: true }));
  fireEvent.change(screen.getByLabelText("Headline"), { target: { value: "New headline" } });
  fireEvent.click(screen.getByRole("button", { name: "Save draft" }));
  await waitFor(() => expect(siteContentServices.saveDraft).toHaveBeenCalled());
  const [page, section, body] = siteContentServices.saveDraft.mock.calls[0];
  expect([page, section]).toEqual(["home", "hero"]);
  expect(Object.keys(body).sort()).toEqual(["ctas", "headline", "image", "subheadline", "visible"]);
  expect(body.headline).toBe("New headline");
  await waitFor(() => expect(screen.queryByText("Not saved")).not.toBeInTheDocument());
});

test("Preview renders the page with the draft under a PREVIEW label", async () => {
  await openHero();
  fireEvent.change(screen.getByLabelText("Headline"), { target: { value: "Draft headline for preview" } });
  fireEvent.click(screen.getByRole("button", { name: "Preview" }));
  expect(await screen.findByText(/PREVIEW - this is how the page will look/)).toBeInTheDocument();
  const preview = screen.getByTestId("site-preview");
  expect(await within(preview).findByRole("heading", { name: "Draft headline for preview" })).toBeInTheDocument();
});
