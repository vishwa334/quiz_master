import React from "react";
import { act, fireEvent, render, screen } from "@testing-library/react";
import useExamIntegrity, { useEventBatcher, EVENT_FLUSH_MS } from "../components/exam/useExamIntegrity";
import ExamWatermark from "../components/exam/ExamWatermark";

const Probe = ({ log, onLeave, active = true }) => {
  const i = useExamIntegrity({ active, log, onLeave });
  return (
    <div>
      <span data-testid="blurred">{String(i.blurred)}</span>
      <span data-testid="needs-fs">{String(i.needsFullscreen)}</span>
      <textarea aria-label="answer" />
    </div>
  );
};
const types = (log) => log.mock.calls.map((c) => c[0]);

const setHidden = (hidden) => {
  Object.defineProperty(document, "hidden", { configurable: true, get: () => hidden });
  document.dispatchEvent(new Event("visibilitychange"));
};

afterEach(() => {
  delete document.hidden;
  delete document.fullscreenElement;
  delete document.documentElement.requestFullscreen;
  jest.useRealTimers();
});

describe("useExamIntegrity logs and blocks simulated events", () => {
  test("copy, cut, paste and right-click are blocked and logged", () => {
    const log = jest.fn();
    render(<Probe log={log} />);
    const copy = new Event("copy", { cancelable: true, bubbles: true });
    const cut = new Event("cut", { cancelable: true, bubbles: true });
    const paste = new Event("paste", { cancelable: true, bubbles: true });
    const menu = new Event("contextmenu", { cancelable: true, bubbles: true });
    [copy, cut, paste, menu].forEach((e) => act(() => { document.dispatchEvent(e); }));
    expect([copy, cut, paste, menu].every((e) => e.defaultPrevented)).toBe(true);
    expect(types(log)).toEqual(["COPY_BLOCKED", "CUT_BLOCKED", "PASTE_BLOCKED", "CONTEXT_MENU_BLOCKED"]);
  });

  test("selecting question text and dragging are blocked; selecting inside the answer box is allowed", () => {
    render(<Probe log={jest.fn()} />);
    const sel = new Event("selectstart", { cancelable: true, bubbles: true });
    act(() => { document.body.dispatchEvent(sel); });
    expect(sel.defaultPrevented).toBe(true);
    const inBox = new Event("selectstart", { cancelable: true, bubbles: true });
    act(() => { screen.getByLabelText("answer").dispatchEvent(inBox); });
    expect(inBox.defaultPrevented).toBe(false);
    const drag = new Event("dragstart", { cancelable: true, bubbles: true });
    act(() => { document.body.dispatchEvent(drag); });
    expect(drag.defaultPrevented).toBe(true);
  });

  test("hiding the tab blurs the content and logs; coming back clears it", () => {
    const log = jest.fn();
    render(<Probe log={log} />);
    act(() => setHidden(true));
    expect(screen.getByTestId("blurred")).toHaveTextContent("true");
    act(() => setHidden(false));
    expect(screen.getByTestId("blurred")).toHaveTextContent("false");
    expect(types(log)).toEqual(["TAB_HIDDEN", "TAB_VISIBLE"]);
  });

  test("losing window focus blurs and logs BLUR; focus clears it", () => {
    const log = jest.fn();
    render(<Probe log={log} />);
    act(() => { window.dispatchEvent(new Event("blur")); });
    expect(screen.getByTestId("blurred")).toHaveTextContent("true");
    act(() => { window.dispatchEvent(new Event("focus")); });
    expect(screen.getByTestId("blurred")).toHaveTextContent("false");
    expect(types(log)).toEqual(["BLUR"]);
  });

  test("PrintScreen logs once, clears the clipboard and blurs briefly", () => {
    jest.useFakeTimers();
    const writeText = jest.fn().mockResolvedValue();
    Object.defineProperty(navigator, "clipboard", { configurable: true, value: { writeText } });
    const log = jest.fn();
    render(<Probe log={log} />);
    act(() => { fireEvent.keyDown(document, { key: "PrintScreen" }); fireEvent.keyUp(document, { key: "PrintScreen" }); });
    expect(types(log)).toEqual(["PRINT_SCREEN"]);
    expect(writeText).toHaveBeenCalledWith("");
    expect(screen.getByTestId("blurred")).toHaveTextContent("true");
    act(() => { jest.advanceTimersByTime(1600); });
    expect(screen.getByTestId("blurred")).toHaveTextContent("false");
  });

  test("Ctrl+P and the browser's print are blocked / logged", () => {
    const log = jest.fn();
    render(<Probe log={log} />);
    const key = new KeyboardEvent("keydown", { key: "p", ctrlKey: true, cancelable: true, bubbles: true });
    act(() => { document.dispatchEvent(key); });
    expect(key.defaultPrevented).toBe(true);
    act(() => { window.dispatchEvent(new Event("beforeprint")); });
    expect(types(log)).toEqual(["PRINT_BLOCKED", "PRINT_BLOCKED"]);
  });

  test("leaving the page asks the browser to confirm, logs LEAVE_PAGE and reports it", () => {
    const log = jest.fn();
    const onLeave = jest.fn();
    render(<Probe log={log} onLeave={onLeave} />);
    const unload = new Event("beforeunload", { cancelable: true });
    act(() => { window.dispatchEvent(unload); });
    expect(unload.defaultPrevented).toBe(true);
    act(() => { window.dispatchEvent(new Event("pagehide")); });
    expect(types(log)).toEqual(["LEAVE_PAGE"]);
    expect(onLeave).toHaveBeenCalled();
  });

  test("full screen: required when supported; leaving it logs FULLSCREEN_EXIT and asks to return", () => {
    document.documentElement.requestFullscreen = jest.fn().mockResolvedValue();
    Object.defineProperty(document, "fullscreenElement", { configurable: true, get: () => document.documentElement });
    const log = jest.fn();
    render(<Probe log={log} />);
    expect(screen.getByTestId("needs-fs")).toHaveTextContent("false");
    Object.defineProperty(document, "fullscreenElement", { configurable: true, get: () => null });
    act(() => { document.dispatchEvent(new Event("fullscreenchange")); });
    expect(screen.getByTestId("needs-fs")).toHaveTextContent("true");
    Object.defineProperty(document, "fullscreenElement", { configurable: true, get: () => document.documentElement });
    act(() => { document.dispatchEvent(new Event("fullscreenchange")); });
    expect(screen.getByTestId("needs-fs")).toHaveTextContent("false");
    expect(types(log)).toEqual(["FULLSCREEN_EXIT", "FULLSCREEN_ENTER"]);
  });

  test("nothing is blocked or logged when inactive (after submit)", () => {
    const log = jest.fn();
    render(<Probe log={log} active={false} />);
    const copy = new Event("copy", { cancelable: true, bubbles: true });
    act(() => { document.dispatchEvent(copy); });
    expect(copy.defaultPrevented).toBe(false);
    expect(log).not.toHaveBeenCalled();
  });
});

