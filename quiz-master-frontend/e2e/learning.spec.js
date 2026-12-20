const { test, expect } = require("@playwright/test");
const { loadSeed, signedIn } = require("./helpers/ui");
const { get } = require("./helpers/api");

const seed = loadSeed();

test("a creator submits a tutorial, the administrator approves it, and anyone can read it", async ({ page, browser }) => {
  const item = seed.learning;
  await signedIn(page, seed.users.creator);
  await page.goto(`/studio/learning/${item.id}`);
  await page.getByRole("button", { name: "Submit for review" }).click();
  await expect(page.getByText("Submitted for review.")).toBeVisible();

  const adminContext = await browser.newContext();
  const adminPage = await adminContext.newPage();
  await signedIn(adminPage, seed.users.platformAdmin);
  await adminPage.goto("/admin/learning/review");
  await adminPage.getByRole("button", { name: `Actions for ${item.title}` }).click();
  await adminPage.getByRole("menuitem", { name: "Approve" }).click();
  await expect(adminPage.getByText("Approved and published.")).toBeVisible();
  await adminContext.close();

  const published = await get(`/api/learning/items/${item.id}`, seed.users.creator.session.jwtToken);
  expect(published.status).toBe("PUBLISHED");

  const visitor = await browser.newContext();
  const visitorPage = await visitor.newPage();
  await visitorPage.goto(`/learn/tutorial/${published.slug}`);
  await expect(visitorPage.getByRole("heading", { name: item.title })).toBeVisible();
  await visitor.close();
});
