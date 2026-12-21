# Phase 3 spec: identity, roles, colleges, departments (FROZEN)

Workload 20261218-0005 · Frozen 2026-12-18 · Author: Opus 5.5 / low. Changes after freeze need the owner's approval.

## 1. Owner decisions

| # | Decision |
|---|---|
| Q1 | Colleges join both ways: platform admin creates directly, or applicant applies (public API now, form page in Phase 7) and admin approves |
| Q2 | Teachers/students: college admin creates (temporary password, forced change), or self-register with a department join code (pending, college admin approves) |
| Q3 | One login, many roles; active college chosen by a switcher (Module 8 point 9) |
| Q4 | Existing `ADMIN` = platform admin, existing `USER` = public participant |
| Login | Email required and unique (case-insensitive) for new accounts; login with email **or** username |
| Depts | Teacher: one or more departments. Student: exactly one department per college |
| Teacher scope | Sees students in own departments only |
| Join code | One per department; students must give a registration number unique within the college |

## 2. Role model

| Level | Stored in | Codes | Authority string in SecurityContext |
|---|---|---|---|
| Platform | `user_role` (unchanged) | `ADMIN` (platform admin), `USER` (participant, every account) | `ADMIN`, `USER` (unchanged, so all existing endpoints and the React app keep working) |
| College | `membership` | `COLLEGE_ADMIN`, `TEACHER`, `STUDENT` (`CREATOR` reserved for Phase 5) | `ORG_COLLEGE_ADMIN`, `ORG_TEACHER`, `ORG_STUDENT`, only for the **active** organisation, only if membership ACTIVE and organisation ACTIVE |

The platform admin is **not** a member of colleges and does not get `ORG_*` authorities; platform oversight goes through `/api/admin/**` only.

## 3. State machines

| Entity | States | Transitions (who) |
|---|---|---|
| Organisation | `APPLIED`, `ACTIVE`, `REJECTED`, `SUSPENDED` | APPLIED→ACTIVE approve (ADMIN) · APPLIED→REJECTED reject (ADMIN) · ACTIVE→SUSPENDED (ADMIN) · SUSPENDED→ACTIVE (ADMIN) · admin-created starts ACTIVE |
| Membership | `PENDING`, `ACTIVE`, `REJECTED`, `SUSPENDED` | PENDING→ACTIVE / REJECTED (college admin of that org; ADMIN via organisation approval for the applicant) · ACTIVE⇄SUSPENDED (college admin; ADMIN) · created by college admin starts ACTIVE |
| User account | `is_active` true/false (+ `must_change_password`) | suspend/reactivate (ADMIN) · `must_change_password` true→false by the user via change-password |

Illegal transitions → 409 `CONFLICT`. Guard rails: a college admin cannot suspend/reject their own membership; the last ACTIVE college admin of an organisation cannot be suspended (409).

## 4. Migration `V2__organisations.sql` (PostgreSQL)

```
users: + email VARCHAR(255) NULL, + must_change_password BOOLEAN NOT NULL DEFAULT FALSE,
       + created_at TIMESTAMPTZ NOT NULL DEFAULT now()
       UNIQUE INDEX ux_users_email ON users (lower(email)) WHERE email IS NOT NULL
       (NULL allowed only for accounts created before V2; API requires email for all new accounts)

organisation(id BIGSERIAL PK, type VARCHAR(20) NOT NULL CHECK IN ('COLLEGE','INDIVIDUAL'),
  name VARCHAR(200) NOT NULL, slug VARCHAR(120) NOT NULL UNIQUE,
  status VARCHAR(20) NOT NULL CHECK IN ('APPLIED','ACTIVE','REJECTED','SUSPENDED'),
  contact_email VARCHAR(255), contact_phone VARCHAR(20), address VARCHAR(500),
  status_reason VARCHAR(500), created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  decided_at TIMESTAMPTZ, decided_by BIGINT REFERENCES users(user_id))
  INDEX (status, id)

department(id BIGSERIAL PK, organisation_id BIGINT NOT NULL REFERENCES organisation(id),
  name VARCHAR(150) NOT NULL, join_code VARCHAR(12) NOT NULL UNIQUE,
  status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' CHECK IN ('ACTIVE','ARCHIVED'),
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(), UNIQUE (organisation_id, name))

membership(id BIGSERIAL PK, user_id BIGINT NOT NULL REFERENCES users(user_id),
  organisation_id BIGINT NOT NULL REFERENCES organisation(id),
  role VARCHAR(20) NOT NULL CHECK IN ('COLLEGE_ADMIN','TEACHER','STUDENT','CREATOR'),
  status VARCHAR(20) NOT NULL CHECK IN ('PENDING','ACTIVE','REJECTED','SUSPENDED'),
  registration_no VARCHAR(50), created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  decided_at TIMESTAMPTZ, decided_by BIGINT REFERENCES users(user_id),
  UNIQUE (user_id, organisation_id, role))
  UNIQUE INDEX ON membership (organisation_id, lower(registration_no)) WHERE registration_no IS NOT NULL
  INDEX (organisation_id, role, status, id), INDEX (user_id)

membership_department(membership_id BIGINT REFERENCES membership(id) ON DELETE CASCADE,
  department_id BIGINT REFERENCES department(id), PRIMARY KEY (membership_id, department_id))
  INDEX (department_id)

audit_log(id BIGSERIAL PK, at TIMESTAMPTZ NOT NULL DEFAULT now(), actor_user_id BIGINT REFERENCES users(user_id),
  organisation_id BIGINT REFERENCES organisation(id), action VARCHAR(60) NOT NULL,
  target_type VARCHAR(40), target_id BIGINT, details VARCHAR(1000))
  INDEX (organisation_id, id), INDEX (id)
```

