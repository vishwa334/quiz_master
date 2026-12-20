# Work log

| ID | Title | Model | Effort | Start | Finish | Time to completion | Rework |
|---|---|---|---|---|---|---|---|
| 20261218-0001 | Phases 0–6: understanding, audit, roadmap (read-only) | Opus 5.5 | low | 2026-12-18 10:3x (reconstructed, approx.) | 2026-12-18 11:20 | ~45 min | none (DB/API subagent Sonnet/medium 4.5 min, no rework) |
| 20261218-0002 | Phase 1: critical security & stability | Opus 5.5 | low | 2026-12-18 11:20 | 2026-12-18 11:48 | ~28 min (incl. runtime verification) | 1: BUG-18 exam page fix found in browser check |
| 20261218-0003 | Switch to PostgreSQL 18 | Opus 5.5 | low | 2026-12-18 11:35 | 2026-12-18 11:48 | ~13 min (incl. owner DB setup) | none |
| 20261218-0004 | Phase 2: platform foundation (Boot 3, Flyway, errors, validation) | Opus 5.5 | low | 2026-12-18 11:50 | 2026-12-18 12:13 | ~23 min | 2: question-delete bug found by API check; test helper name clash |
| 20261218-0005 | Phase 3 multi-tenant identity, public site, redesign, site content | Opus (lead) low; Sonnet high (3b, 3b-2), medium (3d-1, 3d-2) | 2026-12-18 | 2026-12-18 13:19 | same day | 3b-2/3d none; 2 minor UI findings open |
| 20261218-0007 | Phase 4 bulk import, email queue + providers, demo site content | Opus low (lead, research); Sonnet high (4b-2, 4b), medium (4e, 4c) | 2026-12-18 | 2026-12-18 16:21 | same day | 2 defects found in browser test, fixed by lead; 4b resumed after usage limit |
| 20261218-0008 | Phase 5 creators (+4f, 5e) | Opus low (lead); Sonnet high (5b), medium (4f, 5c, 5e) | 2026-12-18 | 2026-12-18 17:28 | same day | 3 small UI defects found in browser, fixed by lead; 1 flaky RTL test under parallel load (Phase 14) |
| 20261218-0009 | Phase 6 quiz & question management (+ quiz window) | Opus low (lead); Sonnet high (6b, 6c), medium (6d, 6e fixes) | 2026-12-18 | 2026-12-18 23:33 | same day incl. usage-limit pause | 8 UI/data defects found in browser after 6d (fixed in 1 rework round); 1 test race |
| 20261218-0010 | Phase 7 public quiz landing pages | Opus low (lead); Sonnet high (7b), medium (7c) | 2026-12-18 | 2026-12-19 00:30 | same night | 2 small fixes by lead after browser check; 1 process incident (V12 applied early by stray dev server, no data impact) |
| 20261219-0011 | Phase 8 examination engine | Opus low (lead); Sonnet high (8b), medium (8c) | 2026-12-19 | 2026-12-19 12:00 | ~13 h incl. usage-limit pause | 8b: 0 rework (1 usage-limit resume). 8c: 4 small fixes at browser check (full-screen start hang, phone header, result card dash, tab arrows) |
| 20261219-0012 | Phase 9 results, report cards, certificates | Opus low (lead); Sonnet high (9b), medium (9c) | 2026-12-19 12:09 | 2026-12-19 14:05 | ~2 h | 9b: 0 rework. 9c: 2 small fixes at browser check (React logo as fallback, raw type labels) |
| 20261219-0013 | Phase 10 email & notifications | Opus low (lead); Sonnet high (10b), medium (10c) | 2026-12-19 14:20 | 2026-12-19 17:20 | ~3 h incl. usage-limit pause | 10b: 0 rework (1 resume). 10c: 0 defects found in browser check |
| 20261219-0014 | Phase 11 payments & monetisation | Opus low (lead); Sonnet high (11b), medium (11c) | 2026-12-19 17:30 | 2026-12-19 18:50 | ~1 h 20 min | 11b: 0 rework. 11c: 0 defects in browser check |
| 20261219-0015 | Phase 12 LMS | Opus low (lead); Sonnet high (12b), medium (12c) | 2026-12-19 19:10 | 2026-12-19 23:00 | ~3 h 50 min incl. usage-limit wait | 12b: 0 rework. 12c: 0 defects in browser check |
| 20261219-0016 | Phase 13 dashboards, reports, exports | Opus low (lead); Sonnet high (13b), medium (13c) | 2026-12-19 22:54 | 2026-12-20 01:05 | ~2 h 10 min | 13b: 0 rework. 13c: 0 defects in browser check |
| 20261220-0001 | Phase 14 security, integration, performance | Opus low (lead); Sonnet high (14b, 14c, 14d), medium (14e) | 2026-12-20 01:20 | 2026-12-20 15:35 | ~14 h incl. long agent runs | 14b: 0 rework. 14c: 1 re-brief (Hindi shaping, reminder retry). 14d: 0. 14e: 1 re-brief (12 E2E selectors wrong before first run; no app bugs) |
| 20261220-0002 | Phase 15 reduced to environment files (owner) | Opus low | 2026-12-20 15:45 | 2026-12-20 15:55 | ~10 min | 0 |
| 20261220-0003 | Checklist status clean-up | Opus low | 2026-12-20 16:05 | 2026-12-20 16:15 | ~10 min | 0 |
| 20261220-0004 | Phase 16.0 audit + proposal | Opus low (agent, owner choice) | 2026-12-20 16:05 | 2026-12-20 16:20 | ~15 min | 0 (Fable launch failed: no credits) |
| 20261220-0006 | Phase 16.1 protocol spec + threat model | Opus medium (16.1a), Opus low (16.1b, lead) | 2026-12-20 16:35 | 2026-12-20 16:50 | ~35 min | 0 rework; 1 cross-doc alignment (TC-09) |
| 20261220-0007 | Phase 16.2-16.3 key ring + crypto services | Sonnet high; lead Opus low | 2026-12-20 16:55 | 2026-12-20 18:22 | ~1 h 40 min | 1 test count fix (catalog V20) |
| 20261220-0008 | Phase 16.4 device keys (server) + 16.5 browser device keys | Sonnet 5.5 high (agent) | 2026-12-20 18:25 | 2026-12-20 20:40 | ~2 h 15 min incl. a network break and a 40 min full backend run | 1 test fix (reset response code 200 not 204), 1 catalog fix (device-new listed only while on), 2 test-file moves (helpers inside __tests__ were run as tests) |
