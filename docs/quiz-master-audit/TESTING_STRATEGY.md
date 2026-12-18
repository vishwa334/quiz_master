# Quiz Master: Testing Strategy

Workload 20261218-0001 · 2026-12-18.

## Current state
| Layer | Tests | Runs? |
|---|---|---|
| Backend | 1 `contextLoads` (stale package) | Needs live MySQL on 3307: not run |
| Frontend | CRA default `App.test.js` | Not run |
| E2E | none | — |

## Target pyramid

| Level | Tool | Scope | Gate |
|---|---|---|---|
| Unit (backend) | JUnit 5, Mockito, AssertJ | Scoring, attempt state machine, ownership checks, DTO mapping, commission maths | Every commit on feature branch |
| Slice | `@WebMvcTest` + spring-security-test | Status codes, validation, role access, **no `answer` field for students** | Every commit |
| Integration | `@SpringBootTest` + Testcontainers MySQL, Flyway | Migrations, repositories, tenant isolation, transactions | Before merge to `devp` |
| Frontend unit | Jest + React Testing Library | Forms, route guards, timer hook, reducers | Every commit |
| E2E | Playwright (built-in browser for manual checks) | Login per role, take quiz, auto-submit, result card, payment test mode | Pipeline on `test` |
| Security | Access matrix test (role × resource), OWASP dependency-check | IDOR, answer leakage, mass assignment | Pipeline |
| Performance | k6 | Autosave/submit under 500 concurrent attempts | Phase 14 |

## Must-have regression cases
1. Student response for any question endpoint never contains `answer`/`explanation` before publication.
2. User A cannot read, submit or start attempts as user B (403).
3. Register ignores `userId`, `roles`, `active` in the request body.
4. Score ≤ total marks; answers for other quizzes are ignored; duplicate submit → 409.
5. Submit after deadline + grace → EXPIRED, auto-evaluated from saved answers.
6. Teacher of college X gets 404 for college Y resources.
7. Payment marked paid only after verified signature/webhook; replayed webhook is idempotent.
8. Email outage does not fail submission.

## Environment needs
- Docker Desktop (for Testcontainers) or a local MySQL 8 on 3307 with a non-root test user.
- Test env vars in `.env.test` (not committed); `.env.example` committed with placeholders.
