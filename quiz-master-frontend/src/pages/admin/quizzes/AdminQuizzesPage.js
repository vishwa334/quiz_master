import React, { useEffect, useState } from "react";
import { useNavigate } from "react-router-dom";
import { useDispatch, useSelector } from "react-redux";
import { deleteQuiz, fetchQuizzes } from "../../../actions/quizzesActions";
import * as quizzesConstants from "../../../constants/quizzesConstants";
import swal from "sweetalert";
import PageHeader from "../../../components/ui/PageHeader";
import Button from "../../../components/ui/Button";
import Badge from "../../../components/ui/Badge";
import ActionMenu from "../../../components/ui/ActionMenu";
import CollectionView from "../../../components/ui/CollectionView";
import QuizCard, { quizFigures } from "../../../components/ui/QuizCard";
import usePageMeta from "../../../lib/usePageMeta";
import { plural } from "../../../lib/plural";

const AdminQuizzesPage = () => {
  usePageMeta("Quizzes");
  const navigate = useNavigate();
  const dispatch = useDispatch();
  const urlParams = new URLSearchParams(window.location.search);
  const catId = urlParams.get("catId");
  const token = JSON.parse(localStorage.getItem("jwtToken"));

  const quizzesReducer = useSelector((state) => state.quizzesReducer);
  const [quizzes, setQuizzes] = useState(quizzesReducer.quizzes);
  const [loading, setLoading] = useState(false);

  const deleteQuizHandler = (quiz) => {
    swal({
      title: "Are you sure?",
      text: "Once deleted, you will not be able to recover this quiz!",
      icon: "warning",
      buttons: true,
      dangerMode: true,
    }).then((willDelete) => {
      if (willDelete) {
        deleteQuiz(dispatch, quiz.quizId, token).then((data) => {
          if (data.type === quizzesConstants.DELETE_QUIZ_SUCCESS) {
            setQuizzes((old) => (old || []).filter((x) => x.quizId !== quiz.quizId));
            swal("Quiz Deleted!", `${quiz.title} succesfully deleted`, "success");
          } else {
            swal("Quiz Not Deleted!", `${quiz.title} not deleted`, "error");
          }
        });
      } else {
        swal(`${quiz.title} is safe`);
      }
    });
  };

  useEffect(() => {
    if (quizzes.length === 0) {
      setLoading(true);
      fetchQuizzes(dispatch, token).then((data) => {
        setQuizzes(data.payload);
        setLoading(false);
      });
    }
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  useEffect(() => {
    if (!localStorage.getItem("jwtToken")) navigate("/");
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const actionsFor = (quiz) => [
    { key: "questions", label: "Questions", ariaLabel: `Questions of ${quiz.title}`, onClick: () => navigate(`/adminQuestions/?quizId=${quiz.quizId}&quizTitle=${quiz.title}`) },
    { key: "builder", label: "Open in the new quiz builder", ariaLabel: `Open ${quiz.title} in the new quiz builder`, onClick: () => navigate(`/manage/quizzes/${quiz.quizId}`) },
    { key: "update", label: "Update", ariaLabel: `Update ${quiz.title}`, onClick: () => navigate(`/adminUpdateQuiz/${quiz.quizId}`) },
    { key: "delete", label: "Delete", danger: true, ariaLabel: `Delete ${quiz.title}`, onClick: () => deleteQuizHandler(quiz) },
  ];

  const columns = [
    { key: "title", header: "Quiz", render: (q) => <span className="font-semibold">{q.title}</span> },
    { key: "category", header: "Category", render: (q) => (q.category ? <Badge tone="primary">{q.category.title}</Badge> : "-") },
    { key: "questions", header: "Questions", render: (q) => plural(quizFigures(q).questions, "question") },
    { key: "marks", header: "Marks", render: (q) => plural(quizFigures(q).marks, "mark") },
    { key: "actions", header: "Actions", render: (q) => <ActionMenu label={`Actions for ${q.title}`} actions={actionsFor(q)} /> },
  ];

  const shown = (quizzes || []).filter((q) => catId == null || (q.category && String(q.category.catId) === catId));
  const addButton = <Button onClick={() => navigate("/adminAddQuiz")}>Add Quiz</Button>;
  return (
    <div>
      <PageHeader title="Quizzes" subtitle="Create, update and manage quizzes." actions={addButton} />
      <CollectionView
        storageKey="admin-quizzes"
        caption="Quizzes"
        columns={columns}
        items={shown}
        getKey={(q) => q.quizId}
        renderCard={(q) => <QuizCard quiz={q} actions={actionsFor(q)} />}
        loading={loading || !quizzes}
        emptyTitle="No quizzes are present"
        emptyText="Try adding some quizzes."
        emptyAction={addButton}
      />
    </div>
  );
};

export default AdminQuizzesPage;
