import { useEffect, useState } from "react";
import learningServices from "../../services/learningServices";

/** Home data for the learning rows: {categories, latestTutorials, latestBlogs, popularNotes}; null while loading, {} when it fails. */
export default function useLearningHome() {
  const [data, setData] = useState(null);
  useEffect(() => {
    let live = true;
    learningServices.home().then((d) => live && setData(d && typeof d === "object" ? d : {})).catch(() => live && setData({}));
    return () => { live = false; };
  }, []);
  return data;
}
