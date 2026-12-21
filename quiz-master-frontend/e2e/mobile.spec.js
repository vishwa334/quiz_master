// Three journeys again on a phone-sized screen (375 px wide).
const { test, expect } = require("@playwright/test");
const { loadSeed } = require("./helpers/ui");
const { studentTakesQuiz, collegeAdminAddsMember, visitorSignsUp } = require("./helpers/journeys");

const seed = loadSeed();
test.use({ viewport: { width: 375, height: 812 }, hasTouch: true });

test.describe("375 px", () => {
  test("a student takes a quiz with every question type", async ({ page }) => {
    await studentTakesQuiz(page, seed);
    await expect(page.getByRole("heading", { name: "Quiz submitted" })).toBeVisible();
  });

  test("a college administrator adds a person", async ({ page }) => {
    await collegeAdminAddsMember(page, seed);
  });

  test("a visitor opens the landing page and signs up without sideways scrolling", async ({ page }) => {
    await visitorSignsUp(page);
    const overflow = await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
    expect(overflow).toBeLessThanOrEqual(1);
  });
});
