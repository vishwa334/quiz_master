import { useCallback, useEffect, useState } from "react";
import creatorServices from "../services/creatorServices";

/** The checklist shown on the creator dashboard. Only the display name is required; the rest makes the page stronger. */
export const completenessItems = (p) => [
  { key: "displayName", label: "Display name", done: !!(p && p.displayName && p.displayName.trim()), to: "/creator/profile" },
  { key: "photo", label: "Profile photo", done: !!(p && p.photoKey), to: "/creator/profile" },
  { key: "bio", label: "Short bio", done: !!(p && p.bio && p.bio.trim()), to: "/creator/profile" },
  { key: "qualifications", label: "Qualifications", done: !!(p && p.qualifications && p.qualifications.trim()), to: "/creator/profile" },
  { key: "subjects", label: "Subjects you teach", done: !!(p && p.subjects && p.subjects.length), to: "/creator/profile" },
  { key: "links", label: "At least one link", done: !!(p && p.links && (p.links.website || p.links.youtube || p.links.linkedin)), to: "/creator/profile" },
];

export const completenessPercent = (p) => {
  const items = completenessItems(p);
  return Math.round((items.filter((i) => i.done).length / items.length) * 100);
};

export const publicUrl = (slug) => `${window.location.origin}/creator/${slug}`;

/** Loads the creator's own profile. */
export default function useCreatorProfile() {
  const [state, setState] = useState({ profile: null, loading: true, error: null });
  const load = useCallback(async () => {
    setState((s) => ({ ...s, loading: true, error: null }));
    try {
      setState({ profile: await creatorServices.getProfile(), loading: false, error: null });
    } catch (e) {
      setState({ profile: null, loading: false, error: (e.api && e.api.message) || "Could not load your profile." });
    }
  }, []);
  useEffect(() => {
    load();
  }, [load]);
  const setProfile = useCallback((profile) => setState({ profile, loading: false, error: null }), []);
  return { ...state, reload: load, setProfile };
}
