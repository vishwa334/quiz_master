import { useCallback, useEffect, useRef, useState } from "react";

export const EVENT_FLUSH_MS = 5000;
export const MAX_BATCH = 50;
const PRINT_SCREEN_BLUR_MS = 1500;

const fullscreenElement = () => document.fullscreenElement || document.webkitFullscreenElement || null;
export const fullscreenSupported = () => {
  const el = typeof document !== "undefined" ? document.documentElement : null;
  return !!el && typeof (el.requestFullscreen || el.webkitRequestFullscreen) === "function";
};
export const enterFullscreen = () => {
  const el = document.documentElement;
  const fn = el.requestFullscreen || el.webkitRequestFullscreen;
  return fn ? Promise.resolve(fn.call(el)) : Promise.reject(new Error("unsupported"));
};
const inField = (el) => !!el && (el.tagName === "INPUT" || el.tagName === "TEXTAREA");

/**
 * Integrity events batch: `log(type, details)` queues an event; every 5 s (and on `flush()`) up to 50 are sent with
 * `send(events)`. A failed send puts them back for the next round. Never throws, never blocks the exam.
 */
export function useEventBatcher(send) {
  const queue = useRef([]);
  const sender = useRef(send);
  sender.current = send;
  const flushing = useRef(false);

  const flush = useCallback(async () => {
    if (flushing.current || queue.current.length === 0 || !sender.current) return;
    flushing.current = true;
    const batch = queue.current.splice(0, MAX_BATCH);
    try {
      await sender.current(batch);
    } catch (e) {
      queue.current = [...batch, ...queue.current];
    } finally {
      flushing.current = false;
    }
  }, []);

  const log = useCallback((type, details) => {
    queue.current.push(details ? { type, details: String(details).slice(0, 500) } : { type });
  }, []);

  useEffect(() => {
    const id = setInterval(flush, EVENT_FLUSH_MS);
    return () => clearInterval(id);
  }, [flush]);

  /** What is still waiting (for the last-chance report when the page closes). */
  const drain = useCallback(() => queue.current.splice(0, queue.current.length), []);
  return { log, flush, drain };
}

/**
 * Exam integrity (reusable). While `active`:
 *  - full screen: `needsFullscreen` is true when the browser supports it and the student is not in it (show the overlay);
 *    FULLSCREEN_EXIT / FULLSCREEN_ENTER are logged;
 *  - tab hidden or window blurred: `blurred` is true (hide the questions) and TAB_HIDDEN / BLUR are logged; TAB_VISIBLE on return;
 *  - copy, cut, paste, right-click are blocked and logged; text selection and dragging are blocked quietly;
 *  - PrintScreen: logged, the clipboard is cleared, the content is blurred for a moment; Ctrl+P and the browser's print are blocked and logged;
 *  - leaving the page: the browser's own "Leave page?" prompt, and LEAVE_PAGE goes out with `onLeave(events)`.
 * `log(type, details)` receives every event. Nothing here ever blocks submitting.
 */
