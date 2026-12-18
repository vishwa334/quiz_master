import { useCallback, useEffect, useRef, useState } from "react";

/**
 * Cursor-paged list state for a DataTable.
 * `fetcher(params)` must return {items, nextCursor}; `params` are the filters (cursor is added here).
 * Changing the filters reloads from the first page. Stale answers are ignored.
 */
export default function useCursorList(fetcher, params = {}, { limit = 20, enabled = true } = {}) {
  const [items, setItems] = useState([]);
  const [nextCursor, setNextCursor] = useState(null);
  const [loading, setLoading] = useState(enabled);
  const [error, setError] = useState(null);
  const ticket = useRef(0);
  const fetcherRef = useRef(fetcher);
  fetcherRef.current = fetcher;
  const key = JSON.stringify(params);

  const run = useCallback(
    async (cursor, append) => {
      const mine = ++ticket.current;
      setLoading(true);
      setError(null);
      try {
        const page = await fetcherRef.current({ ...JSON.parse(key), limit, cursor });
        if (mine !== ticket.current) return;
        setItems((old) => (append ? [...old, ...(page.items || [])] : page.items || []));
        setNextCursor(page.nextCursor === undefined ? null : page.nextCursor);
      } catch (e) {
        if (mine !== ticket.current) return;
        setError((e && e.api && e.api.message) || "Could not load the list.");
      } finally {
        if (mine === ticket.current) setLoading(false);
      }
    },
    [key, limit]
  );

  useEffect(() => {
    if (enabled) run(null, false);
  }, [run, enabled]);

  const loadMore = useCallback(() => {
    if (nextCursor !== null) run(nextCursor, true);
  }, [nextCursor, run]);
  const reload = useCallback(() => run(null, false), [run]);
  /** Replace one row in place (after an action returned the updated row). */
  const replace = useCallback((row, idOf) => setItems((old) => old.map((r) => (idOf(r) === idOf(row) ? row : r))), []);

  return { items, loading, error, hasMore: nextCursor !== null, loadMore, reload, replace, setItems };
}
