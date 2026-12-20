const { test } = require("@playwright/test");
const { loadSeed } = require("./helpers/ui");
const { collegeAdminAddsMember } = require("./helpers/journeys");

const seed = loadSeed();

test("a college administrator adds a teacher and sees the temporary password once", async ({ page }) => {
  await collegeAdminAddsMember(page, seed);
});
