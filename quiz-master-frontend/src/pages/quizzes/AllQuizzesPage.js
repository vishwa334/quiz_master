import React from "react";
import PageHeader from "../../components/ui/PageHeader";
import StaffQuizList from "../../components/quiz/StaffQuizList";
import quizManageServices from "../../services/quizManageServices";
import usePageMeta from "../../lib/usePageMeta";

/** Platform admin: every quiz of every organisation, read-only, with the owner. */
const AllQuizzesPage = () => {
  usePageMeta("All quizzes");
  return (
    <div>
      <PageHeader title="All quizzes" subtitle="Every quiz across the platform, colleges and creators. Read-only." />
      <StaffQuizList fetcher={quizManageServices.adminListQuizzes} storageKey="all-quizzes" readOnly showOwner />
    </div>
  );
};
export default AllQuizzesPage;
