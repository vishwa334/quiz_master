import { useEffect, useState } from "react";
import creatorServices from "../services/creatorServices";
import useDebounced from "./useDebounced";

const REASON_STATE = { TAKEN: "taken", RESERVED: "reserved", INVALID: "invalid", CURRENT: "current" };

/**
 * Live availability of a public link. Waits until typing stops, then asks the server.
 * state: idle | checking | available | taken | reserved | invalid | current (the creator's own link) | error.
 */
export default function useSlugCheck(slug, { current = "", delay = 400 } = {}) {
  const wanted = (slug || "").trim().toLowerCase();
  const settled = useDebounced(wanted, delay);
  const [result, setResult] = useState({ slug: "", state: "idle", message: "" });

  useEffect(() => {
    let alive = true;
    if (!settled || settled === current) return undefined;
    creatorServices
      .slugAvailable(settled)
      .then((r) => {
        if (!alive) return;
        if (r.available) setResult({ slug: settled, state: "available", message: "" });
        else setResult({ slug: settled, state: REASON_STATE[String(r.reason || "").toUpperCase()] || "taken", message: r.message || "" });
      })
      .catch(() => alive && setResult({ slug: settled, state: "error", message: "Could not check the link right now." }));
    return () => {
      alive = false;
    };
  }, [settled, current]);

  if (!wanted) return { state: "idle", message: "" };
  if (wanted === current) return { state: "current", message: "This is your current link." };
  if (wanted !== settled || result.slug !== wanted) return { state: "checking", message: "Checking..." };
  return result;
}
