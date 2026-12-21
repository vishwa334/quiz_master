import React, { useEffect, useState } from "react";
import { useDispatch } from "react-redux";
import { useNavigate } from "react-router-dom";
import swal from "sweetalert";
import { deleteQuestion, fetchQuestionsByQuiz } from "../../../actions/questionsActions";
import * as questionsConstants from "../../../constants/questionsConstants";
import PageHeader from "../../../components/ui/PageHeader";
import Button from "../../../components/ui/Button";
import ActionMenu from "../../../components/ui/ActionMenu";
import CollectionView from "../../../components/ui/CollectionView";
import usePageMeta from "../../../lib/usePageMeta";

const AdminQuestionsPage = () => {
  usePageMeta("Questions");
  const navigate = useNavigate();
  const dispatch = useDispatch();
  const urlParams = new URLSearchParams(window.location.search);
  const quizId = urlParams.get("quizId");
  const quizTitle = urlParams.get("quizTitle");
  const token = JSON.parse(localStorage.getItem("jwtToken"));

  const [questions, setQuestions] = useState(null);

  useEffect(() => {
    if (!localStorage.getItem("jwtToken")) navigate("/");
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  useEffect(() => {
    fetchQuestionsByQuiz(dispatch, quizId, token).then((data) => setQuestions(data.payload));
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const deleteQuestionHandler = (ques) => {
    swal({
      title: "Are you sure?",
      text: "Once deleted, you will not be able to recover this question!",
      icon: "warning",
      buttons: true,
      dangerMode: true,
    }).then((willDelete) => {
      if (willDelete) {
        deleteQuestion(dispatch, ques.quesId, token).then((data) => {
          if (data.type === questionsConstants.DELETE_QUESTION_SUCCESS) {
            setQuestions((old) => (old || []).filter((q) => q.quesId !== ques.quesId));
            swal("Question Deleted!", `Question with id ${ques.quesId}, succesfully deleted`, "success");
          } else {
            swal("Question Not Deleted!", `Question with id ${ques.quesId} not deleted`, "error");
          }
        });
      } else {
        swal(`Question with id ${ques.quesId} is safe`);
      }
    });
  };

  const list = Array.isArray(questions) ? questions : [];
  const numberOf = (q) => list.findIndex((x) => x.quesId === q.quesId) + 1;
  const columns = [
    { key: "content", header: "Question", render: (q) => <span className="font-semibold">{numberOf(q)}. {q.content}</span> },
    {
      key: "options", header: "Options",
      render: (q) => (
        <ol className="list-[upper-alpha] pl-5">
          {["option1", "option2", "option3", "option4"].map((o) => <li key={o}>{q[o]}</li>)}
        </ol>
      ),
    },
    { key: "answer", header: "Correct answer", render: (q) => q[q.answer] || "-" },
    {
      key: "actions", header: "Actions",
      render: (q) => (
        <ActionMenu
          label={`Actions for question ${numberOf(q)}`}
          actions={[
            { key: "update", label: "Update", ariaLabel: `Update question ${numberOf(q)}`, onClick: () => navigate(`/adminUpdateQuestion/${q.quesId}/?quizId=${q.quiz.quizId}`) },
            { key: "delete", label: "Delete", danger: true, ariaLabel: `Delete question ${numberOf(q)}`, onClick: () => deleteQuestionHandler(q) },
          ]}
        />
      ),
    },
  ];

  const addButton = <Button onClick={() => navigate(`/adminAddQuestion/?quizId=${quizId}`)}>Add Question</Button>;
  return (
    <div>
      <PageHeader title={`Questions${quizTitle ? ` : ${quizTitle}` : ""}`} subtitle="Questions in this quiz." actions={addButton} />
      <CollectionView
        storageKey="admin-questions"
        caption="Questions"
        columns={columns}
        items={list}
        getKey={(q) => q.quesId}
        loading={questions === null}
        emptyTitle="No questions yet"
        emptyText="Add the first question to this quiz."
        emptyAction={addButton}
      />
    </div>
  );
};

export default AdminQuestionsPage;
