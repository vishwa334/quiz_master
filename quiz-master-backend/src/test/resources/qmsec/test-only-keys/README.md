# TEST ONLY keys of the qm-sec/1 protocol spec

These four RSA-3072 key pairs are the ones published in `docs/security/16.1-PROTOCOL-SPEC.md` (Appendix A). They were generated on
2026-12-20 only to produce the shared test vectors. They protect nothing and must NEVER be used in any environment (local, UAT, production).
The owner approved committing them (decision 2026-12-20); secret scanners should allow-list this folder.
The server refuses to start with any of them unless `security.api.allow-test-keys=true`, which only the automated tests set.
