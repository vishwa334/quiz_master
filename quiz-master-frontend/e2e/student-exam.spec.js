const { test, expect } = require("@playwright/test");
const { loadSeed, signedIn, startExam, answerAllTypes } = require("./helpers/ui");
const { get, put, post } = require("./helpers/api");

const seed = loadSeed();

test("a student takes a quiz with every question type, then sees the result card once it is marked and published", async ({ page }) => {
  await signedIn(page, seed.users.student);
  await startExam(page, seed.quizzes.allTypes);
  await answerAllTypes(page);

  // The descriptive answer needs a teacher: staff mark it and publish, through the API (the teacher journey covers the screens).
  const teacher = seed.users.teacher.session.jwtToken;
  const mine = await get("/api/me/attempts?limit=50", seed.users.student.session.jwtToken);
  const attempt = mine.items.find((a) => a.quizId === seed.quizzes.allTypes.id);
  expect(attempt).toBeTruthy();
  const detail = await get(`/api/org/attempts/${attempt.id}`, teacher);
  const descriptive = detail.answers.find((a) => a.type === "DESCRIPTIVE");
  await put(`/api/org/attempts/${attempt.id}/answers/${descriptive.questionId}/evaluation`, teacher, { awardedMarks: 4, comment: "Good answer." });
  await post(`/api/org/quizzes/${seed.quizzes.allTypes.id}/results/publish`, teacher, { attemptIds: [attempt.id] });

  await page.goto(`/results/${attempt.id}`);
  const card = page.getByRole("article", { name: "Result card" });
  await expect(card).toBeVisible();
  await expect(card).toContainText(seed.quizzes.allTypes.title);
  await expect(card.getByRole("region", { name: "Score" })).toBeVisible();
});