Never edit V1. Student one-department rule is enforced in the service (and tested).

## 5. Authentication changes

- `UserDetailsServiceImpl.loadUserByUsername(x)`: find by username, else by email (case-insensitive).
- JWT: add claim `org` (organisation id, optional). Login: if the user has exactly one ACTIVE membership in an ACTIVE organisation, set it; otherwise no `org`.
- `JwtRequestFilter`: after loading the user, build authorities = platform roles + `ORG_<role>` for each ACTIVE membership of the token's `org` (organisation must be ACTIVE). Put `TenantContext` (userId, organisationId, membership roles, teacher/student department ids) in a request-scoped holder, cleared after the request.
- `must_change_password = true`: every endpoint except `POST /api/login`, `GET /api/me`, `POST /api/me/password` returns **403** `{error:{code:"PASSWORD_CHANGE_REQUIRED"}}`.
- Suspended user (`is_active=false`): login 401 (existing), existing tokens rejected (existing `isEnabled` check).

## 6. API contract

All errors use the existing `ApiError`. Lists take `limit` (1–100, default 20) + `cursor` and return `CursorPage {items, nextCursor}` (newest/highest id first). New response DTOs only; never return entities with password.

### Public / self-service
| Method | Path | Auth | Body → Response |
|---|---|---|---|
| POST | `/api/register` | public | existing fields + **`email` (required)** + optional `joinCode`, `joinAs` (`STUDENT`\|`TEACHER`), `registrationNo` (required when joinAs=STUDENT) → `UserResponse`. With joinCode: creates PENDING membership in that department's organisation. Unknown/archived code → 400 field error |
| POST | `/api/public/college-applications` | public | `{collegeName, contactEmail, contactPhone, address, applicant:{firstName,lastName,email,username,password}}` → `{organisationId, status:"APPLIED"}`. Creates organisation APPLIED + applicant user (USER role) + COLLEGE_ADMIN membership PENDING. Applicant email/username taken → 409 |
| POST | `/api/login` | public | `username` field accepts username or email → existing `LoginResponse` + `memberships[]`, `activeOrganisationId`, `mustChangePassword` |
| GET | `/api/me` | any authenticated | `{user, memberships:[{membershipId, organisationId, organisationName, organisationStatus, role, status, registrationNo, departments:[{id,name}]}], activeOrganisationId, mustChangePassword}` |
| POST | `/api/me/password` | any authenticated | `{currentPassword, newPassword(8–72)}` → 204; clears `must_change_password`; audit `PASSWORD_CHANGED` |
| POST | `/api/me/memberships` | USER | `{joinCode, joinAs, registrationNo}` → membership PENDING (existing user joins a college) |
| POST | `/api/auth/switch-organisation` | any authenticated | `{organisationId}` (null = none) → new `{jwtToken, activeOrganisationId}`; 403 if no ACTIVE membership in an ACTIVE organisation |

### Platform admin (`ADMIN`)
| Method | Path | Notes |
|---|---|---|
| POST | `/api/admin/organisations` | `{name, contactEmail, contactPhone, address, collegeAdmin:{firstName,lastName,email,username}}` → organisation ACTIVE + college admin user (new, temp password) or existing user by email (adds membership, no password) → `{organisation, collegeAdmin:{userId, username}, temporaryPassword (only when a new user was created)}` |
| GET | `/api/admin/organisations` | filter `status`, `q` (name contains) |
| GET | `/api/admin/organisations/{id}` | incl. counts: departments, teachers, students (ACTIVE) |
| POST | `/api/admin/organisations/{id}/approve` · `/reject` `{reason}` · `/suspend` `{reason}` · `/reactivate` | approve also activates the applicant's PENDING COLLEGE_ADMIN membership |
| GET | `/api/admin/users` | filter `q` (username/email/name), `status` |
| POST | `/api/admin/users/{id}/suspend` · `/reactivate` | cannot suspend self (409) |
| GET | `/api/admin/audit-log` | filter `organisationId`, `action` |

