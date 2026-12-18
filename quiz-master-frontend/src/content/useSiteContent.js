import { useEffect, useState } from "react";
import axios from "axios";
import defaults from "./siteDefaults.json";

// Published content per page, cached for the session; failures are never cached, so the next visit retries.
const cache = new Map();
export const clearSiteContentCache = () => cache.clear();

/** Built-in default sections of a page (same text as the database seed). */
export const defaultSections = (page) => defaults[page] || {};

const mergeWithDefaults = (page, fromApi) => ({ ...defaultSections(page), ...(fromApi || {}) });

const load = (page) => {
  if (!cache.has(page)) {
    const p = axios
      .get(`/api/public/site-content/${encodeURIComponent(page)}`)
      .then((res) => (res.data && res.data.sections) || {})
      .catch((err) => {
        cache.delete(page);
        throw err;
      });
    cache.set(page, p);
  }
  return cache.get(page);
};

/** URL of an uploaded image from its media key; empty key -> null. */
export const mediaUrl = (key) => (key ? `/api/public/media/${encodeURIComponent(key)}` : null);

/** A section's content, or null when the admin has hidden it (visible=false) or it does not exist. */
export const visibleSection = (sections, name) => {
  const s = sections && sections[name];
  return s && s.visible !== false ? s : null;
};

/**
 * Sections of a public page: published content from the API, falling back to the built-in defaults when the API
 * fails. `override` (a sections object) replaces the API, for the admin preview.
 */
export default function useSiteContent(page, override) {
  const [state, setState] = useState({ sections: mergeWithDefaults(page, override), loading: !override, failed: false });
  useEffect(() => {
    if (override) {
      setState({ sections: mergeWithDefaults(page, override), loading: false, failed: false });
      return undefined;
    }
    let live = true;
    setState((s) => ({ ...s, loading: true }));
    load(page)
      .then((sections) => live && setState({ sections: mergeWithDefaults(page, sections), loading: false, failed: false }))
      .catch(() => live && setState({ sections: mergeWithDefaults(page, null), loading: false, failed: true }));
    return () => {
      live = false;
    };
  }, [page, override]);
  return state;
}
