const { test, expect } = require("@playwright/test");
const { loadSeed, signedIn } = require("./helpers/ui");

const { put } = require("./helpers/api");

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

  // The own-admin safeguard: the screen offers no role action on your own row, and the server refuses it too.
  const own = seed.users.platformAdmin.username;
  await page.goto("/admin/users");
  await page.getByLabel("Search name, username or email").fill(own);
  const ownRow = page.getByRole("row", { name: new RegExp(own) });
  await expect(ownRow).toContainText("You");
  await expect(ownRow.getByRole("button", { name: /Actions for/ })).toHaveCount(0);
  await expect(put(`/api/admin/users/${seed.users.platformAdmin.userId}/platform-roles`, seed.users.platformAdmin.session.jwtToken, { roles: ["USER"], reason: "Trying to remove my own role." }))
    .rejects.toThrow(/CANNOT_REMOVE_OWN_ADMIN/);

  // Promote another person, then take it back.
  const other = seed.users.buyer.username;
  let dialog = await openRoleEditor(page, other);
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
