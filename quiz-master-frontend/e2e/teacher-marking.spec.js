const { test, expect } = require("@playwright/test");
const { loadSeed, signedIn } = require("./helpers/ui");
const { get, post, put } = require("./helpers/api");

const seed = loadSeed();

/** A finished attempt of the student on the marking quiz, made through the API so this journey starts at the teacher's screen. */
async function finishedAttempt() {
  const token = seed.users.student.session.jwtToken;
  const attempt = await post("/api/attempts", token, { quizId: seed.quizzes.marking.id });
  for (const q of attempt.questions) {
    if (q.type === "DESCRIPTIVE") await put(`/api/attempts/${attempt.id}/answers/${q.id}`, token, { textAnswer: "Plants make sugar from light, water and air." });
    else await put(`/api/attempts/${attempt.id}/answers/${q.id}`, token, { selectedOptionIds: [q.options[0].id] });
  }
  await post(`/api/attempts/${attempt.id}/submit`, token);
  return attempt.id;
}

test("a teacher marks a descriptive answer and publishes the result", async ({ page }) => {
  const attemptId = await finishedAttempt();
  await signedIn(page, seed.users.teacher);
  await page.goto(`/manage/attempts/${attemptId}`);
  const form = page.getByRole("form", { name: /Marking for question/ });
  await expect(form).toBeVisible();
  await form.getByLabel(/Marks \(0 to/).fill("4");
  await form.getByLabel(/Comment for the student/).fill("Clear and correct.");
  await form.getByRole("button", { name: "Save marks" }).click();
  await expect(page.getByText("Marks saved.")).toBeVisible();

  await page.getByRole("button", { name: "Publish this result" }).click();
  await page.getByRole("dialog").getByRole("button", { name: "Publish", exact: true }).click();
  await expect(page.getByText(/published/i).first()).toBeVisible();

  // The student can now open the result card.
  const mine = await get("/api/me/attempts?limit=50", seed.users.student.session.jwtToken);
  expect(mine.items.find((a) => a.id === attemptId).resultState).toBe("PUBLISHED");
});
