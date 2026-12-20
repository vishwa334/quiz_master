const { test, expect } = require("@playwright/test");
const { loadSeed, uiLogin } = require("./helpers/ui");

const seed = loadSeed();
const ROLES = [
  ["college administrator", "collegeAdmin", /\/college\/dashboard/],
  ["teacher", "teacher", /\/teacher\/students/],
  ["student", "student", /\/student\/dashboard/],
  ["platform administrator", "platformAdmin", /\/admin\/dashboard/],
];

test.describe("login per role", () => {
  for (const [label, key, landing] of ROLES) {
    test(`a ${label} signs in and lands on their own home`, async ({ page }) => {
      await uiLogin(page, seed.users[key].username, seed.users[key].password);
      await expect(page).toHaveURL(landing);
    });
  }

  test("a creator signs in and leaves the login screen", async ({ page }) => {
    await uiLogin(page, seed.users.creator.username, seed.users.creator.password);
    await expect(page).not.toHaveURL(/\/login/);
    await expect(page.getByRole("link", { name: /Log in/ })).toHaveCount(0);
  });

  test("a wrong password shows a plain message and stays on the login screen", async ({ page }) => {
    await uiLogin(page, seed.users.student.username, "Wrong-password-1");
    await expect(page.getByRole("alert")).toContainText("Wrong username, email or password");
    await expect(page).toHaveURL(/\/login/);
  });

  test("a student cannot open a platform administrator screen", async ({ page }) => {
    await uiLogin(page, seed.users.student.username, seed.users.student.password);
    await expect(page).toHaveURL(/\/student\/dashboard/);
    await page.goto("/admin/users");
    await expect(page).not.toHaveURL(/\/admin\/users/);
  });
});
