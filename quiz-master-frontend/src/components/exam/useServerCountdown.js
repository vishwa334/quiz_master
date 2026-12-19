import { useEffect, useRef, useState } from "react";

/** Seconds left until `deadlineAt` on the SERVER's clock: `serverNow` (when the data arrived) corrects this device's clock. */
export const secondsLeft = (deadlineAt, offsetMs, nowMs = Date.now()) =>
  Math.max(0, Math.ceil((new Date(deadlineAt).getTime() - (nowMs + offsetMs)) / 1000));

/**
 * Countdown from the server deadline. The offset (server minus device clock) is learned from `serverNow` and re-learned each
 * time it changes (every saved answer returns a fresh one), so a wrong device clock or a long sleep never changes the time.
 * Calls `onExpire` once at 0. Returns the seconds left (null when there is no deadline).
 */
export default function useServerCountdown(deadlineAt, serverNow, onExpire) {
  const offset = useRef(0);
  const [left, setLeft] = useState(() => {
    if (!deadlineAt) return null;
    const off = serverNow ? new Date(serverNow).getTime() - Date.now() : 0;
    return secondsLeft(deadlineAt, off);
  });
  const fired = useRef(false);
  const expire = useRef(onExpire);
  expire.current = onExpire;

  useEffect(() => {
    if (!deadlineAt) { setLeft(null); return undefined; }
    offset.current = serverNow ? new Date(serverNow).getTime() - Date.now() : 0;
    const tick = () => {
      const s = secondsLeft(deadlineAt, offset.current);
      setLeft(s);
      if (s === 0 && !fired.current) {
        fired.current = true;
        if (expire.current) expire.current();
      }
    };
    tick();
    const id = setInterval(tick, 1000);
    return () => clearInterval(id);
  }, [deadlineAt, serverNow]);

  return left;
}
