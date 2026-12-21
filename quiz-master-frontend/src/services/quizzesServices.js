import axios from "axios";

const fetchQuizzes = async (token, catId) => {
  try {
    const config = {
      headers: { Authorization: `Bearer ${token}` },
    };

    let quizzes = null;
    if (catId === null) {
      const { data } = await axios.get("/api/quiz/", config);
      quizzes = data;
    } else {
      const { data } = await axios.get(`/api/quiz/?catId=${catId}`, config);
      quizzes = data;
    }
    return quizzes;
  } catch (error) {
    console.error(
      "quizzesServices:fetchQuizzes() Error: ",
      error.response.statusText
    );
    return error.response.statusText;
  }
};

const addQuiz = async (quiz, token) => {
  try {
    const config = {
      headers: { Authorization: `Bearer ${token}` },
    };
    const { data } = await axios.post("/api/quiz/", quiz, config);
    return { data: data, isAdded: true, error: null };
  } catch (error) {
    console.error(
      "quizzesServices:addQuiz()  Error: ",
      error.response.statusText
    );
    return { data: null, isAdded: false, error: error.response.statusText };
  }
};

const deleteQuiz = async (quizId, token) => {
  try {
    const config = {
      headers: { Authorization: `Bearer ${token}` },
    };
    await axios.delete(`/api/quiz/${quizId}`, config);
    return {
      isDeleted: true,
      error: null,
    };
  } catch (error) {
    console.error(
      "quizzesServices:deleteQuiz()  Error: ",
      error.response.statusText
    );
    return {
      isDeleted: false,
      error: error.response.statusText,
    };
  }
};

const updateQuiz = async (quiz, token) => {
  try {
    const config = {
      headers: { Authorization: `Bearer ${token}` },
    };
    const { data } = await axios.put(`/api/quiz/${quiz.quizId}`, quiz, config);
    return {
      data: data,
      isUpdated: true,
      error: null,
    };
  } catch (error) {
    console.error(
      "quizzesServices:updateQuiz()  Error: ",
      error.response.statusText
    );
    return {
      data: null,
      isUpdated: false,
      error: error.response.statusText,
      // the server's own explanation (for example QUIZ_HAS_ATTEMPTS), shown to the person instead of a bare status
      message: error.response.data && error.response.data.error ? error.response.data.error.message : null,
    };
  }
};

const quizzesService = { fetchQuizzes, addQuiz, deleteQuiz, updateQuiz };
export default quizzesService;
