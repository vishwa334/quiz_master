/**
 * The API has no totals (cursor paging only), so counts are read from the first page of 100:
 * returns "37", or "100+" when there are more. `fetchPage({limit})` must return {items, nextCursor}.
 */
export default async function countUpTo(fetchPage, limit = 100) {
  const page = await fetchPage({ limit });
  const n = (page.items || []).length;
  return page.nextCursor !== null && page.nextCursor !== undefined ? `${n}+` : String(n);
}
