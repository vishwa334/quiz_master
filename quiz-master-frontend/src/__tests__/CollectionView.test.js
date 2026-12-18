import React from "react";
import { render, screen, fireEvent } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import CollectionView from "../components/ui/CollectionView";
import QuizCard from "../components/ui/QuizCard";
import { plural } from "../lib/plural";

const ITEMS = [{ id: 1, name: "Alpha", city: "Pune" }, { id: 2, name: "Beta", city: "Goa" }];
const COLUMNS = [
  { key: "name", header: "Name" },
  { key: "city", header: "City" },
];
const view = (props = {}) => (
  <MemoryRouter>
    <CollectionView storageKey="test" items={ITEMS} columns={COLUMNS} getKey={(r) => r.id} caption="Test list" {...props} />
  </MemoryRouter>
);

beforeEach(() => localStorage.clear());

test("plural helper", () => {
  expect(plural(1, "minute")).toBe("1 minute");
  expect(plural(3, "minute")).toBe("3 minutes");
  expect(plural(0, "mark")).toBe("0 marks");
  expect(plural(2, "person", "people")).toBe("2 people");
});

test("defaults to table, toggles to grid and remembers the choice", () => {
  const { unmount } = render(view());
  expect(screen.getByRole("table")).toBeInTheDocument();
  expect(screen.getByRole("button", { name: "Table" })).toHaveAttribute("aria-pressed", "true");
  fireEvent.click(screen.getByRole("button", { name: "Grid" }));
  expect(screen.queryByRole("table")).not.toBeInTheDocument();
  expect(screen.getByText("Alpha")).toBeInTheDocument();
  expect(screen.getByText("Pune")).toBeInTheDocument();
  expect(localStorage.getItem("qm.view.test")).toBe("grid");
  unmount();
  render(view());
  expect(screen.queryByRole("table")).not.toBeInTheDocument();
  expect(screen.getByRole("button", { name: "Grid" })).toHaveAttribute("aria-pressed", "true");
});

test("grid default view for student lists, and arrow keys switch views", () => {
  render(view({ defaultView: "grid" }));
  expect(screen.getByRole("button", { name: "Grid" })).toHaveAttribute("aria-pressed", "true");
  fireEvent.keyDown(screen.getByRole("button", { name: "Grid" }), { key: "ArrowRight" });
  expect(screen.getByRole("table")).toBeInTheDocument();
  expect(screen.getByRole("button", { name: "Table" })).toHaveFocus();
});

test("empty state, loading and Load more work in both views", () => {
  const more = jest.fn();
  const { rerender } = render(view({ hasMore: true, onLoadMore: more }));
  fireEvent.click(screen.getByRole("button", { name: "Load more" }));
  fireEvent.click(screen.getByRole("button", { name: "Grid" }));
  fireEvent.click(screen.getByRole("button", { name: "Load more" }));
  expect(more).toHaveBeenCalledTimes(2);
  rerender(view({ items: [], emptyTitle: "No things" }));
  expect(screen.getByText("No things")).toBeInTheDocument();
  rerender(view({ items: [], loading: true }));
  expect(screen.getByRole("status")).toHaveTextContent("Loading...");
});

test("default card shows checkbox and actions columns", () => {
  const cols = [
    { key: "select", header: "Pick", render: (r) => <input type="checkbox" aria-label={`Select ${r.name}`} /> },
    ...COLUMNS,
    { key: "actions", header: "Actions", render: (r) => <button type="button">Act {r.name}</button> },
  ];
  render(view({ columns: cols, defaultView: "grid" }));
  expect(screen.getByLabelText("Select Alpha")).toBeInTheDocument();
  expect(screen.getByText("Act Beta")).toBeInTheDocument();
});

test("QuizCard shows correct plurals, Start link and admin actions", () => {
  const quiz = { quizId: 7, title: "Algebra", description: "Basics", category: { title: "Maths" }, numOfQuestions: 1 };
  const { rerender } = render(<MemoryRouter><QuizCard quiz={quiz} /></MemoryRouter>);
  expect(screen.getByText("1 minute")).toBeInTheDocument();
  expect(screen.getByText("1 question")).toBeInTheDocument();
  expect(screen.getByText("5 marks")).toBeInTheDocument();
  expect(screen.getByRole("link", { name: /Start quiz/ })).toHaveAttribute("href", "/quizManual?quizId=7");
  rerender(<MemoryRouter><QuizCard quiz={{ ...quiz, numOfQuestions: 3 }} /></MemoryRouter>);
  expect(screen.getByText("3 minutes")).toBeInTheDocument();
  expect(screen.getByText("3 questions")).toBeInTheDocument();
  rerender(<MemoryRouter><QuizCard quiz={quiz} actions={[{ key: "u", label: "Update", onClick: () => {} }]} /></MemoryRouter>);
  expect(screen.queryByRole("link", { name: /Start quiz/ })).not.toBeInTheDocument();
  expect(screen.getByRole("button", { name: /Actions for Algebra/ })).toBeInTheDocument();
});
