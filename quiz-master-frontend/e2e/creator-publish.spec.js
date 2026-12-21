const { test, expect } = require("@playwright/test");
const { loadSeed, signedIn } = require("./helpers/ui");
const { get } = require("./helpers/api");

const seed = loadSeed();

test("a creator publishes a public quiz and a visitor can open its page", async ({ page, browser }) => {
  const quiz = seed.quizzes.creatorDraft;
  await signedIn(page, seed.users.creator);
  await page.goto("/manage/quizzes");
  await page.getByRole("button", { name: `Actions for ${quiz.title}` }).click();
  await page.getByRole("menuitem", { name: `Publish ${quiz.title}` }).click();
  await expect(page.getByText(/published/i).first()).toBeVisible();

  const view = await get(`/api/org/quizzes/${quiz.id}`, seed.users.creator.session.jwtToken);
  expect(view.status).toBe("PUBLISHED");
  expect(view.publicSlug).toBeTruthy();

  const visitor = await browser.newContext();
  const visitorPage = await visitor.newPage();
  await visitorPage.goto(`/quiz/${view.publicSlug}`);
  await expect(visitorPage.getByRole("heading", { name: new RegExp(quiz.title) })).toBeVisible();
  await visitor.close();
});