describe("event batching", () => {
  const Batch = ({ send }) => {
    const { log } = useEventBatcher(send);
    return <button onClick={() => { log("COPY_BLOCKED"); log("TAB_HIDDEN", "x"); }}>go</button>;
  };

  test("events are sent together every 5 seconds, and kept for the next round when sending fails", async () => {
    jest.useFakeTimers();
    const send = jest.fn().mockRejectedValueOnce(new Error("offline")).mockResolvedValue();
    render(<Batch send={send} />);
    fireEvent.click(screen.getByText("go"));
    expect(send).not.toHaveBeenCalled();
    await act(async () => { jest.advanceTimersByTime(EVENT_FLUSH_MS); });
    expect(send).toHaveBeenCalledWith([{ type: "COPY_BLOCKED" }, { type: "TAB_HIDDEN", details: "x" }]);
    await act(async () => { jest.advanceTimersByTime(EVENT_FLUSH_MS); });
    expect(send).toHaveBeenCalledTimes(2);
    expect(send.mock.calls[1][0]).toHaveLength(2);
    await act(async () => { jest.advanceTimersByTime(EVENT_FLUSH_MS); });
    expect(send).toHaveBeenCalledTimes(2); // nothing left to send
  });
});

test("the watermark carries the student and the attempt, and never takes clicks", () => {
  render(<ExamWatermark name="Asha Rao" username="asha" attemptId={55} />);
  const w = screen.getByTestId("exam-watermark");
  expect(w).toHaveTextContent("Asha Rao (asha) #55");
  expect(w.className).toContain("pointer-events-none");
});
