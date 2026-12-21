import { useEffect, useState } from "react";

/** The value, but only after it stopped changing for `ms` (search boxes). */
export default function useDebounced(value, ms = 300) {
  const [v, setV] = useState(value);
  useEffect(() => {
    const t = setTimeout(() => setV(value), ms);
    return () => clearTimeout(t);
  }, [value, ms]);
  return v;
}
