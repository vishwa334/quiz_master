import { get, post, put, del } from "./apiClient";

// Phase 16.5: these four calls now go through the shared apiClient (bearer token added there, so the signed layer of 16.6 covers them too).
// The return shapes, the console messages and the "failure becomes a value" behaviour are the same as before.
const statusText = (error) => (error && error.response ? error.response.statusText : undefined);

const fetchQuestionsByQuiz = async (quizId) => {
  try {
    return await get("/api/question/", { quizId });
  } catch (error) {
    console.error("questionsServices:fetchQuestionsByQuiz() Error: ", statusText(error));
    return statusText(error);
  }
};

const addQuestion = async (question) => {
  try {
    const data = await post("/api/question/", question);
    return { data: data, isAdded: true, error: null };
  } catch (error) {
    console.error("questionsServices:addQuestion()  Error: ", statusText(error));
    return { data: null, isAdded: false, error: statusText(error) };
  }
};

const deleteQuestion = async (quesId) => {
  try {
    await del(`/api/question/${quesId}`);
    return {
      isDeleted: true,
      error: null,
    };
  } catch (error) {
    console.error("questionsServices:deleteQuestion() Error: ", statusText(error));
    return {
      isDeleted: false,
      error: statusText(error),
    };
  }
};

const updateQuestion = async (question) => {
  try {
    const data = await put(`/api/question/${question.quesId}`, question);
    return {
      data: data,
      isUpdated: true,
      error: null,
    };
  } catch (error) {
    console.error("questionsServices:updateQuestion() Error: ", statusText(error));
    return {
      data: null,
      isUpdated: false,
      error: statusText(error),
    };
  }
};

const questionsServices = {
  fetchQuestionsByQuiz,
  addQuestion,
  deleteQuestion,
  updateQuestion,
};
export default questionsServices;
