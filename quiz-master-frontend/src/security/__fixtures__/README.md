# TEST ONLY fixtures of the qm-sec/1 protocol (Phase 16.5)

Copies of the shared test vectors and of the TEST ONLY keys of `docs/security/16.1-PROTOCOL-SPEC.md` (Appendix A), also kept in
`quiz-master-backend/src/test/resources/qmsec/`. The keys protect nothing and must NEVER be used in any environment; the server
refuses to start with them unless a test switch is set. The owner approved committing them (decision 2026-12-20).
Used only by `src/__tests__/security/*.test.js`.
