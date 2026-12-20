# Dependency scan (Phase 14b)

Date: 2026-12-20. Branch `feat/20261220-0001-phase14`.

## How it was scanned

| Part | Tool | Result |
|---|---|---|
| Backend (Maven) | OWASP dependency-check Maven plugin, tried first | Started the NVD database download without an API key; it had not finished after 100 seconds and was stopped. Judged impractical here (the first full NVD download without a key takes a long time and is rate limited). Nothing was left running. |
| Backend (Maven) | OSV-Scanner 2.8.0 (Windows build from the project's GitHub releases; SHA-256 checked against the published checksum file), on `pom.xml` with transitive dependencies resolved | Used for all backend numbers below. |
| Frontend (npm) | `npm audit --omit=dev` | Used for all frontend numbers below. |

The OSV-Scanner download was approved in the Phase 14 plan. It was kept outside the repository.

## Backend

Before: 146 advisories in 32 libraries (Tomcat 36, Spring Framework 13+, Netty about 37, Jackson 16, Spring Security 6, PostgreSQL driver 3, jsoup, POI, commons-compress, log4j-api, logback, httpcomponents, AssertJ, json-smart and others). After: 3 advisories in 2 libraries.

| Change in `pom.xml` | Why |
|---|---|
| Spring Boot 3.3.5 to **3.5.16** | Brings Spring Framework 6.2.19, Spring Security 6.5.11, Spring Data 3.5, Hibernate 6.6.53, Flyway 11.7.2, Micrometer, logback 1.5.34 and clears the Spring, Spring Security, Spring Boot, Spring Data and Micrometer advisories, including the actuator and devtools ones |
| `tomcat.version` 10.1.63 | 36 Tomcat advisories (several 9.8 and 9.1) are fixed from 10.1.58 |
| `jackson-bom.version` 2.21.10 | Jackson core and databind advisories (up to 8.7) |
| `postgresql.version` 42.7.15 | Channel binding downgrade (8.2) and SCRAM CPU use (7.5), fixed in 42.7.11 and 42.7.12 |
| `software.amazon.awssdk:sesv2` without `netty-nio-client` | The Netty libraries (about 37 advisories, up to 9.1) arrive only through the asynchronous AWS client, which the application never uses (it uses the synchronous Apache client). Excluded, so the code and the advisories are both gone. Verified: the SES provider tests and the full test run pass |
| `httpcore5` 5.4.4, `httpclient5` 5.6.6 | Header parsing and HPACK limit advisories (7.5), connection leak |
| `commons-lang3` 3.20.0 | Uncontrolled recursion (CVE-2025-48924) |
| `commons-compress` 1.28.0, `log4j2.version` 2.25.6, poi-ooxml 5.5.1 | Advisories fixed from commons-compress 1.26.0 and log4j 2.25.5, poi 5.4.0 |
| jsoup 1.23.2 | Memory exhaustion in the XML parser (8.7); the application uses the HTML parser only, and the upgrade closes it anyway |
| commons-csv 1.14.1 | Kept current (no advisory) |

jjwt 0.11.5, pdfbox 3.0.4, openpdf 2.0.7, zxing 3.5.4 and stripe-java 29.5.0 had no advisory and were not changed.

Test-only advisories (AssertJ 3.25.3, XMLUnit) are cleared by the same Spring Boot upgrade.

### What remains, with the reason

| Library | Advisory | Severity | Why it is not fixed |
|---|---|---|---|
| spring-webmvc 6.2.19 | GHSA-pc63-qcmh-9cmg (XsltView path limitation), GHSA-j9f9-w8pj-32f8 (server-sent events fragments) | 9.8 as scored, 6.1 to 7.5 in practice | The advisories name every 6.x version as affected and list a fix only in Spring Framework 7.0.9, which needs Spring Boot 4 (a major upgrade). The application uses neither `XsltView` nor server-sent events or fragment rendering (searched the source). Not reachable. |
| spring-web 6.2.19 | GHSA-549f-4rpc-3rw9 (XSS through `EscapedErrors`) | 6.1 | Same: fix only in 7.0.9. `EscapedErrors` belongs to JSP and form tag rendering; the application is a JSON API and renders no JSP. Not reachable. |

Revisit when the project moves to Spring Boot 4.

## Frontend

`npm audit --omit=dev`: before 114 findings (8 critical, 36 high, 61 moderate, 9 low); after 66 (1 critical, 14 high, 47 moderate, 4 low).

| Change | Why |
|---|---|
| axios 0.27 to **1.22** | Axios advisories (high); `form-data` critical findings arrive through axios and are cleared by the lock file update. Jest needs a mapping to axios' CommonJS build (`package.json` `jest.moduleNameMapper`) |
| react-router-dom 6.3 to **7.18** | Open redirect advisories against React Router 6 (high) are fixed only in 7. Jest needs two mappings because Jest 27 in react-scripts 5 does not read package `exports`. The production build (`react-scripts build`) was run and compiles. The app already refuses off-site return addresses (`safeReturnTo`, tested in `Security14b.test.js`) |
| http-proxy-middleware 2.0.12 | Direct dependency with a high advisory; used only by the development proxy (`src/setupProxy.js`) |
| `npm audit fix` | Updates the lock file for lodash 4.18, form-data, minimatch, semver, flatted, js-yaml, json5, nanoid, node-forge, postcss-selector-parser, qs, body-parser, express and about 40 more |

### What remains, with the reason

All remaining high and critical findings are inside `react-scripts` 5.0.1 (Create React App), which is no longer maintained; npm offers no fix except a downgrade to a nonexistent version ("react-scripts 0.0.0"):

| Group | Packages | Why it does not reach users |
|---|---|---|
| Development server | webpack-dev-server, webpack-dev-middleware, sockjs, websocket-driver (critical), ws | Run only by `npm start` on a developer's machine. Never part of the deployed build, which is static files |
| Build tools | svgo and `@svgr/*`, css-select, nth-check, postcss, serialize-javascript, rollup-plugin-terser, workbox-build | Run at build time on trusted source files. They are not included in the browser bundle |
| Test tools | jest, jsdom 16 (ws 7) | Only in tests |

Moving the application off Create React App (to Vite or the current maintained tool chain) removes all of them and is a decision for the owner: it touches the build and the pipeline (Phase 15). The runtime packages that do reach the browser (react, react-dom, react-router, axios, dompurify, recharts, qrcode, bootstrap) have no open high or critical advisory.

## Test evidence

Backend: 623 tests, 0 failures (full run on the upgraded dependencies). Frontend: 423 tests pass (396 existing plus 27 new); production build compiles.
