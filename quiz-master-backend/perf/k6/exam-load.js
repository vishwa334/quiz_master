// Quiz Master exam load test (Phase 14d): students sign in, start an attempt, save answers every few seconds, and submit.
// See perf/README.md for the setup (scratch schema "perf", seeded students) and the commands.
//
//   k6 run -e BASE_URL=http://localhost:8099 -e VUS=50  perf/k6/exam-load.js
//   k6 run -e BASE_URL=http://localhost:8099 -e VUS=500 perf/k6/exam-load.js
//
// Settings (all optional, pass with -e NAME=value):
//   BASE_URL      server address                                    default http://localhost:8099
//   VUS           concurrent students (1-500, the seeded load students) default 50
//   QUIZ_ID       the quiz to take (90001 = 20 objective questions that publish at once)  default 90001
//   RAMP_S        seconds to bring all students in                  default 30
//   HOLD_S        seconds all students keep working after the ramp   default 60
//   SAVE_EVERY_S  seconds between two saved answers of one student   default 3
//   STORM         1 = every student submits at the same moment (time-up storm) instead of when they finish   default 0
//   PERF_PASSWORD the common TEST password of the seeded students (documented in perf/README.md)           default PerfTest-2026!
//
// Thresholds (the Phase 14 acceptance numbers): p95 save < 300 ms, p95 submit < 1 s, failed requests < 1 %.
import http from 'k6/http';
import { check, sleep, fail } from 'k6';
import { Counter, Trend } from 'k6/metrics';

const BASE = __ENV.BASE_URL || 'http://localhost:8099';
const VUS = Number(__ENV.VUS || 50);
const QUIZ_ID = Number(__ENV.QUIZ_ID || 90001);
const RAMP_S = Number(__ENV.RAMP_S || 30);
const HOLD_S = Number(__ENV.HOLD_S || 60);
const SAVE_EVERY_S = Number(__ENV.SAVE_EVERY_S || 3);
const STORM = (__ENV.STORM || '0') === '1';
const PASSWORD = __ENV.PERF_PASSWORD || 'PerfTest-2026!';

export const options = {
  scenarios: {
    students: {
      executor: 'ramping-vus',
      startVUs: 0,
      stages: [
        { duration: `${RAMP_S}s`, target: VUS },
        { duration: `${HOLD_S}s`, target: VUS },
      ],
      gracefulRampDown: '90s',
      gracefulStop: '120s',
    },
  },
  thresholds: {
    'http_req_duration{name:autosave}': ['p(95)<300'],
    'http_req_duration{name:submit}': ['p(95)<1000'],
    'http_req_failed': ['rate<0.01'],
    'checks': ['rate>0.99'],
  },
  summaryTrendStats: ['avg', 'min', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
  tags: { test: 'exam-load' },
};

const attemptsSubmitted = new Counter('attempts_submitted');
const startTime = new Trend('start_attempt_ms', true);
const saveTime = new Trend('autosave_ms', true);
const submitTime = new Trend('submit_ms', true);

function json(res) {
  try { return res.json(); } catch (e) { return null; }
}

// Signs in the students once, before the clock starts (the sign-in cost is not part of the exam numbers).
export function setup() {
  const tokens = [];
  const batchSize = 20;
  for (let from = 1; from <= VUS; from += batchSize) {
    const reqs = [];
    for (let n = from; n < from + batchSize && n <= VUS; n++) {
      const username = `perf_load_${String(n).padStart(4, '0')}`;
      reqs.push(['POST', `${BASE}/api/login`, JSON.stringify({ username, password: PASSWORD }),
        { headers: { 'Content-Type': 'application/json' }, tags: { name: 'login' } }]);
    }
    const res = http.batch(reqs);
    for (const r of res) {
      const body = json(r);
      if (r.status !== 200 || !body || !body.jwtToken) fail(`sign-in failed (status ${r.status}); is the perf schema seeded and the server running on ${BASE}?`);
      tokens.push(body.jwtToken);
    }
  }
  const now = Date.now();
  // storm mode: everybody submits at this moment (after the ramp and 2/3 of the hold time)
  return { tokens, stormAt: now + (RAMP_S + Math.floor(HOLD_S * 0.66)) * 1000 };
}

function answerFor(q, step) {
  const opts = q.options || [];
  switch (q.type) {
    case 'MULTIPLE_CHOICE':
      return { selectedOptionIds: opts.slice(0, 2).map((o) => o.id), visited: true };
    case 'SHORT_ANSWER':
      return { textAnswer: `answer ${step % 50}`, visited: true };
    case 'DESCRIPTIVE':
      return { textAnswer: 'A short written answer for the load test.', visited: true };
    default:
      return { selectedOptionIds: opts.length ? [opts[step % opts.length].id] : [], visited: true };
  }
}

export default function (data) {
  const token = data.tokens[(__VU - 1) % data.tokens.length];
  const params = (name) => ({ headers: { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' }, tags: { name } });

  // the exam list (the page the student opens first)
  http.get(`${BASE}/api/me/exams?limit=20`, params('exam-list'));

  // start (or resume) the attempt
  const started = http.post(`${BASE}/api/attempts`, JSON.stringify({ quizId: QUIZ_ID }), params('start'));
  startTime.add(started.timings.duration);
  const ok = check(started, { 'start 200': (r) => r.status === 200 });
  const attempt = ok ? json(started) : null;
  if (!attempt || !attempt.questions || attempt.questions.length === 0) {
    sleep(2);
    return;
  }

  // answer the questions one by one, saving each (the browser saves on every change)
  const qs = attempt.questions;
  for (let i = 0; i < qs.length; i++) {
    sleep(SAVE_EVERY_S * (0.7 + Math.random() * 0.6));
    const saved = http.put(`${BASE}/api/attempts/${attempt.id}/answers/${qs[i].id}`, JSON.stringify(answerFor(qs[i], i)), params('autosave'));
    saveTime.add(saved.timings.duration);
    check(saved, { 'save 200': (r) => r.status === 200 });
    if (i === 3) {
      http.post(`${BASE}/api/attempts/${attempt.id}/events`, JSON.stringify({ events: [{ type: 'TAB_HIDDEN' }, { type: 'TAB_VISIBLE' }] }), params('events'));
    }
  }

  if (STORM) {
    const wait = (data.stormAt - Date.now()) / 1000;
    if (wait > 0) sleep(wait);
  }

  const submitted = http.post(`${BASE}/api/attempts/${attempt.id}/submit`, null, params('submit'));
  submitTime.add(submitted.timings.duration);
  const done = check(submitted, { 'submit 200': (r) => r.status === 200 });
  if (done) {
    attemptsSubmitted.add(1);
    http.get(`${BASE}/api/attempts/${attempt.id}/result-card`, params('result'));
  }
  sleep(1);
}
