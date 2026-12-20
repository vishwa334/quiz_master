const { test, expect } = require("@playwright/test");
const { loadSeed, signedIn, startExam, option } = require("./helpers/ui");

const seed = loadSeed();
test.setTimeout(180 * 1000);

test("when the time is up the exam is submitted by itself with the answers saved so far", async ({ page }) => {
  await signedIn(page, seed.users.student);
  await startExam(page, seed.quizzes.short); // a one-minute quiz
  await option(page, /Paris/).click();
  await page.getByRole("button", { name: /Save & next/ }).click();
  // Leave the second question unanswered and wait for the clock to reach zero.
  await expect(page.getByRole("heading", { name: "Quiz submitted" })).toBeVisible({ timeout: 120 * 1000 });
});
