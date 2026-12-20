// Creates the test accounts and data on the dev server through the API, once per run.
// Needs ADMIN_USERNAME and ADMIN_PASSWORD in the environment (the platform administrator). Generated passwords are written to
// e2e/.auth/seed.json, which is not committed.
const fs = require("fs");
const path = require("path");
const crypto = require("crypto");
const { post, put, login, signIn, toSession } = require("./helpers/api");
const { QUESTIONS, makeQuiz } = require("./helpers/fixtures");

const AUTH_DIR = path.join(__dirname, ".auth");
const password = () => `Aa1!${crypto.randomBytes(9).toString("base64url")}`;

module.exports = async function globalSetup() {
  const { ADMIN_USERNAME, ADMIN_PASSWORD } = process.env;
  if (!ADMIN_USERNAME || !ADMIN_PASSWORD) {
    throw new Error("Set ADMIN_USERNAME and ADMIN_PASSWORD (the platform administrator) before running the end-to-end tests.");
  }
  const sfx = Date.now().toString(36);
  const seed = { sfx, users: {}, quizzes: {}, learning: {} };

  // Platform administrator (the real account is only used here, to create the test data).
  const adminLogin = await login(ADMIN_USERNAME, ADMIN_PASSWORD);
  const adminToken = adminLogin.jwtToken;
  seed.users.admin = { username: adminLogin.user.username, session: toSession(adminLogin) };

  // A college with its first administrator.
  const adminEmail = `e2e.ca.${sfx}@example.com`;
  const created = await post("/api/admin/organisations", adminToken, {
    name: `E2E College ${sfx}`, contactEmail: adminEmail, contactPhone: null, address: "Test lane",
    collegeAdmin: { firstName: "Cora", lastName: "Admin", email: adminEmail, username: `e2eca${sfx}` },
  });
  const orgId = created.organisation.id;
  seed.orgId = orgId;
  seed.collegeName = `E2E College ${sfx}`;
  const caPw = password();
  seed.users.collegeAdmin = await signIn(created.collegeAdmin.username, null, { tempPassword: created.temporaryPassword, newPassword: caPw, organisationId: orgId });
  const caToken = seed.users.collegeAdmin.session.jwtToken;

  // A department, a teacher and a student.
  const dept = await post("/api/org/departments", caToken, { name: `E2E Dept ${sfx}` });
  seed.deptId = dept.id;
  for (const [key, role, first] of [["teacher", "TEACHER", "Tara"], ["student", "STUDENT", "Sam"]]) {
    const res = await post("/api/org/members", caToken, {
      firstName: first, lastName: "Tester", email: `e2e.${key}.${sfx}@example.com`, username: `e2e${key}${sfx}`, role,
      departmentIds: [dept.id], registrationNo: role === "STUDENT" ? `E2E-${sfx}` : null,
    });
    const pw = password();
    seed.users[key] = await signIn(`e2e${key}${sfx}`, null, { tempPassword: res.temporaryPassword, newPassword: pw, organisationId: orgId });
    seed.users[key].name = `${first} Tester`;
  }

  // College quizzes: all five question types, a one-minute quiz for the auto-submit journey, and one for marking.
  seed.quizzes.allTypes = await makeQuiz(caToken, {
    title: `E2E All types ${sfx}`, departmentId: dept.id,
    questions: [QUESTIONS.single, QUESTIONS.multiple, QUESTIONS.trueFalse, QUESTIONS.short, QUESTIONS.descriptive],
  });
  seed.quizzes.short = await makeQuiz(caToken, { title: `E2E One minute ${sfx}`, durationMinutes: 1, departmentId: dept.id, questions: [QUESTIONS.single, QUESTIONS.short] });
  seed.quizzes.marking = await makeQuiz(caToken, { title: `E2E Marking ${sfx}`, departmentId: dept.id, questions: [QUESTIONS.single, QUESTIONS.descriptive] });

  // Individual accounts: a creator, a buyer and a second platform administrator (for the role-change journey).
  const register = async (key, first, extra = {}) => {
    const pw = password();
    const u = await post("/api/register", null, { firstName: first, lastName: "Tester", username: `e2e${key}${sfx}`, email: `e2e.${key}.${sfx}@example.com`, password: pw });
    seed.users[key] = { username: `e2e${key}${sfx}`, password: pw, userId: u.userId, name: `${first} Tester`, ...extra };
    return seed.users[key];
  };
  const creator = await register("creator", "Cleo");
  let data = await login(creator.username, creator.password);
  await post("/api/me/creator", data.jwtToken, { displayName: `E2E Creator ${sfx}`, slug: `e2e-creator-${sfx}` });
  data = await login(creator.username, creator.password);
  const workspace = (data.memberships || []).find((m) => m.organisationType === "INDIVIDUAL" && m.role === "CREATOR");
  if (!workspace) throw new Error("The creator workspace was not created.");
  const sw = await post("/api/auth/switch-organisation", data.jwtToken, { organisationId: workspace.organisationId });
  data = { ...data, jwtToken: sw.jwtToken, activeOrganisationId: sw.activeOrganisationId };
  creator.session = toSession(data);
  creator.slug = `e2e-creator-${sfx}`;
  const crToken = creator.session.jwtToken;

  seed.quizzes.paid = await makeQuiz(crToken, { title: `E2E Paid quiz ${sfx}`, visibility: "PUBLIC", pricePaise: 4900, questions: [QUESTIONS.single] });
  seed.quizzes.creatorDraft = await makeQuiz(crToken, { title: `E2E Creator draft ${sfx}`, visibility: "PUBLIC", publish: false, questions: [QUESTIONS.single, QUESTIONS.trueFalse] });

  const item = await post("/api/learning/items", crToken, {
    kind: "TUTORIAL", title: `E2E Tutorial ${sfx}`, summary: "A short tutorial written by the end-to-end tests.",
    bodyHtml: "<p>Step one: open the page. Step two: read it.</p>", visibility: "PUBLIC", difficulty: "EASY", tags: ["e2e"],
  });
  seed.learning = { id: item.id, title: `E2E Tutorial ${sfx}`, slug: item.slug };

  await register("buyer", "Bea");

  const second = await register("platformAdmin", "Pia");
  await put(`/api/admin/users/${second.userId}/platform-roles`, adminToken, { roles: ["ADMIN", "USER"], reason: "End-to-end test account" });
  const pa = await login(second.username, second.password);
  second.session = toSession(pa);

  for (const key of ["buyer"]) {
    const u = seed.users[key];
    u.session = toSession(await login(u.username, u.password));
  }

  fs.mkdirSync(AUTH_DIR, { recursive: true });
  fs.writeFileSync(path.join(AUTH_DIR, "seed.json"), JSON.stringify(seed, null, 2));
};
