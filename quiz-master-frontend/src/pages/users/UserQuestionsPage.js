import React, { useCallback, useEffect, useRef, useState } from "react";
import "./UserQuestionsPage.css";
import { useDispatch } from "react-redux";
import { useNavigate } from "react-router-dom";
import { Button } from "react-bootstrap";
import { fetchQuestionsByQuiz } from "../../actions/questionsActions";
import Question from "../../components/Question";
import Loader from "../../components/Loader";
import swal from "sweetalert";
import * as quizResultConstants from "../../constants/quizResultConstants";
import { submitQuiz } from "../../actions/quizResultActions";

// Unchanged business rule: 2 minutes per question. Moves to quiz settings in roadmap Phase 6/8.
const SECONDS_PER_QUESTION = 2 * 60;

const pad2 = (n) => String(n).padStart(2, "0");

const UserQuestionsPage = () => {
  const navigate = useNavigate();
  const dispatch = useDispatch();
  const urlParams = new URLSearchParams(window.location.search);
  const quizId = urlParams.get("quizId");
  const quizTitle = urlParams.get("quizTitle");
  const token = JSON.parse(localStorage.getItem("jwtToken"));
  const user = JSON.parse(localStorage.getItem("user"));
  const userId = user ? user.userId : null;

  const [questions, setQuestions] = useState(null);
  const [timeRemaining, setTimeRemaining] = useState(null); // null = timer not started
  const submittedRef = useRef(false);

  const sendSubmission = useCallback(() => {
    if (submittedRef.current) return;
    submittedRef.current = true;
    const answers = JSON.parse(localStorage.getItem("answers")) || {};
    submitQuiz(dispatch, userId, quizId, answers, token).then((data) => {
      if (data.type === quizResultConstants.ADD_QUIZ_RESULT_SUCCESS) {
        localStorage.removeItem("answers");
        swal(
          "Quiz Submitted!",
          `You scored ${data.payload.totalObtainedMarks} marks in ${quizTitle} quiz.`,
          "success"
        );
        navigate("/quizResults");
      } else {
        submittedRef.current = false;
        swal(
          "Quiz not Submitted!",
          `${quizTitle} could not be submitted. Please try again.`,
          "error"
        );
      }
    });
  }, [dispatch, userId, quizId, token, quizTitle, navigate]);

  const confirmSubmit = () => {
    swal({
      title: "Are you sure?",
      text: "Once submitted, you will not be able to modify your answers!",
      icon: "warning",
      buttons: true,
      dangerMode: true,
    }).then((willSubmit) => {
      if (willSubmit) sendSubmission();
    });
  };

  useEffect(() => {
    if (!localStorage.getItem("jwtToken")) navigate("/");
  }, [navigate]);

  // Load questions; start with a clean answer sheet so answers from another quiz are never sent.
  useEffect(() => {
    localStorage.removeItem("answers");
    fetchQuestionsByQuiz(dispatch, quizId, token).then((data) => {
      const list = Array.isArray(data.payload) ? data.payload : [];
      setQuestions(list);
      if (list.length > 0) setTimeRemaining(list.length * SECONDS_PER_QUESTION);
    });
  }, [dispatch, quizId, token]);

  // Tick once per second, only after the questions are loaded.
  const timerStarted = timeRemaining !== null;
  useEffect(() => {
    if (!timerStarted) return undefined;
    const id = setInterval(() => {
      setTimeRemaining((prev) => (prev > 0 ? prev - 1 : 0));
    }, 1000);
    return () => clearInterval(id);
  }, [timerStarted]);

  // Auto-submit exactly once when time runs out.
  useEffect(() => {
    if (timerStarted && timeRemaining <= 0) sendSubmission();
  }, [timerStarted, timeRemaining, sendSubmission]);

  return (
    <div className="userQuestionsPage__container">
      <div className="userQuestionsPage__content">
        <h2>{`Questions : ${quizTitle}`}</h2>
        <div className="userQuestionsPage__content--options">
          <Button
            className="userQuestionsPage__content--button"
            onClick={confirmSubmit}
            disabled={!questions || questions.length === 0}
          >
            Submit Quiz
          </Button>
          {timerStarted && (
            <div className="userQuestionsPage__content--spinner">
              <h4 style={{ marginTop: "18px" }} aria-live="polite">
                {`${pad2(Math.floor(timeRemaining / 60))} : ${pad2(timeRemaining % 60)}`}
              </h4>
              Time remaining
            </div>
          )}
        </div>
        {questions === null ? (
          <Loader />
        ) : questions.length === 0 ? (
          <p>This quiz has no questions yet.</p>
        ) : (
          questions.map((q, index) => (
            <Question key={q.quesId} number={index + 1} question={q} />
          ))
        )}
      </div>
    </div>
  );
};

export default UserQuestionsPage;
