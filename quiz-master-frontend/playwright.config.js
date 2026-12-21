// End-to-end tests (Phase 14e). Run with `npm run e2e` while the API (8081) and the web app (3000) are up.
// Needs ADMIN_USERNAME and ADMIN_PASSWORD in the environment: the setup step uses them to create its own test accounts and data.
const { defineConfig, devices } = require("@playwright/test");

module.exports = defineConfig({
  testDir: "./e2e",
  testMatch: /.*\.spec\.js$/,
  globalSetup: require.resolve("./e2e/global-setup.js"),
  timeout: 90 * 1000,
  expect: { timeout: 15 * 1000 },
  fullyParallel: false,
  workers: 1,
  retries: 0,
  reporter: [["list"], ["html", { open: "never" }]],
  use: {
    baseURL: process.env.E2E_BASE_URL || "http://localhost:3000",
    trace: "retain-on-failure",
    screenshot: "only-on-failure",
    actionTimeout: 15 * 1000,
  },
  projects: [{ name: "chromium", use: { ...devices["Desktop Chrome"] } }],
});
