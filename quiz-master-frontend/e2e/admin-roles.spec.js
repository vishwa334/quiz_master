const { test, expect } = require("@playwright/test");
const { loadSeed, signedIn } = require("./helpers/ui");

const seed = loadSeed();

async function openRoleEditor(page, username) {
  await page.goto("/admin/users");
  await page.getByLabel("Search name, username or email").fill(username);
  await page.getByRole("button", { name: `Actions for ${username}` }).click();
  await page.getByRole("menuitem", { name: `Change platform role of ${username}` }).click();
  return page.getByRole("dialog");
}

test("an administrator cannot remove their own administrator role, but can promote and demote someone else", async ({ page }) => {
  await signedIn(page, seed.users.platformAdmin);

  // The own-admin safeguard.
  const own = seed.users.platformAdmin.username;
  let dialog = await openRoleEditor(page, own);
  await dialog.getByRole("checkbox", { name: /Platform administrator/ }).uncheck();
  await dialog.getByLabel("Reason").fill("Trying to remove my own role.");
  await dialog.getByRole("button", { name: "Remove administrator" }).click();
  await expect(dialog.getByRole("alert")).toContainText("You cannot remove your own administrator role");
  await dialog.getByRole("button", { name: "Cancel" }).click();

  // Promote another person, then take it back.
  const other = seed.users.buyer.username;
  dialog = await openRoleEditor(page, other);
  await dialog.getByRole("checkbox", { name: /Platform administrator/ }).check();
  await dialog.getByLabel("Reason").fill("End-to-end check: promote.");
  await dialog.getByRole("button", { name: "Make administrator" }).click();
  await expect(page.getByText(/is now a platform administrator/)).toBeVisible();

  dialog = await openRoleEditor(page, other);
  await dialog.getByRole("checkbox", { name: /Platform administrator/ }).uncheck();
  await dialog.getByLabel("Reason").fill("End-to-end check: demote.");
  await dialog.getByRole("button", { name: "Remove administrator" }).click();
  await expect(page.getByText(/is now a regular member/)).toBeVisible();
});
