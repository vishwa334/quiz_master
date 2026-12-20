const { test, expect } = require("@playwright/test");
const { loadSeed, signedIn } = require("./helpers/ui");
const { get } = require("./helpers/api");

const seed = loadSeed();

test.describe("reports", () => {
  test("filters live in the address and come back after a reload; CSV export downloads a file", async ({ page }) => {
    const token = seed.users.collegeAdmin.session.jwtToken;
    const catalog = await get("/api/reports", token);
    const report = catalog.find((r) => (r.filters || []).includes("quizId")) || catalog[0];
    await signedIn(page, seed.users.collegeAdmin);
    await page.goto(`/reports/${report.key}`);
    await expect(page.getByRole("heading", { name: report.title })).toBeVisible();

    if ((report.filters || []).includes("quizId")) {
      const quiz = seed.quizzes.allTypes;
      const picker = page.getByRole("combobox", { name: "Quiz" });
      await picker.click();
      await page.getByRole("option", { name: new RegExp(quiz.title) }).click();
      await expect(page).toHaveURL(new RegExp(`quizId=${quiz.id}`));
      await page.reload();
      await expect(page.getByRole("combobox", { name: "Quiz" })).toHaveValue(quiz.title);
      await page.goBack();
    }

    const download = page.waitForEvent("download");
    await page.getByRole("button", { name: "Export report" }).click();
    await page.getByRole("menuitem", { name: "Export as CSV" }).click();
    expect((await download).suggestedFilename()).toMatch(/\.csv$/);
  });

  // The background path needs the server started with APP_EXPORTS_DIRECT_MAX_ROWS=0 (every export is prepared in the background).
  test("a background export appears in My exports", async ({ page }) => {
    test.skip(process.env.E2E_BACKGROUND_EXPORT !== "1", "Start the server with APP_EXPORTS_DIRECT_MAX_ROWS=0 and set E2E_BACKGROUND_EXPORT=1.");
    const catalog = await get("/api/reports", seed.users.collegeAdmin.session.jwtToken);
    const report = catalog[0];
    await signedIn(page, seed.users.collegeAdmin);
    await page.goto(`/reports/${report.key}`);
    await page.getByRole("button", { name: "Export report" }).click();
    await page.getByRole("menuitem", { name: "Export as CSV" }).click();
    await expect(page.getByRole("status")).toContainText("being prepared");
    await page.getByRole("link", { name: "Open My exports" }).first().click();
    await expect(page).toHaveURL(/\/exports/);
    await expect(page.getByText(report.title).first()).toBeVisible();
  });
});
