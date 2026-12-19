import React from "react";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import QuestionEditor from "../components/question/QuestionEditor";
import { changeType, defaultsForType, emptyQuestion, toQuestionRequest, validateQuestion } from "../lib/questionRules";

const setup = (props = {}) => {
  const onSubmit = jest.fn().mockResolvedValue({});
  render(<QuestionEditor kind="COLLEGE" categories={[{ id: 1, label: "Maths" }]} onSubmit={onSubmit} {...props} />);
  return onSubmit;
};
const field = (label) => screen.getByLabelText(new RegExp(`^${label}( \\*)?$`));
const type = (label, value) => fireEvent.change(field(label), { target: { value } });
const pickType = (value) => fireEvent.change(field("Question type"), { target: { value } });
const save = () => fireEvent.click(screen.getByRole("button", { name: "Save question" }));

describe("rules (pure)", () => {
  test("single choice needs exactly one correct option and unique texts", () => {
    const d = { ...emptyQuestion("SINGLE_CHOICE"), content: "Q" };
    expect(validateQuestion(d)["options[0].text"]).toBeTruthy();
    d.options = [{ text: "a", correct: false }, { text: "A", correct: false }];
    expect(validateQuestion(d)["options[1].text"]).toMatch(/repeats/);
    d.options = [{ text: "a", correct: false }, { text: "b", correct: false }];
    expect(validateQuestion(d).options).toMatch(/exactly one/);
    d.options[1].correct = true;
    expect(validateQuestion(d)).toEqual({});
  });
  test("multiple choice needs at least one correct, accepts several", () => {
    const d = { ...emptyQuestion("MULTIPLE_CHOICE"), content: "Q", options: [{ text: "a", correct: true }, { text: "b", correct: true }, { text: "c", correct: false }] };
    expect(validateQuestion(d)).toEqual({});
    d.options = d.options.map((o) => ({ ...o, correct: false }));
    expect(validateQuestion(d).options).toMatch(/at least one/);
  });
  test("true/false has exactly True and False with one correct", () => {
    const d = { ...emptyQuestion("TRUE_FALSE"), content: "Q" };
    expect(validateQuestion(d)).toEqual({});
    d.options = d.options.map((o) => ({ ...o, correct: true }));
    expect(validateQuestion(d).options).toMatch(/exactly one/);
  });
  test("short answer needs 1-10 non-empty accepted answers, no options", () => {
    const d = { ...emptyQuestion("SHORT_ANSWER"), content: "Q" };
    expect(validateQuestion(d)["acceptedAnswers[0].answer"]).toBeTruthy();
    d.acceptedAnswers = [{ answer: "Delhi", caseSensitive: false }];
    expect(validateQuestion(d)).toEqual({});
    d.acceptedAnswers = [];
    expect(validateQuestion(d).acceptedAnswers).toMatch(/between 1 and 10/);
    expect(toQuestionRequest({ ...emptyQuestion("SHORT_ANSWER"), content: " Q ", acceptedAnswers: [{ answer: " x ", caseSensitive: true }] })).toMatchObject({ options: [], acceptedAnswers: [{ answer: "x", caseSensitive: true }], content: "Q" });
  });
  test("descriptive has neither options nor answers", () => {
    const d = { ...emptyQuestion("DESCRIPTIVE"), content: "Q" };
    expect(validateQuestion(d)).toEqual({});
    expect(toQuestionRequest(d)).toMatchObject({ options: [], acceptedAnswers: [] });
  });
  test("marks must be above 0 with at most 2 decimals; negative marks 0 or more", () => {
    const d = { ...emptyQuestion("DESCRIPTIVE"), content: "Q" };
    expect(validateQuestion({ ...d, marks: "0" }).marks).toBeTruthy();
    expect(validateQuestion({ ...d, marks: "1.234" }).marks).toBeTruthy();
    expect(validateQuestion({ ...d, marks: "2.5" })).toEqual({});
    expect(validateQuestion({ ...d, negativeMarks: "-1" }).negativeMarks).toBeTruthy();
  });
  test("changing type keeps the text, resets what does not fit and keeps one correct for single choice", () => {
    const multi = { ...emptyQuestion("MULTIPLE_CHOICE"), content: "Q", options: [{ text: "a", correct: true }, { text: "b", correct: true }] };
    const single = changeType(multi, "SINGLE_CHOICE");
    expect(single.content).toBe("Q");
    expect(single.options.filter((o) => o.correct)).toHaveLength(1);
    expect(changeType(single, "TRUE_FALSE").options.map((o) => o.text)).toEqual(["True", "False"]);
    expect(defaultsForType("SHORT_ANSWER").acceptedAnswers).toHaveLength(1);
  });
});

