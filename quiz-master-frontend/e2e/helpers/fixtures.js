// Question and quiz fixtures used by the setup step and by journeys that need a fresh attempt.
const { post, put } = require("./api");

const QUESTIONS = {
  single: { type: "SINGLE_CHOICE", content: "What is the capital of France?", marks: 2, options: [{ text: "Paris", correct: true }, { text: "Rome", correct: false }, { text: "Madrid", correct: false }, { text: "Berlin", correct: false }] },
  multiple: { type: "MULTIPLE_CHOICE", content: "Which of these numbers are prime?", marks: 2, options: [{ text: "Two", correct: true }, { text: "Three", correct: true }, { text: "Four", correct: false }, { text: "Six", correct: false }] },
  trueFalse: { type: "TRUE_FALSE", content: "The sun is a star.", marks: 1, options: [{ text: "True", correct: true }, { text: "False", correct: false }] },
  short: { type: "SHORT_ANSWER", content: "Write the chemical symbol for water.", marks: 2, acceptedAnswers: [{ answer: "H2O", caseSensitive: false }] },
  descriptive: { type: "DESCRIPTIVE", content: "Explain photosynthesis in two sentences.", marks: 5 },
};

/**
 * Creates a quiz with new questions, publishes it and (for a college quiz) gives it to a department.
 * `token` is the staff or creator token of the workspace that owns the quiz.
 */
async function makeQuiz(token, { title, questions, durationMinutes = 30, visibility = "ORGANISATION", pricePaise = 0, departmentId = null, publish = true, categoryId = null }) {
  const quiz = await post("/api/org/quizzes", token, {
    title, description: "Created by the end-to-end tests.", instructions: "Answer every question.", difficulty: "EASY", visibility,
    durationMinutes, maxAttempts: 5, passMarks: 1, negativeMarking: false, shuffleQuestions: false, shuffleOptions: false,
    pricePaise, currency: "INR", categoryId, reviewMode: "FULL", holdResults: false, showGrades: true,
  });
  for (const q of questions) await post(`/api/org/quizzes/${quiz.id}/questions/new`, token, { ...q, categoryId });
  if (publish) await post(`/api/org/quizzes/${quiz.id}/publish`, token);
  if (departmentId) await post(`/api/org/quizzes/${quiz.id}/assignments`, token, { departmentIds: [departmentId] });
  return { id: quiz.id, title, slug: quiz.publicSlug || quiz.slug };
}

module.exports = { QUESTIONS, makeQuiz, put };
