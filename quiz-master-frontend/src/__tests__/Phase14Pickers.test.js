import React from "react";
import { act, fireEvent, screen, waitFor } from "@testing-library/react";
import { Route, Routes, useLocation } from "react-router-dom";
import AsyncPicker from "../components/ui/AsyncPicker";
import { ReportPage } from "../pages/reports/ReportsPage";
import analyticsServices from "../services/analyticsServices";
import orgServices from "../services/orgServices";
import { saveBlob } from "../lib/download";
import { filtersFromQuery } from "../lib/reportRules";
import { renderAt, setSession, membership } from "../testUtils";

jest.mock("axios");
jest.mock("../services/analyticsServices");
jest.mock("../services/orgServices");
jest.mock("../services/quizManageServices");
jest.mock("../lib/download");

const Where = () => <p data-testid="where">{useLocation().pathname + useLocation().search}</p>;
const wait = (ms) => act(async () => { await new Promise((r) => setTimeout(r, ms)); });
const entry = (o = {}) => ({
  key: "results", title: "Results", description: "d", filters: ["from", "to", "organisationId", "departmentId", "teacherId", "quizId", "studentId"], statuses: [],
  columns: [{ key: "student", label: "Student", type: "TEXT" }], ...o,
});
const page = () => ({ key: "results", title: "Results", columns: entry().columns, rows: [["Asha Rao"]], nextCursor: null });
const lookupPage = (items, nextCursor = null) => ({ items, nextCursor });

beforeEach(() => {
  localStorage.clear();
  jest.resetAllMocks();
  orgServices.listDepartments.mockResolvedValue({ items: [], nextCursor: null });
  analyticsServices.getReport.mockResolvedValue(page());
  analyticsServices.lookup.mockResolvedValue(lookupPage([]));
});

