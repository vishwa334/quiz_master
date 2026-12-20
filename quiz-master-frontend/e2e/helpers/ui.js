const fs = require("fs");
const path = require("path");
const { expect } = require("@playwright/test");

const SEED_FILE = path.join(__dirname, "..", ".auth", "seed.json");

/** The data the setup step created (accounts, quizzes). Throws a clear message when the setup did not run. */
function loadSeed() {
  // Read on first use, so the test list (`playwright test --list`) works before the setup has run.
  let data = null;
  const read = () => {
    if (!data) {
      if (!fs.existsSync(SEED_FILE)) throw new Error("e2e/.auth/seed.json is missing: the global setup did not run.");
      data = JSON.parse(fs.readFileSync(SEED_FILE, "utf8"));
    }
    return data;
  };
  return new Proxy({}, { get: (_, key) => read()[key] });
}

/** Starts the page already signed in as `user` (no login screen): puts the session where the web app keeps it. */
async function signedIn(page, user) {
  await page.addInitScript((s) => {
    localStorage.setItem("user", JSON.stringify(s.user));
    localStorage.setItem("jwtToken", JSON.stringify(s.jwtToken));
    localStorage.setItem("memberships", JSON.stringify(s.memberships || []));
    localStorage.setItem("activeOrganisationId", JSON.stringify(s.activeOrganisationId === undefined ? null : s.activeOrganisationId));
    localStorage.setItem("mustChangePassword", JSON.stringify(false));
    localStorage.setItem("emailVerified", JSON.stringify(true));
  }, user.session);
}

/** Signs in through the login screen. */
async function uiLogin(page, username, password) {
  await page.goto("/login");
  await page.getByLabel("Username or email").fill(username);
  await page.getByLabel("Password", { exact: true }).fill(password);
  await page.getByRole("button", { name: "Log in" }).click();
}

/** A pick in the exam window: click the option whose text matches. */
const option = (page, text) => page.getByRole(/** radio or checkbox */ "radio", { name: text }).or(page.getByRole("checkbox", { name: text }));

/**
 * Opens the exam window of a quiz and gets past the start gate. Resolves once the first question is on screen.
 */
async function startExam(page, quiz) {
  await page.goto(`/questions/?quizId=${quiz.id}&quizTitle=${encodeURIComponent(quiz.title)}`);
  await page.getByRole("button", { name: /Enter full screen to begin|Start exam|Resume exam/ }).click();
  await expect(page.getByRole("region").or(page.locator("section[aria-labelledby='exam-question']")).first()).toBeVisible();
}

/** Answers every question of the all-types quiz in order and submits. Questions are not shuffled. */
async function answerAllTypes(page) {
  await option(page, /Paris/).click();
  await page.getByRole("button", { name: /Save & next/ }).click();
  await option(page, /^.?\s*Two/).click();
  await option(page, /^.?\s*Three/).click();
  await page.getByRole("button", { name: /Save & next/ }).click();
  await option(page, /True/).click();
  await page.getByRole("button", { name: /Save & next/ }).click();
  await page.getByLabel("Your answer").fill("H2O");
  await page.getByRole("button", { name: /Save & next/ }).click();
  await page.getByLabel("Your answer").fill("Plants turn light, water and carbon dioxide into sugar and oxygen. This also gives us oxygen to breathe.");
  await page.getByRole("button", { name: /Save & review/ }).click();
  await page.getByRole("button", { name: "Submit quiz" }).click();
  await expect(page.getByRole("heading", { name: "Quiz submitted" })).toBeVisible();
}

/** Unique-enough suffix for people created inside a test. */
const unique = () => `${Date.now().toString(36)}${Math.floor(Math.random() * 1000)}`;

module.exports = { loadSeed, signedIn, uiLogin, option, startExam, answerAllTypes, unique };
