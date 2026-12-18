import { useEffect, useState } from "react";
import orgServices from "../services/orgServices";

/** All ACTIVE departments of the caller's college (walks the cursor pages, 100 at a time). */
export default function useDepartmentOptions(enabled = true) {
  const [state, setState] = useState({ departments: [], loading: enabled, error: null });
  useEffect(() => {
    if (!enabled) return undefined;
    let live = true;
    (async () => {
      try {
        let cursor = null;
        let all = [];
        do {
          const page = await orgServices.listDepartments({ limit: 100, cursor });
          all = all.concat(page.items || []);
          cursor = page.nextCursor === undefined ? null : page.nextCursor;
        } while (cursor !== null);
        if (live) setState({ departments: all.filter((d) => d.status !== "ARCHIVED"), loading: false, error: null });
      } catch (e) {
        if (live) setState({ departments: [], loading: false, error: (e.api && e.api.message) || "Could not load departments." });
      }
    })();
    return () => {
      live = false;
    };
  }, [enabled]);
  return state;
}
