import { useEffect } from "react";

/** Sets the browser tab title and meta description for a page (SEO basics for public pages). */
export default function usePageMeta(title, description) {
  useEffect(() => {
    const previous = document.title;
    document.title = title ? `${title} | Quiz Master` : "Quiz Master";
    let tag = document.querySelector('meta[name="description"]');
    if (description) {
      if (!tag) {
        tag = document.createElement("meta");
        tag.setAttribute("name", "description");
        document.head.appendChild(tag);
      }
      tag.setAttribute("content", description);
    }
    return () => {
      document.title = previous;
    };
  }, [title, description]);
}