describe("editor", () => {
  test("single choice: submitting empty shows every problem next to its field and does not save", () => {
    const onSubmit = setup();
    save();
    expect(screen.getByText("Write the question")).toBeInTheDocument();
    expect(screen.getAllByText("Write the option text")).toHaveLength(4);
    expect(onSubmit).not.toHaveBeenCalled();
  });

  test("single choice: live message until exactly one option is correct, then saves the request", async () => {
    const onSubmit = setup();
    type("Question", "Capital of India?");
    ["Mumbai", "Delhi", "Pune", "Chennai"].forEach((t, i) => type(`Option ${i + 1} text`, t));
    expect(screen.getByText("Mark exactly one option as correct")).toBeInTheDocument();
    fireEvent.click(screen.getByLabelText("Option 2 is correct"));
    expect(screen.queryByText("Mark exactly one option as correct")).not.toBeInTheDocument();
    fireEvent.click(screen.getByLabelText("Option 3 is correct")); // radio: moves the answer
    expect(screen.getByLabelText("Option 2 is correct")).not.toBeChecked();
    save();
    await waitFor(() => expect(onSubmit).toHaveBeenCalledTimes(1));
    expect(onSubmit.mock.calls[0][0]).toMatchObject({ type: "SINGLE_CHOICE", content: "Capital of India?", marks: 5, options: [{ text: "Mumbai", correct: false }, { text: "Delhi", correct: false }, { text: "Pune", correct: true }, { text: "Chennai", correct: false }] });
  });

  test("duplicate option text is flagged live", () => {
    setup();
    type("Option 1 text", "Same");
    type("Option 2 text", "same");
    expect(screen.getByText("This option repeats another one")).toBeInTheDocument();
  });

  test("options can be added up to 10 and removed down to 2", () => {
    setup();
    for (let i = 0; i < 8; i += 1) fireEvent.click(screen.getByRole("button", { name: "Add option" }));
    expect(screen.getByRole("button", { name: "Add option" })).toBeDisabled();
    for (let i = 0; i < 8; i += 1) fireEvent.click(screen.getByRole("button", { name: "Remove option 1" }));
    expect(screen.getByRole("button", { name: "Remove option 1" })).toBeDisabled();
  });

  test("multiple choice: several correct answers allowed, none flagged", () => {
    setup();
    pickType("MULTIPLE_CHOICE");
    type("Option 1 text", "a");
    type("Option 2 text", "b");
    type("Option 3 text", "c");
    type("Option 4 text", "d");
    expect(screen.getByText("Mark at least one option as correct")).toBeInTheDocument();
    fireEvent.click(screen.getByLabelText("Option 1 is correct"));
    fireEvent.click(screen.getByLabelText("Option 2 is correct"));
    expect(screen.getByLabelText("Option 1 is correct")).toBeChecked();
    expect(screen.getByLabelText("Option 2 is correct")).toBeChecked();
    expect(screen.queryByText("Mark at least one option as correct")).not.toBeInTheDocument();
  });

  test("true/false: fixed True and False, choose which is correct", async () => {
    const onSubmit = setup();
    pickType("TRUE_FALSE");
    expect(screen.getByLabelText("Option 1 text")).toHaveValue("True");
    expect(screen.getByLabelText("Option 2 text")).toHaveValue("False");
    expect(screen.queryByRole("button", { name: "Add option" })).not.toBeInTheDocument();
    type("Question", "The sky is green");
    fireEvent.click(screen.getByLabelText("Option 2 is correct"));
    save();
    await waitFor(() => expect(onSubmit).toHaveBeenCalled());
    expect(onSubmit.mock.calls[0][0].options).toEqual([{ text: "True", correct: false }, { text: "False", correct: true }]);
  });

  test("short answer: accepted answers with match-case, at least one non-empty", async () => {
    const onSubmit = setup();
    pickType("SHORT_ANSWER");
    expect(screen.queryByLabelText("Option 1 text")).not.toBeInTheDocument();
    type("Question", "Capital of France?");
    save();
    expect(screen.getByText("Write the accepted answer")).toBeInTheDocument();
    type("Accepted answer 1", "Paris");
    fireEvent.click(screen.getByRole("button", { name: "Add accepted answer" }));
    type("Accepted answer 2", "paris, france");
    fireEvent.click(screen.getAllByLabelText("Match case")[1]);
    save();
    await waitFor(() => expect(onSubmit).toHaveBeenCalled());
    expect(onSubmit.mock.calls[0][0]).toMatchObject({ type: "SHORT_ANSWER", options: [], acceptedAnswers: [{ answer: "Paris", caseSensitive: false }, { answer: "paris, france", caseSensitive: true }] });
  });

  test("descriptive: no options or answers, saves with just the text", async () => {
    const onSubmit = setup();
    pickType("DESCRIPTIVE");
    expect(screen.getByText(/Students type a long answer/)).toBeInTheDocument();
    type("Question", "Explain recursion");
    save();
    await waitFor(() => expect(onSubmit).toHaveBeenCalled());
    expect(onSubmit.mock.calls[0][0]).toMatchObject({ type: "DESCRIPTIVE", options: [], acceptedAnswers: [] });
  });

  test("marks are validated live", () => {
    setup();
    type("Marks", "0");
    expect(screen.getByText(/Marks must be above 0/)).toBeInTheDocument();
  });

  test("server field errors are shown next to the fields", async () => {
    const onSubmit = jest.fn().mockRejectedValue({ api: { message: "bad", fields: { content: "The question is too similar to another one" } } });
    setup({ onSubmit, defaultType: "DESCRIPTIVE" });
    type("Question", "Explain recursion");
    save();
    expect(await screen.findByText("The question is too similar to another one")).toBeInTheDocument();
    expect(screen.getByText("Fix the highlighted fields.")).toBeInTheDocument();
  });

  test("college staff and creators can add images; the picker uses their own library", () => {
    const { unmount } = render(<QuestionEditor kind="COLLEGE" onSubmit={jest.fn()} />);
    expect(screen.getByRole("button", { name: /Add image from my media/ })).toBeInTheDocument();
    unmount();
    render(<QuestionEditor kind="CREATOR" onSubmit={jest.fn()} />);
    expect(screen.getByRole("button", { name: /Add image from my media/ })).toBeInTheDocument();
  });

  test("an existing question loads into the form and read-only hides the save button", () => {
    const q = { id: 9, type: "SHORT_ANSWER", content: "Capital?", marks: 2, negativeMarks: 0, explanation: "", imageKey: null, categoryId: 1, options: [], acceptedAnswers: [{ answer: "Delhi", caseSensitive: false }] };
    render(<QuestionEditor kind="COLLEGE" initial={q} readOnly onSubmit={jest.fn()} />);
    expect(field("Question")).toHaveValue("Capital?");
    expect(screen.getByLabelText("Accepted answer 1")).toHaveValue("Delhi");
    expect(screen.queryByRole("button", { name: "Save question" })).not.toBeInTheDocument();
  });
});
