// Times the read endpoints of every role against a server running on the perf schema (Phase 14d).
// Usage:  BASE=http://localhost:8099 ADMIN_USERNAME=... ADMIN_PASSWORD=... node perf/endpoint-timing.mjs [runs]
// Every seeded account has the documented TEST password (see perf/README.md). Output: one line per endpoint with the median and the slowest of N runs.
const BASE = process.env.BASE || 'http://localhost:8099';
const RUNS = Number(process.argv[2] || 5);
const TEST_PASSWORD = process.env.PERF_PASSWORD || 'PerfTest-2026!';

async function login(username, password) {
  const r = await fetch(`${BASE}/api/login`, { method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify({ username, password }) });
  if (!r.ok) throw new Error(`login ${username}: ${r.status}`);
  const j = await r.json();
  return { authorization: `Bearer ${j.jwtToken}` };
}

async function time(headers, path) {
  const ms = [];
  let status = 0, size = 0;
  for (let i = 0; i < RUNS; i++) {
    const t0 = performance.now();
    const r = await fetch(`${BASE}${path}`, { headers });
    const body = await r.text();
    ms.push(performance.now() - t0);
    status = r.status; size = body.length;
  }
  const first = ms[0];
  ms.sort((a, b) => a - b);
  return { status, size, first, median: ms[Math.floor(ms.length / 2)], max: ms[ms.length - 1] };
}

const roles = {
  student: { user: 'perf_stu_01_001', pass: TEST_PASSWORD, paths: [
    '/api/me/exams?limit=20', '/api/me/exams?limit=20&state=AVAILABLE', '/api/me/attempts?limit=20', '/api/me/certificates', '/api/dashboards/student?refresh=true',
    '/api/reports/results?limit=50', '/api/reports/student-history?limit=50', '/api/learning/feed?limit=12', '/api/reports/lookups/quizzes?q=quiz&limit=20',
  ] },
  teacher: { user: 'perf_teacher_01_1', pass: TEST_PASSWORD, paths: [
    '/api/dashboards/teacher?refresh=true', '/api/reports/results?limit=50', '/api/reports/results?limit=50&quizId=10001', '/api/reports/results-by-quiz?limit=50',
    '/api/reports/results-by-teacher?limit=50', '/api/reports/student-history?limit=50', '/api/reports/lookups/students?q=perf_stu_01&limit=20',
    '/api/org/quizzes?limit=20&mine=true', '/api/org/quizzes/10001/attempts?limit=50', '/api/org/quizzes/10001/results/summary',
  ] },
  collegeAdmin: { user: 'perf_admin_01_1', pass: TEST_PASSWORD, paths: [
    '/api/dashboards/college?refresh=true', '/api/reports/results?limit=50', '/api/reports/results?limit=50&status=PUBLISHED&from=2026-10-01&to=2026-12-20',
    '/api/reports/results?limit=50&quizId=10002', '/api/reports/results?limit=50&departmentId=1001', '/api/reports/results?limit=50&studentId=100005',
    '/api/reports/results-by-quiz?limit=50', '/api/reports/results-by-department?limit=50', '/api/reports/results-by-teacher?limit=50',
    '/api/reports/student-history?limit=50', '/api/reports/attempts-integrity?limit=50', '/api/reports/learning-content?limit=50',
    '/api/reports/lookups/students?q=perf_stu_01_0&limit=20', '/api/reports/lookups/teachers?q=sharma&limit=20', '/api/reports/lookups/quizzes?q=algebra&limit=20',
    '/api/reports/lookups/departments?q=dep&limit=20', '/api/org/quizzes?limit=20', '/api/org/members?role=STUDENT&limit=20', '/api/org/members?role=STUDENT&q=perf_stu_01_1&limit=20',
    '/api/org/departments?limit=20', '/api/org/audit-log?limit=20', '/api/org/quizzes/10002/attempts?limit=50', '/api/org/quizzes/10002/attempts/live',
    '/api/org/quizzes/10002/results/summary', '/api/exports?limit=20',
  ] },
  creator: { user: 'perf_creator_001', pass: TEST_PASSWORD, paths: [
    '/api/dashboards/creator?refresh=true', '/api/reports/results?limit=50', '/api/reports/payments?limit=50', '/api/reports/earnings?limit=50',
    '/api/org/quizzes?limit=20', '/api/org/quizzes/12001/attempts?limit=50',
  ] },
  admin: { user: process.env.ADMIN_USERNAME, pass: process.env.ADMIN_PASSWORD, paths: [
    '/api/dashboards/platform?refresh=true', '/api/reports/results?limit=50', '/api/reports/results?limit=50&from=2026-12-01&to=2026-12-20', '/api/reports/results?limit=50&organisationId=105',
    '/api/reports/results-by-quiz?limit=50', '/api/reports/results-by-department?limit=50', '/api/reports/results-by-teacher?limit=50', '/api/reports/student-history?limit=50',
    '/api/reports/attempts-integrity?limit=50', '/api/reports/payments?limit=50', '/api/reports/earnings?limit=50', '/api/reports/learning-content?limit=50',
    '/api/reports/users?limit=50', '/api/reports/emails?limit=50', '/api/reports/emails?limit=50&status=FAILED',
    '/api/reports/lookups/organisations?q=college&limit=20', '/api/reports/lookups/students?q=perf_stu&limit=20', '/api/reports/lookups/teachers?q=sharma&limit=20',
    '/api/reports/lookups/quizzes?q=algebra&limit=20', '/api/reports/lookups/departments?q=dep&limit=20',
    '/api/admin/organisations?limit=20', '/api/admin/organisations?q=perf%20college%2012&limit=20', '/api/admin/users?limit=20', '/api/admin/users?q=sharma&limit=20',
    '/api/admin/audit-log?limit=20', '/api/admin/audit-log?limit=20&organisationId=105', '/api/admin/emails?limit=20', '/api/admin/emails?limit=20&status=FAILED',
    '/api/admin/emails?q=perf_stu_05&limit=20', '/api/admin/departments?limit=20', '/api/admin/teachers?limit=20', '/api/admin/students?limit=20', '/api/admin/students?q=perf_stu_07&limit=20',
    '/api/exports?limit=20',
  ] },
  public: { user: null, paths: [
    '/api/public/home/quizzes', '/api/public/quizzes?limit=12', '/api/public/quizzes?limit=12&sort=popular', '/api/public/quizzes?limit=12&q=practice',
    '/api/public/quizzes?limit=12&free=true&difficulty=EASY', '/api/public/quizzes?limit=12&categoryId=1101', '/api/public/quizzes/creator-quiz-12001',
    '/api/public/learning?limit=12', '/api/public/learning/home', '/api/public/learning?limit=12&q=algebra', '/api/public/learning?limit=12&kind=NOTE',
    '/api/public/learning?limit=12&tag=tag3', '/api/public/learning/tutorial/perf-tutorial-3',
  ] },
};

const only = process.env.ROLE;
for (const [name, def] of Object.entries(roles)) {
  if (only && only !== name) continue;
  let headers = {};
  if (def.user) headers = await login(def.user, def.pass);
  for (const p of def.paths) {
    const t = await time(headers, p);
    const flag = t.status >= 400 ? ' <-- ' + t.status : '';
    console.log(`${name.padEnd(12)} ${String(Math.round(t.first)).padStart(5)} first  ${String(Math.round(t.median)).padStart(5)} med  ${String(Math.round(t.max)).padStart(5)} max ms  ${String(t.size).padStart(7)} B  ${p}${flag}`);
  }
}
