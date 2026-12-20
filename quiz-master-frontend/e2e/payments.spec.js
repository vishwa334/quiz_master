const { test, expect } = require("@playwright/test");
const { loadSeed, signedIn } = require("./helpers/ui");
const { get } = require("./helpers/api");

const seed = loadSeed();

test.describe.serial("demo payment and refund", () => {
  test("a buyer pays for a quiz with the demo gateway and asks for a refund", async ({ page, request }) => {
    const config = await request.get(`${process.env.E2E_API_URL || "http://localhost:8081"}/api/public/payments/config`);
    test.skip(!(await config.json()).demo, "The server is not using the demo payment gateway.");
    const quiz = seed.quizzes.paid;
    await signedIn(page, seed.users.buyer);
    await page.goto(`/quiz/${quiz.slug}`);
    await page.getByRole("button", { name: "Purchase (demo)" }).click();
    await page.getByRole("dialog").getByRole("button", { name: "Pay (demo)" }).click();
    await expect(page).toHaveURL(/\/payments\/.+\/return/);

    await page.goto("/my-purchases");
    await expect(page.getByText(quiz.title).first()).toBeVisible();
    await page.getByRole("button", { name: `Actions for the purchase of ${quiz.title}` }).click();
    await page.getByRole("menuitem", { name: `Request refund for ${quiz.title}` }).click();
    const dialog = page.getByRole("dialog");
    await dialog.getByRole("textbox").fill("The quiz was not what I expected.");
    await dialog.getByRole("button", { name: "Send request" }).click();
    await expect(page.getByText("Refund request sent.")).toBeVisible();
  });

  test("the platform administrator approves the refund request", async ({ page }) => {
    const quiz = seed.quizzes.paid;
    await signedIn(page, seed.users.platformAdmin);
    await page.goto("/admin/refunds");
    await page.getByRole("button", { name: `Actions for the refund of ${quiz.title}` }).click();
    await page.getByRole("menuitem", { name: `Approve refund for ${quiz.title}` }).click();
    await page.getByRole("dialog").getByRole("button", { name: "Refund", exact: true }).click();
    await expect(page.getByText(/refund/i).first()).toBeVisible();
    // The refund is paid out by the server a moment after the approval.
    await expect.poll(async () => {
      const mine = await get("/api/me/payments?limit=20", seed.users.buyer.session.jwtToken);
      const payment = mine.items.find((p) => p.quizId === quiz.id);
      return payment.refunds && payment.refunds[0] ? payment.refunds[0].status : "NONE";
    }, { timeout: 30000 }).toMatch(/APPROVED|PROCESSED/);
  });
});
