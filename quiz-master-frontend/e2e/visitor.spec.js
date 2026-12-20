const { test } = require("@playwright/test");
const { visitorSignsUp } = require("./helpers/journeys");

test("a visitor opens the landing page and signs up", async ({ page }) => {
  await visitorSignsUp(page);
});
