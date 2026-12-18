import { useEffect, useRef, useState } from "react";

/**
 * Countdown from `totalSeconds` (null = not started). Works from a deadline, so a slow tab or a throttled timer never drifts.
 * Calls `onExpire` exactly once when it reaches 0. Returns the seconds left.
 */
export default function useCountdown(totalSeconds, onExpire) {
  const [left, setLeft] = useState(totalSeconds);
  const deadline = useRef(null);
  const fired = useRef(false);
  const expire = useRef(onExpire);
  expire.current = onExpire;

  useEffect(() => {
    if (totalSeconds === null || totalSeconds === undefined) return undefined;
    fired.current = false;
    deadline.current = Date.now() + totalSeconds * 1000;
    setLeft(totalSeconds);
    const tick = () => {
      const remaining = Math.max(0, Math.ceil((deadline.current - Date.now()) / 1000));
      setLeft(remaining);
      if (remaining === 0 && !fired.current) {
        fired.current = true;
        clearInterval(id);
        if (expire.current) expire.current();
      }
    };
    const id = setInterval(tick, 1000);
    return () => clearInterval(id);
  }, [totalSeconds]);

  return left;
}
