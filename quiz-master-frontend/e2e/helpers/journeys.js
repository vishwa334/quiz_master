// Journeys that run both at desktop width and at 375 px (see mobile.spec.js).
const { expect } = require("@playwright/test");
const { signedIn, startExam, answerAllTypes, unique } = require("./ui");

/** A student takes the all-types quiz and reaches the "submitted" screen. */
async function studentTakesQuiz(page, seed) {
  await signedIn(page, seed.users.student);
  await startExam(page, seed.quizzes.allTypes);
  await answerAllTypes(page);
}

/** The college admin adds a teacher; the one-time temporary password is shown and the person appears in the list. */
async function collegeAdminAddsMember(page, seed) {
  await signedIn(page, seed.users.collegeAdmin);
  await page.goto("/college/members");
  await page.getByRole("button", { name: "Add person" }).click();
  const dialog = page.getByRole("dialog");
  const id = unique();
  await dialog.getByLabel("Role").selectOption("TEACHER");
  await dialog.getByLabel("First name").fill("Tess");
  await dialog.getByLabel("Last name").fill(`Added${id}`);
  await dialog.getByLabel("Email").fill(`e2e.added.${id}@example.com`);
  await dialog.getByLabel("Username").fill(`e2eadded${id}`);
  await dialog.getByLabel(/E2E Dept/).check();
  await dialog.getByRole("button", { name: "Add person" }).click();
  await expect(page.getByRole("heading", { name: "Temporary password" })).toBeVisible();
  await expect(page.getByText(`e2eadded${id}`).first()).toBeVisible();
  await page.getByRole("button", { name: "I have saved it" }).click();
  await expect(page.getByRole("heading", { name: "Temporary password" })).toBeHidden();
}

/** A visitor opens the landing page and signs up; the new account lands signed in. */
async function visitorSignsUp(page) {
  await page.goto("/");
  await expect(page.getByRole("heading", { level: 1 })).toBeVisible();
  const menu = page.getByRole("button", { name: "Open menu" });
  if (await menu.isVisible()) await menu.click(); // phone width: the links are in the menu
  await page.locator('a[href^="/register"]:visible').first().click();
  await expect(page).toHaveURL(/\/register/);
  const id = unique();
  await page.getByLabel("First name").fill("Vera");
  await page.getByLabel("Last name").fill(`Visitor${id}`);
  await page.getByLabel("Email").fill(`e2e.visitor.${id}@example.com`);
  await page.getByLabel("Username").fill(`e2evisitor${id}`);
  await page.getByLabel(/^Password/).fill(`Vv1!${id}abcd`);
  await page.getByLabel("Confirm password").fill(`Vv1!${id}abcd`);
  await page.getByRole("button", { name: "Create account" }).click();
  await expect(page).not.toHaveURL(/\/register/);
}

module.exports = { studentTakesQuiz, collegeAdminAddsMember, visitorSignsUp };
