import { useCallback, useEffect, useRef, useState } from "react";

export const SAVE_DEBOUNCE_MS = 600;
export const RETRY_BASE_MS = 1000;
export const RETRY_MAX_MS = 15000;

const read = (key) => {
  try {
    const raw = key && window.sessionStorage.getItem(key);
    return raw ? JSON.parse(raw) : {};
  } catch (e) {
    return {};
  }
};
const write = (key, value) => {
  try {
    if (!key) return;
    if (Object.keys(value).length === 0) window.sessionStorage.removeItem(key);
    else window.sessionStorage.setItem(key, JSON.stringify(value));
  } catch (e) {
    /* storage full or private mode: the in-memory queue still works */
  }
};

/**
 * Autosave with a retry queue (exam answers).
 *  - `queue(questionId, payload)` keeps the newest payload per question and sends it after 600 ms of quiet.
 *  - A failed save stays queued and is retried with growing waits (1 s, 2 s, 4 s ... 15 s), at once when the browser
 *    comes back online. More than one waiting answer goes in one batch call.
 *  - The queue is also kept in sessionStorage (`storageKey`), so a reload does not lose answers that were not sent yet.
 *  - `status`: "idle" | "saving" | "saved" | "offline" (a save failed and will be retried).
 * `save(questionId, payload)` / `saveBatch([{questionId, ...payload}])` return promises; the last result goes to `onSaved`.
 * A 409 (attempt closed) is final: the queue is dropped and `onClosed` runs.
 */
export default function useAutosave({ save, saveBatch, storageKey, onSaved, onClosed }) {
  const [status, setStatus] = useState("idle");
  const pending = useRef(read(storageKey));
  const seq = useRef(0);
  const timer = useRef(null);
  const failures = useRef(0);
  const inFlight = useRef(null);
  const closed = useRef(false);
  const mounted = useRef(true);
  const fns = useRef({});
  fns.current = { save, saveBatch, onSaved, onClosed };

  const persist = () => write(storageKey, pending.current);
  const setStat = (s) => { if (mounted.current) setStatus(s); };

  const run = useCallback(async () => {
    if (inFlight.current) return inFlight.current;
    const task = (async () => {
      clearTimeout(timer.current);
      timer.current = null;
      const batch = Object.entries(pending.current);
      if (closed.current || batch.length === 0) return true;
      setStat("saving");
      try {
        let result;
        if (batch.length === 1) {
          const [qid, entry] = batch[0];
          result = await fns.current.save(Number(qid), entry.payload);
        } else {
          result = await fns.current.saveBatch(batch.map(([qid, entry]) => ({ questionId: Number(qid), ...entry.payload })));
        }
        // keep anything the student changed while this call was on the wire
        batch.forEach(([qid, entry]) => {
          const now = pending.current[qid];
          if (now && now.seq === entry.seq) delete pending.current[qid];
        });
        persist();
        failures.current = 0;
        if (fns.current.onSaved) fns.current.onSaved(result);
        if (Object.keys(pending.current).length > 0) {
          timer.current = setTimeout(() => run(), SAVE_DEBOUNCE_MS);
          setStat("saving");
        } else setStat("saved");
        return true;
      } catch (e) {
        const code = e && e.api && e.api.code;
        const http = e && e.api && e.api.status;
        if (http === 409 && code === "ATTEMPT_CLOSED") {
          closed.current = true;
          pending.current = {};
          persist();
          setStat("idle");
          if (fns.current.onClosed) fns.current.onClosed();
          return false;
        }
        failures.current += 1;
        const wait = Math.min(RETRY_MAX_MS, RETRY_BASE_MS * 2 ** (failures.current - 1));
        setStat("offline");
        if (mounted.current) timer.current = setTimeout(() => run(), wait);
        return false;
      }
    })();
    inFlight.current = task;
    try {
      return await task;
    } finally {
      inFlight.current = null;
    }
  }, [storageKey]); // eslint-disable-line react-hooks/exhaustive-deps

  const queue = useCallback((questionId, payload) => {
    if (closed.current) return;
    seq.current += 1;
    pending.current[questionId] = { payload, seq: seq.current };
    persist();
    setStat("saving");
    clearTimeout(timer.current);
    timer.current = setTimeout(() => run(), SAVE_DEBOUNCE_MS);
  }, [run]); // eslint-disable-line react-hooks/exhaustive-deps

  /** Sends everything waiting now (used before submit). Resolves true when nothing is left waiting. */
  const flush = useCallback(async () => {
    if (inFlight.current) await inFlight.current;
    return run();
  }, [run]);

  useEffect(() => {
    mounted.current = true;
    // answers kept from before a reload go out first
    if (Object.keys(pending.current).length > 0) {
      setStatus("saving");
      timer.current = setTimeout(() => run(), SAVE_DEBOUNCE_MS);
    }
    const online = () => { if (Object.keys(pending.current).length > 0) run(); };
    window.addEventListener("online", online);
    return () => {
      mounted.current = false;
      clearTimeout(timer.current);
      window.removeEventListener("online", online);
    };
  }, [run]);

  return { status, queue, flush, pendingCount: () => Object.keys(pending.current).length };
}
