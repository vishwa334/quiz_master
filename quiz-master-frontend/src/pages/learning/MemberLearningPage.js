import React from "react";
import PageHeader from "../../components/ui/PageHeader";
import LearningBrowser from "../../components/learning/LearningBrowser";
import useLearningHome from "../../components/learning/useLearningHome";
import learningServices from "../../services/learningServices";
import usePageMeta from "../../lib/usePageMeta";

/** Member "Learning": public content plus what your college and departments shared with you. */
const MemberLearningPage = () => {
  usePageMeta("Learning");
  const home = useLearningHome();
  return (
    <div>
      <PageHeader title="Learning" subtitle="Tutorials, blogs and PDF notes from the platform, your college and your departments." />
      <LearningBrowser fetcher={learningServices.feed} storageKey="member-learning" categories={(home && home.categories) || []} showVisibility emptyText="Nothing has been shared with you yet." />
    </div>
  );
};
export default MemberLearningPage;
