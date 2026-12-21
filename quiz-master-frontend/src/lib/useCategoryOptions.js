import { useEffect, useState } from "react";
import quizManageServices from "../services/quizManageServices";

/** Flat, ordered options from the category tree: "Subject" and "Subject / Subcategory" (ACTIVE only). */
export const flattenCategories = (tree) => {
  const out = [];
  (tree || []).forEach((s) => {
    if (s.status && s.status !== "ACTIVE") return;
    out.push({ id: s.id, label: s.title });
    (s.children || []).forEach((c) => {
      if (c.status && c.status !== "ACTIVE") return;
      out.push({ id: c.id, label: `${s.title} / ${c.title}` });
    });
  });
  return out;
};

/** The shared subject tree as select options. */
export default function useCategoryOptions({ enabled = true } = {}) {
  const [state, setState] = useState({ options: [], loading: enabled });
  useEffect(() => {
    if (!enabled) return undefined;
    let live = true;
    quizManageServices
      .categoryTree()
      .then((tree) => live && setState({ options: flattenCategories(tree), loading: false }))
      .catch(() => live && setState({ options: [], loading: false }));
    return () => { live = false; };
  }, [enabled]);
  return state;
}