### College (active organisation from token; any id from another organisation → **404**)
| Method | Path | Authority | Notes |
|---|---|---|---|
| GET / PUT | `/api/org/profile` | GET: any ORG_*; PUT: ORG_COLLEGE_ADMIN | name, contact fields, address |
| GET | `/api/org/departments` | ORG_COLLEGE_ADMIN (all, incl. join codes), ORG_TEACHER/ORG_STUDENT (own departments, **no join code**) | |
| POST | `/api/org/departments` | ORG_COLLEGE_ADMIN | `{name}` → generates join code |
| PUT | `/api/org/departments/{id}` | ORG_COLLEGE_ADMIN | rename |
| POST | `/api/org/departments/{id}/archive` · `/regenerate-code` | ORG_COLLEGE_ADMIN | archived code stops working |
| GET | `/api/org/members` | ORG_COLLEGE_ADMIN (all) · ORG_TEACHER (only STUDENT memberships in own departments) | filters `role`, `status`, `departmentId`, `q` |
| POST | `/api/org/members` | ORG_COLLEGE_ADMIN | `{firstName,lastName,email,username,role,departmentIds,registrationNo}` → new user + temp password, or existing user by email → membership ACTIVE; returns `temporaryPassword` only for new users |
| POST | `/api/org/members/{membershipId}/approve` · `/reject` · `/suspend` · `/reactivate` | ORG_COLLEGE_ADMIN | guard rails §3 |
| PUT | `/api/org/members/{membershipId}/departments` | ORG_COLLEGE_ADMIN | `{departmentIds}`; STUDENT exactly 1, TEACHER ≥1, COLLEGE_ADMIN 0 |
| GET | `/api/org/audit-log` | ORG_COLLEGE_ADMIN | own organisation only |

Existing catalog/quiz/result endpoints are unchanged in Phase 3 (quiz ownership arrives in Phase 6).

## 7. Rules

1. Tenant isolation lives in services: every `/api/org/**` method reads the organisation id **only** from `TenantContext`; repository queries always include `organisation_id`; foreign ids → 404 (not 403, to avoid revealing existence).
2. Temporary passwords: 16 random chars (SecureRandom, letters+digits), BCrypt-hashed, `must_change_password=true`, returned once in the HTTP response, never logged or written to audit.
3. Join codes: 8 chars from `ABCDEFGHJKLMNPQRSTUVWXYZ23456789`, unique, regenerate on demand.
4. Slug: lower-case name, non-alphanumerics → `-`, suffix `-2`, `-3`… on clash.
5. Audit (`action` values): `ORG_CREATED, ORG_APPLIED, ORG_APPROVED, ORG_REJECTED, ORG_SUSPENDED, ORG_REACTIVATED, ORG_UPDATED, DEPT_CREATED, DEPT_UPDATED, DEPT_ARCHIVED, DEPT_CODE_REGENERATED, MEMBER_CREATED, MEMBER_REQUESTED, MEMBER_APPROVED, MEMBER_REJECTED, MEMBER_SUSPENDED, MEMBER_REACTIVATED, MEMBER_DEPARTMENTS_CHANGED, USER_SUSPENDED, USER_REACTIVATED, PASSWORD_CHANGED`. Written in the same transaction as the change. No secrets in `details`.
6. `@Transactional` on every service method; constructor injection; SLF4J only.
7. Admin bootstrap: also accept optional `ADMIN_EMAIL`.

## 8. Required tests (all must pass)

Unit: slug + join-code generators; membership state machine (every legal/illegal transition); department-count rule per role; temp password generator (length, charset); TenantContext authority building (inactive org/membership → no ORG_*).

Integration (PostgreSQL schema `it_test`, MockMvc, real JWTs from `/api/login`):
1. Admin creates college A and B with college admins; temp password forces `PASSWORD_CHANGE_REQUIRED` until changed.
2. Application flow: apply → admin approve → applicant logs in as college admin; reject path.
3. Join-code flow: register with code → PENDING (no ORG_* authority) → approve → ORG_STUDENT works; registration number duplicate in same college → 409, same number in other college OK.
4. **Isolation matrix:** college admin A, teacher A, student A each call every `/api/org/**` endpoint with B's department/membership ids → 404; with no `org` in token → 403.
5. Teacher A (dept A1) lists members → sees A1 students only, not A2.
6. Student calls college-admin endpoints → 403; teacher cannot see join codes.
7. Switch organisation to a non-member org → 403; member of two colleges can switch and sees only the switched college's data.
8. Suspend organisation → its members lose ORG_* on next request; reactivate restores.
9. Last college admin cannot be suspended; college admin cannot suspend self.
10. Login by email works; duplicate email (any case) → 409.
11. Audit rows written for each action above; `/api/org/audit-log` shows only own organisation.
12. Regression: existing `QuizMasterBackendApplicationTests`, `CatalogIntegrationTest` and all unit tests still pass.

## 9. Frontend (3d, after backend review)

Role-aware `ProtectedRoute`; organisation switcher in header (shown when >1 membership); first-login change-password page (forced when `mustChangePassword`); Register page gains email (+ optional join code, join-as, registration number); platform admin screens: Colleges (list/filter, create, application approve/reject, suspend/reactivate, detail with counts), Users (search, suspend/reactivate), Audit log; college admin screens: Profile, Departments (create, rename, archive, show/regenerate join code), Members (filters, create with one-time temp password display, approve/reject/suspend/reactivate, edit departments), Audit log; teacher: My students; student: My college & department. Reuse existing Sidebar/FormContainer/Message/Loader; one shared `DataTable` with cursor "Load more"; YYYY-MM-DD dates; existing pages keep working.