export default function useExamIntegrity({ active, log, onLeave, requireFullscreen = true }) {
  const [inFullscreen, setInFullscreen] = useState(() => !!fullscreenElement());
  const [hidden, setHidden] = useState(false);
  const [flash, setFlash] = useState(false);
  const logRef = useRef(log);
  logRef.current = log;
  const leaveRef = useRef(onLeave);
  leaveRef.current = onLeave;
  const lastPrintScreen = useRef(0);
  const wasFullscreen = useRef(!!fullscreenElement());
  const supported = fullscreenSupported();

  const note = useCallback((type, details) => { if (logRef.current) logRef.current(type, details); }, []);

  const goFullscreen = useCallback(async () => {
    try {
      await enterFullscreen();
      return true;
    } catch (e) {
      return false;
    }
  }, []);

  useEffect(() => {
    if (!active) return undefined;
    const block = (type) => (e) => {
      e.preventDefault();
      note(type);
    };
    const onCopy = block("COPY_BLOCKED");
    const onCut = block("CUT_BLOCKED");
    const onPaste = block("PASTE_BLOCKED");
    const onMenu = block("CONTEXT_MENU_BLOCKED");
    // selecting text in the answer box itself is fine; selecting the question to copy it is not
    const onSelect = (e) => { if (!inField(e.target) && !inField(e.target && e.target.parentElement)) e.preventDefault(); };
    const onDrag = (e) => e.preventDefault();

    const onVisibility = () => {
      if (document.hidden) { setHidden(true); note("TAB_HIDDEN"); }
      else { setHidden(false); note("TAB_VISIBLE"); }
    };
    const onBlur = () => {
      if (document.hidden) return; // the visibility event already reported it
      setHidden(true);
      note("BLUR");
    };
    const onFocus = () => { if (!document.hidden) setHidden(false); };

    const printScreen = () => {
      const now = Date.now();
      if (now - lastPrintScreen.current < 800) return;
      lastPrintScreen.current = now;
      note("PRINT_SCREEN");
      try { if (navigator.clipboard && navigator.clipboard.writeText) navigator.clipboard.writeText("").catch(() => {}); } catch (e) { /* not allowed: ignore */ }
      setFlash(true);
      setTimeout(() => setFlash(false), PRINT_SCREEN_BLUR_MS);
    };
    const onKeyDown = (e) => {
      if (e.key === "PrintScreen") printScreen();
      else if ((e.ctrlKey || e.metaKey) && (e.key === "p" || e.key === "P")) { e.preventDefault(); note("PRINT_BLOCKED"); }
    };
    const onKeyUp = (e) => { if (e.key === "PrintScreen") printScreen(); };
    const onBeforePrint = () => note("PRINT_BLOCKED");

    const onFullscreen = () => {
      const now = !!fullscreenElement();
      setInFullscreen(now);
      if (now && !wasFullscreen.current) note("FULLSCREEN_ENTER");
      if (!now && wasFullscreen.current) note("FULLSCREEN_EXIT");
      wasFullscreen.current = now;
    };

    const onBeforeUnload = (e) => {
      e.preventDefault();
      e.returnValue = "";
    };
    const onPageHide = () => {
      note("LEAVE_PAGE");
      if (leaveRef.current) leaveRef.current();
    };

    document.addEventListener("copy", onCopy);
    document.addEventListener("cut", onCut);
    document.addEventListener("paste", onPaste);
    document.addEventListener("contextmenu", onMenu);
    document.addEventListener("selectstart", onSelect);
    document.addEventListener("dragstart", onDrag);
    document.addEventListener("visibilitychange", onVisibility);
    window.addEventListener("blur", onBlur);
    window.addEventListener("focus", onFocus);
    document.addEventListener("keydown", onKeyDown);
    document.addEventListener("keyup", onKeyUp);
    window.addEventListener("beforeprint", onBeforePrint);
    document.addEventListener("fullscreenchange", onFullscreen);
    document.addEventListener("webkitfullscreenchange", onFullscreen);
    window.addEventListener("beforeunload", onBeforeUnload);
    window.addEventListener("pagehide", onPageHide);
    return () => {
      document.removeEventListener("copy", onCopy);
      document.removeEventListener("cut", onCut);
      document.removeEventListener("paste", onPaste);
      document.removeEventListener("contextmenu", onMenu);
      document.removeEventListener("selectstart", onSelect);
      document.removeEventListener("dragstart", onDrag);
      document.removeEventListener("visibilitychange", onVisibility);
      window.removeEventListener("blur", onBlur);
      window.removeEventListener("focus", onFocus);
      document.removeEventListener("keydown", onKeyDown);
      document.removeEventListener("keyup", onKeyUp);
      window.removeEventListener("beforeprint", onBeforePrint);
      document.removeEventListener("fullscreenchange", onFullscreen);
      document.removeEventListener("webkitfullscreenchange", onFullscreen);
      window.removeEventListener("beforeunload", onBeforeUnload);
      window.removeEventListener("pagehide", onPageHide);
    };
  }, [active, note]);

  return {
    supported,
    inFullscreen,
    needsFullscreen: active && requireFullscreen && supported && !inFullscreen,
    blurred: active && (hidden || flash),
    goFullscreen,
  };
}
