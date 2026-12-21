import React from "react";
import PageHeader from "../../components/ui/PageHeader";
import Button from "../../components/ui/Button";
import StaffQuizList from "../../components/quiz/StaffQuizList";
import quizManageServices from "../../services/quizManageServices";
import usePageMeta from "../../lib/usePageMeta";

/** Staff: the quizzes of my workspace (college, creator workspace or the platform), with the quiz state machine actions. */
const QuizzesPage = () => {
  usePageMeta("Quizzes");
  const create = <Button to="/manage/quizzes/new">New quiz</Button>;
  return (
    <div>
      <PageHeader
        title="Quizzes"
        subtitle="Build, publish and manage your quizzes."
        actions={<><Button variant="secondary" to="/manage/questions">Question bank</Button>{create}</>}
      />
      <StaffQuizList fetcher={quizManageServices.listQuizzes} storageKey="staff-quizzes" emptyAction={create} />
    </div>
  );
};
export default QuizzesPage;