describe("AsyncPicker", () => {
  const setup = (props = {}) => {
    const onChange = jest.fn();
    const fetchPage = jest.fn().mockResolvedValue(lookupPage([{ id: 1, label: "Asha Rao", detail: "asha@example.com" }, { id: 2, label: "Ravi K", detail: "ravi@example.com" }], 9));
    renderAt(<AsyncPicker label="Student" value={null} onChange={onChange} fetchPage={fetchPage} {...props} />);
    return { onChange, fetchPage };
  };

  test("shows label and detail, picks with the mouse", async () => {
    const { onChange } = setup();
    fireEvent.focus(screen.getByRole("combobox", { name: "Student" }));
    expect(await screen.findByText("asha@example.com")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("option", { name: /Ravi K/ }));
    expect(onChange).toHaveBeenCalledWith({ id: 2, label: "Ravi K" });
  });

  test("keyboard: arrows move, Enter picks, Escape closes", async () => {
    const { onChange } = setup();
    const box = screen.getByRole("combobox", { name: "Student" });
    fireEvent.focus(box);
    await screen.findByText("Ravi K");
    fireEvent.keyDown(box, { key: "ArrowDown" });
    fireEvent.keyDown(box, { key: "ArrowDown" });
    expect(box).toHaveAttribute("aria-activedescendant", screen.getAllByRole("option")[1].id);
    fireEvent.keyDown(box, { key: "Enter" });
    expect(onChange).toHaveBeenCalledWith({ id: 2, label: "Ravi K" });
    fireEvent.focus(box);
    fireEvent.keyDown(box, { key: "Escape" });
    expect(screen.queryByRole("listbox")).not.toBeInTheDocument();
  });

  test("with minChars 2 nothing is requested for one letter; two letters search after the pause", async () => {
    const { fetchPage } = setup({ minChars: 2 });
    const box = screen.getByRole("combobox", { name: "Student" });
    fireEvent.focus(box);
    fireEvent.change(box, { target: { value: "a" } });
    expect(await screen.findByText("Type at least 2 letters to search.")).toBeInTheDocument();
    await wait(450);
    expect(fetchPage).not.toHaveBeenCalled();
    fireEvent.change(box, { target: { value: "as" } });
    await waitFor(() => expect(fetchPage).toHaveBeenCalledWith({ q: "as", cursor: null, limit: 20 }));
    expect(fetchPage).toHaveBeenCalledTimes(1);
  });

  test("Load more follows the cursor and appends", async () => {
    const { fetchPage } = setup();
    fetchPage.mockResolvedValueOnce(lookupPage([{ id: 1, label: "Asha Rao" }], 9)).mockResolvedValueOnce(lookupPage([{ id: 3, label: "Zoya" }], null));
    fireEvent.focus(screen.getByRole("combobox", { name: "Student" }));
    fireEvent.click(await screen.findByRole("button", { name: "Load more" }));
    expect(await screen.findByText("Zoya")).toBeInTheDocument();
    expect(fetchPage).toHaveBeenLastCalledWith({ q: "", cursor: 9, limit: 20 });
    expect(screen.getByText("Asha Rao")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Load more" })).not.toBeInTheDocument();
  });

  test("a chosen value is shown and can be cleared", () => {
    const onChange = jest.fn();
    renderAt(<AsyncPicker label="Quiz" value={{ id: 7, label: "Maths" }} onChange={onChange} fetchPage={jest.fn().mockResolvedValue(lookupPage([]))} />);
    expect(screen.getByRole("combobox", { name: "Quiz" })).toHaveValue("Maths");
    fireEvent.click(screen.getByRole("button", { name: "Clear Quiz" }));
    expect(onChange).toHaveBeenCalledWith(null);
  });
});

describe("report filters in the address", () => {
  const renderReport = (path, role = "COLLEGE_ADMIN") => {
    if (role === "PLATFORM_ADMIN") setSession({ roles: ["ADMIN", "USER"] });
    else setSession({ roles: ["USER"], memberships: [membership(1, "Alpha", role)], activeOrganisationId: 1 });
    return renderAt(<><Routes><Route path="/reports/:key" element={<ReportPage />} /></Routes><Where /></>, path);
  };

  test("filtersFromQuery keeps only known names and their labels", () => {
    const { values, labels } = filtersFromQuery(new URLSearchParams("quizId=7&l.quizId=Maths&evil=1&from=2026-12-01"));
    expect(values).toEqual({ from: "2026-12-01", quizId: "7" });
    expect(labels).toEqual({ quizId: "Maths" });
  });

  test("reload restores filters and picked names from the address; the report call and the export use them", async () => {
    analyticsServices.listReports.mockResolvedValue([entry()]);
    const blob = new Blob(["x"]);
    analyticsServices.exportReport.mockResolvedValue({ status: 200, blob, fileName: "r.csv" });
    renderReport("/reports/results?from=2026-12-01&quizId=7&l.quizId=Maths%20Test");
    expect(await screen.findByRole("combobox", { name: "Quiz" })).toHaveValue("Maths Test");
    expect(screen.getByLabelText("From date")).toHaveValue("2026-12-01");
    await waitFor(() => expect(analyticsServices.getReport).toHaveBeenLastCalledWith("results", expect.objectContaining({ from: "2026-12-01", quizId: "7" })));
    expect(analyticsServices.getReport.mock.calls.every(([, p]) => !("l.quizId" in p))).toBe(true);
    fireEvent.click(screen.getByRole("button", { name: "Export report" }));
    fireEvent.click(screen.getByRole("menuitem", { name: "Export as CSV" }));
    await waitFor(() => expect(saveBlob).toHaveBeenCalled());
    expect(analyticsServices.exportReport).toHaveBeenCalledWith("results", "csv", { from: "2026-12-01", quizId: "7" });
  });

  test("picking a quiz writes id and name to the address", async () => {
    analyticsServices.listReports.mockResolvedValue([entry()]);
    analyticsServices.lookup.mockResolvedValue(lookupPage([{ id: 7, label: "Maths Test", detail: "Published" }]));
    renderReport("/reports/results");
    const box = await screen.findByRole("combobox", { name: "Quiz" });
    fireEvent.focus(box);
    fireEvent.click(await screen.findByRole("option", { name: /Maths Test/ }));
    await waitFor(() => expect(screen.getByTestId("where")).toHaveTextContent("quizId=7"));
    expect(screen.getByTestId("where")).toHaveTextContent("l.quizId=Maths+Test");
    expect(analyticsServices.lookup).toHaveBeenCalledWith("quizzes", expect.objectContaining({ cursor: null }));
  });

  test("a chosen college narrows the other pickers and clears the old picks", async () => {
    analyticsServices.listReports.mockResolvedValue([entry()]);
    analyticsServices.lookup.mockImplementation((kind) => Promise.resolve(kind === "organisations" ? lookupPage([{ id: 5, label: "Beta College" }]) : lookupPage([])));
    renderReport("/reports/results?quizId=7&l.quizId=Maths", "PLATFORM_ADMIN");
    fireEvent.focus(await screen.findByRole("combobox", { name: "College" }));
    fireEvent.click(await screen.findByRole("option", { name: /Beta College/ }));
    await waitFor(() => expect(screen.getByTestId("where")).toHaveTextContent("organisationId=5"));
    expect(screen.getByTestId("where")).not.toHaveTextContent("quizId");
    fireEvent.focus(screen.getByRole("combobox", { name: "Quiz" }));
    await waitFor(() => expect(analyticsServices.lookup).toHaveBeenCalledWith("quizzes", expect.objectContaining({ organisationId: "5" })));
  });

  test("people pickers do not call the server before two letters", async () => {
    analyticsServices.listReports.mockResolvedValue([entry()]);
    renderReport("/reports/results");
    const box = await screen.findByRole("combobox", { name: "Teacher" });
    fireEvent.focus(box);
    fireEvent.change(box, { target: { value: "r" } });
    await wait(450);
    expect(analyticsServices.lookup.mock.calls.some(([kind]) => kind === "teachers")).toBe(false);
  });

  test("a student has no teacher or department picker", async () => {
    analyticsServices.listReports.mockResolvedValue([entry()]);
    renderReport("/reports/results", "STUDENT");
    await screen.findByRole("combobox", { name: "Quiz" });
    expect(screen.queryByRole("combobox", { name: "Teacher" })).not.toBeInTheDocument();
    expect(screen.queryByRole("combobox", { name: "Department" })).not.toBeInTheDocument();
  });
});
