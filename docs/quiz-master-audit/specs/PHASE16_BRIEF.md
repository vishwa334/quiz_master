# Phase 16 owner brief (received 2026-12-18, saved verbatim)

Requirement for Phase 16 (after Phases 0–15). Summary and sub-phases 16.0–16.11 are in IMPLEMENTATION_ROADMAP.md. Every section 1–20 below becomes a checklist row of the 16.0 audit.

---

MASTER PROMPT: Implement Enterprise-Grade API Security in Existing Quiz Master Project
ROLE
Act as a Senior Security Architect, Java Spring Boot Security Engineer, Cryptography Engineer, and React Security Engineer with extensive experience designing production-grade API security systems.
You are working on my EXISTING Quiz Master application.
Technology stack:

* Backend: Java + Spring Boot
* Frontend: React
* Database: Use the existing database and ORM configuration.
* API communication: REST APIs
* Authentication: Inspect the existing implementation before making changes.
* Deployment: Inspect existing deployment and server configuration.

Your responsibility is to analyze, design, implement, test, and document a secure API communication architecture.
Do not assume that the project is empty. Preserve existing functionality and architecture wherever practical.
1. PRIMARY OBJECTIVE
Implement an additional application-level security layer for React-to-Spring Boot API communication with:

1. RSA public/private key cryptography.
2. AES-256-GCM payload encryption.
3. RSA-OAEP-SHA256 encryption key wrapping.
4. RSA-PSS-SHA256 digital signatures.
5. Request signature verification.
6. Response signature verification.
7. Encrypted API requests and responses where client key registration supports them.
8. Replay attack protection.
9. Secure key management and key rotation.
10. Integration with the existing authentication and authorization system.

IMPORTANT:
HTTPS/TLS must remain mandatory. Application-level encryption must never replace HTTPS.
Do not directly encrypt large JSON payloads using RSA. Use hybrid encryption:

* AES-256-GCM encrypts JSON payloads.
* RSA-OAEP-SHA256 wraps the AES session key.
* RSA-PSS-SHA256 signs the canonical message envelope.

Use separate RSA key pairs for encryption and signing. Never reuse an RSA key pair for both purposes.
2. FIRST: AUDIT THE EXISTING PROJECT
Before writing or modifying code, inspect:
Backend

* Spring Boot version.
* Java version.
* Maven/Gradle dependencies.
* Existing Spring Security configuration.
* Existing authentication and authorization.
* JWT/session implementation.
* Controllers, services and repositories.
* Existing request/response DTOs.
* Exception handling.
* Database schema and migrations.
* Existing filters and interceptors.
* CORS and CSRF configuration.
* Existing logging and auditing.

Frontend

* React version.
* Existing API client (Axios/fetch).
* Authentication flow.
* Token storage.
* API interceptors.
* Existing route protection.
* Environment configuration.
* Existing state management.
* Error handling.

Infrastructure

* HTTPS and SSL configuration.
* Reverse proxy configuration.
* Environment variables and secrets.
* Redis availability, if present.
* Deployment and startup scripts.

Produce an audit report before implementation.
Do not replace existing authentication with a new system without a clear technical justification.
3. CRYPTOGRAPHIC ARCHITECTURE
Design a hybrid cryptographic system with these algorithms:
Encryption

* AES-256-GCM.
* 96-bit unique IV for every encryption under a given AES key.
* 128-bit authentication tag.
* RSA-OAEP with SHA-256.
* MGF1-SHA256 explicitly configured.

Digital signatures

* RSA-PSS.
* SHA-256.
* MGF1-SHA256.
* Salt length: 32 bytes.
* Trailer field: 1.

Key sizes

* RSA 3072 preferred for new production keys where performance permits.
* RSA 2048 may be supported for existing compatible integrations.
* AES key: 256 bits.

Ensure Java and browser Web Crypto implementations use exactly matching algorithm parameters.
Use standard, audited cryptographic libraries and the browser Web Crypto API. Never implement cryptographic mathematics manually.
4. KEY MANAGEMENT ARCHITECTURE
Create separate keys for the following purposes:
Backend keys
A. Backend encryption key pair:

* Private key: Spring Boot only.
* Public key: Available to authenticated React clients.

B. Backend signing key pair:

* Private key: Spring Boot only.
* Public key: React uses it to verify backend responses.

Client keys
A. Client signing key pair:

* Private key: Generated and retained on the client device.
* Public key: Registered with Spring Boot.
* Used for request signature generation and verification.

B. Client encryption key pair:

* Private key: Retained securely on the client device.
* Public key: Registered with Spring Boot.
* Used for response AES key wrapping and unwrapping.

Browser private keys should be generated with Web Crypto API using non-exportable CryptoKey objects where practical.
Do not store client private keys in React source code, localStorage, sessionStorage, the database or logs.
Consider secure device-bound key storage and recovery limitations. Document the limitations of browser key persistence, account sharing, multiple devices, XSS and browser compromise.
Backend private keys must never be exposed through public endpoints.
Use a secrets manager, KMS or HSM where available. For local development, support protected external key files with restrictive filesystem permissions.
Do not commit private keys to Git.
Implement:

* Key IDs.
* Key registration.
* Key status.
* Key expiration.
* Key rotation.
* Key revocation.
* Multiple active key versions during rotation.
* Audit logs for security-sensitive key operations.

Create database migrations compatible with the existing migration framework.
Suggested table:
client_public_keys:

* id
* user_id
* device_id
* key_id
* key_type
* public_key
* algorithm
* status
* created_at
* expires_at
* revoked_at

Add appropriate unique constraints, indexes and ownership checks.
Never store private keys in this table.
5. API REQUEST SECURITY FLOW
Implement the following workflow:
Step 1:
React retrieves the backend's published encryption public key and signing verification public key from an appropriate key-discovery endpoint.
Step 2:
React generates a fresh random AES-256 key for the request.
Step 3:
React serializes the request JSON into a well-defined byte representation.
Step 4:
React encrypts the JSON using AES-256-GCM.
Step 5:
React wraps the AES key using the backend RSA public encryption key with RSA-OAEP-SHA256.
Step 6:
React creates request metadata containing:

* protocol version
* key ID
* client key ID
* HTTP method
* API path
* timestamp
* unique nonce
* request ID
* content type
* encrypted AES key
* IV
* ciphertext and authentication tag

Step 7:
React constructs a deterministic canonical representation of the envelope and signs it with the registered client RSA private signing key using RSA-PSS-SHA256.
Step 8:
React sends the envelope through HTTPS.
Step 9:
Spring Boot:

* Validates envelope structure.
* Validates supported algorithm identifiers.
* Resolves the registered client signing public key.
* Verifies the RSA-PSS signature.
* Validates timestamp and nonce.
* Performs atomic replay detection.
* Decrypts the AES key using the backend private encryption key.
* Decrypts and authenticates the payload using AES-GCM.
* Validates request content.
* Continues to existing authentication and authorization checks.
* Sends the request to the appropriate controller.

Reject invalid requests before business logic is executed.
Use a strict, versioned canonicalization specification. Do not sign ambiguous JSON serialization or depend on object-property ordering.
Define precisely how strings, byte encodings, paths, query parameters, content type and optional fields are normalized.
Ensure the HTTP method and target URI are covered by the signature so that an attacker cannot change the request destination or method.
Bind relevant metadata to AES-GCM using Additional Authenticated Data (AAD).
6. API RESPONSE SECURITY FLOW
Implement secure response handling:
Step 1:
Spring Boot creates the response JSON.
Step 2:
Spring Boot generates a fresh AES-256 key.
Step 3:
Encrypt response JSON using AES-256-GCM.
Step 4:
Wrap the AES key using the registered client's RSA public encryption key.
Step 5:
Create response metadata:

* protocol version
* backend key ID
* client key ID
* timestamp
* response ID
* original request ID
* status code
* IV
* encrypted AES key
* ciphertext and authentication tag

Step 6:
Sign the canonical response envelope with the backend private RSA-PSS-SHA256 signing key.
Step 7:
React receives the response.
Step 8:
React:

* Validates expected response metadata.
* Verifies the backend signature.
* Checks request/response correlation and response freshness.
* Unwraps the AES key using its client private encryption key.
* Decrypts and authenticates the payload using AES-GCM.
* Handles the original response.

Do not accept unsigned or improperly signed encrypted responses.
Do not silently downgrade to plaintext for protected endpoints.
For clients that do not have a registered encryption key, document the supported HTTPS-only behavior and enforce it explicitly.
7. REACT IMPLEMENTATION
Create a clean, reusable security module.
Suggested structure:
src/
security/
cryptoConfig.js
keyManager.js
encryptionService.js
signatureService.js
canonicalizationService.js
secureApiClient.js
replayProtection.js
keyRegistrationService.js
api/
axiosClient.js
Responsibilities:
cryptoConfig.js:

* Algorithm identifiers.
* Protocol version.
* Supported key IDs and settings.

keyManager.js:

* Generate RSA key pairs.
* Import public keys.
* Manage non-exportable private CryptoKeys.
* Handle key registration and lifecycle.

encryptionService.js:

* AES-256-GCM encryption.
* AES-256-GCM decryption.
* RSA-OAEP key wrapping.
* RSA-OAEP key unwrapping.

signatureService.js:

* RSA-PSS signing.
* RSA-PSS verification.

canonicalizationService.js:

* Deterministic canonical request and response encoding.

secureApiClient.js:

* Build encrypted request envelopes.
* Verify and decrypt response envelopes.
* Correlate responses with requests.
* Centralize security failures.

keyRegistrationService.js:

* Register client public keys.
* Retrieve key status.
* Handle revocation and rotation.

Integrate with the existing Axios/fetch architecture rather than creating a second unrelated API client.
All API requests must continue to use existing authentication and authorization tokens where appropriate.
Do not put JWT access tokens or passwords into insecure logs or cryptographic metadata.
Do not allow an arbitrary endpoint to bypass the security layer accidentally.
8. SPRING BOOT IMPLEMENTATION
Create a reusable security module.
Suggested structure:
security/
config/
CryptoConfig.java
SecureApiProperties.java
controller/
KeyManagementController.java
dto/
SecureRequestEnvelope.java
SecureResponseEnvelope.java
KeyRegistrationRequest.java
PublicKeyResponse.java
service/
EncryptionService.java
SignatureService.java
CanonicalizationService.java
SecureRequestService.java
SecureResponseService.java
ClientKeyManagementService.java
ReplayProtectionService.java
filter/
SecureApiFilter.java
repository/
ClientPublicKeyRepository.java
entity/
ClientPublicKey.java
exception/
InvalidSignatureException.java
DecryptionException.java
ReplayAttackException.java
InvalidSecureRequestException.java
Implement using Java's standard JCA/JCE APIs where appropriate.
Ensure:

* RSA-OAEP parameters are explicit.
* RSA-PSS parameters are explicit.
* AES-GCM tag verification is mandatory.
* IV reuse is prevented.
* Invalid Base64 and malformed envelopes are safely rejected.
* Key IDs are validated.
* Private keys are loaded from secure external configuration.
* Security exceptions do not leak cryptographic internals.
* Request body size is limited before expensive cryptographic processing.
* Expensive operations have appropriate rate limits.

Integrate with Spring Security filter ordering correctly.
Do not break login, registration, password reset, refresh token, payment webhook or other existing authentication flows.
Classify endpoints carefully:

* Public key discovery.
* Client key registration.
* Authentication bootstrap.
* Protected encrypted APIs.
* External webhook endpoints.
* Health and monitoring endpoints.

Do not require the custom browser signature protocol for external payment gateway webhooks. Verify those using the gateway's documented signature mechanism.
Do not let unauthenticated users register arbitrary keys as trusted keys for an existing account.
9. REPLAY ATTACK PROTECTION
Implement robust replay protection.
Every signed request must contain:

* timestamp
* cryptographically random nonce
* unique request ID

Rules:

* Accept only a configurable short timestamp window, such as 5 minutes.
* Reject expired or excessively future-dated requests.
* Store nonce/request ID atomically in Redis if available.
* Use an atomic set-if-absent operation with TTL.
* Reject previously used nonces.
* Include user/device/key context in the replay-protection identity.
* Handle concurrent duplicate requests correctly.
* Document behavior if Redis is unavailable.

Do not implement replay protection using an unsafe check-then-insert sequence.
Do not assume request IDs alone provide replay protection.
For business operations that require retryability, design a separate authenticated idempotency mechanism. Security replay rejection and business idempotency are different concerns.
10. ENDPOINT DESIGN
Design appropriate endpoints, adapting naming to existing conventions.
Suggested endpoints:
GET /api/security/public-keys
POST /api/security/client-keys/register
GET /api/security/client-keys
DELETE /api/security/client-keys/{keyId}
POST /api/security/client-keys/{keyId}/revoke
GET /api/security/protocol-info
Key registration must require suitable authenticated account ownership verification.
Public-key responses must include:

* key ID
* key purpose
* algorithm
* public key
* creation date
* expiration date
* status

Use proper DTOs and never expose private key material.
11. AUTHENTICATION AND AUTHORIZATION INTEGRATION
Preserve existing authentication.
Security must operate alongside:

* ADMIN / SUPER ADMIN.
* COLLEGE_ADMIN.
* TEACHER.
* STUDENT.
* INDIVIDUAL_CREATOR.
* PUBLIC QUIZ PARTICIPANT.

Never trust role information supplied by the React frontend.
Spring Boot must continue enforcing:

* User identity.
* Role permissions.
* College and department isolation.
* Creator ownership.
* Quiz ownership.
* Result access restrictions.
* Payment ownership and permissions.

Encryption and digital signatures must never be treated as a replacement for authentication or authorization.
12. ERROR HANDLING
Create consistent security error responses.
Suggested error categories:

* INVALID_ENVELOPE
* INVALID_SIGNATURE
* UNKNOWN_KEY_ID
* REVOKED_KEY
* EXPIRED_REQUEST
* REPLAY_DETECTED
* INVALID_ENCRYPTED_KEY
* DECRYPTION_FAILED
* AUTHENTICATION_FAILED
* UNAUTHORIZED_DEVICE
* UNSUPPORTED_PROTOCOL_VERSION

Do not reveal whether a particular encrypted key, private key or internal cryptographic operation exists to an untrusted caller.
Use appropriate HTTP status codes.
Never return Java stack traces, private key information or detailed cryptographic failure messages to React.
Keep detailed diagnostics in access-controlled server logs without sensitive payloads.
13. SECURITY TESTING
Write comprehensive automated tests.
Cryptographic tests

* AES encryption/decryption.
* RSA-OAEP wrapping/unwrapping.
* RSA-PSS signing/verification.
* Browser-to-Java compatibility.
* Java-to-browser compatibility.
* Tampered ciphertext rejection.
* Tampered IV rejection.
* Invalid authentication tag rejection.
* Invalid signature rejection.
* Wrong key rejection.

API security tests

* Valid signed encrypted request.
* Unsigned request rejection.
* Modified request rejection.
* Expired request rejection.
* Duplicate nonce rejection.
* Wrong HTTP method rejection.
* Wrong path rejection.
* Revoked key rejection.
* Unknown key rejection.
* Unauthorized client key registration.
* Response signature verification.
* Response correlation validation.
* Replay under concurrent requests.

Regression tests
Verify existing:

* Login.
* Registration.
* Password reset.
* JWT refresh.
* College administration.
* Teacher/student operations.
* Quiz creation.
* Quiz attempts.
* Result generation.
* Payments.
* File uploads.
* Public quiz pages.

Do not weaken security to make tests pass.
14. PERFORMANCE AND SCALABILITY
Measure the additional latency caused by:

* AES encryption/decryption.
* RSA wrapping/unwrapping.
* Digital signing/verification.
* Key lookups.
* Replay detection.

Use AES per payload and RSA only for wrapping the AES key and signing the envelope.
Cache safe public-key metadata where appropriate.
Do not cache sensitive private key material in unsafe application storage.
Make the architecture suitable for multiple Spring Boot application instances.
Ensure replay protection and key revocation are consistent across instances.
15. CONFIGURATION
Use external configuration.
Suggested properties:
security:
api:
enabled: true
protocol-version: 1
encryption-algorithm: RSA-OAEP-256+A256GCM
signature-algorithm: RSA-PSS-SHA256
timestamp-window-seconds: 300
max-request-size: ...
replay-protection-enabled: true
Do not hardcode:

* Private key paths.
* Passwords.
* Secrets.
* Production key material.
* Environment-specific settings.

Support separate development, staging and production configuration.
Provide a safe development setup without committing keys.
Do not disable HTTPS in production.
16. DOCUMENTATION
Create documentation under:
docs/security/
Required documents:

1. SECURITY_ARCHITECTURE.md
2. CRYPTOGRAPHIC_PROTOCOL.md
3. KEY_MANAGEMENT.md
4. API_ENCRYPTION_FLOW.md
5. DIGITAL_SIGNATURE_FLOW.md
6. REPLAY_PROTECTION.md
7. SECURITY_CONFIGURATION.md
8. KEY_ROTATION_GUIDE.md
9. REACT_INTEGRATION.md
10. SPRING_BOOT_INTEGRATION.md
11. SECURITY_TESTING.md
12. DEPLOYMENT_SECURITY.md

Include:

* Architecture diagrams.
* Sequence diagrams.
* Request and response envelope examples.
* Key generation commands.
* Environment configuration.
* Development setup.
* Production setup.
* Troubleshooting.
* Security limitations and threat model.

17. IMPLEMENTATION PHASES
Do not implement everything blindly in one operation.
Follow these phases:
Phase 0: Existing security audit and architecture proposal.
Phase 1: Cryptographic protocol specification and threat model.
Phase 2: Backend key management and configuration.
Phase 3: Spring Boot encryption and signature services.
Phase 4: Client key registration and management.
Phase 5: React Web Crypto integration.
Phase 6: Request encryption and signature verification.
Phase 7: Response encryption and signature verification.
Phase 8: Replay protection and idempotency.
Phase 9: Authentication, authorization and endpoint integration.
Phase 10: Automated tests and regression testing.
Phase 11: Production deployment and documentation.
For every phase:

* Explain the objective.
* Identify files to create or modify.
* Explain why each change is necessary.
* Implement the phase.
* Run relevant tests.
* Report test results.
* Identify risks and unresolved issues.
* Update documentation.

18. CRITICAL IMPLEMENTATION RULES

1. Do not delete or rewrite existing modules unnecessarily.
2. Do not break existing Quiz Master functionality.
3. Do not create duplicate authentication systems.
4. Do not store private keys in React source code.
5. Do not commit private keys or secrets.
6. Do not use RSA directly for large JSON payload encryption.
7. Do not reuse AES-GCM IVs with the same key.
8. Do not use insecure cryptographic algorithms.
9. Do not silently downgrade protected endpoints to plaintext.
10. Do not trust frontend role information.
11. Do not bypass Spring Security.
12. Do not expose private key material through APIs.
13. Do not log decrypted sensitive information.
14. Do not modify production deployment settings without documenting the impact.
15. Do not remove existing API functionality.
16. Do not assume a browser-held private key is immune to XSS.
17. Do not use encryption or signatures as a replacement for HTTPS.
18. Do not trust a client signature as proof of user authorization.

If an architectural decision is uncertain, explain the alternatives and choose the safest practical approach.
If an existing implementation conflicts with this specification, explain the conflict before changing it.
19. FINAL ACCEPTANCE CRITERIA
The implementation is complete only when:

* React can generate and securely retain its client keys.
* Spring Boot can securely register and manage client public keys.
* React can encrypt API request payloads.
* Spring Boot can decrypt and authenticate request payloads.
* Spring Boot can verify client request signatures.
* Spring Boot can encrypt API response payloads.
* React can decrypt and authenticate response payloads.
* React can verify backend response signatures.
* Replay attacks are rejected.
* Key revocation and rotation work.
* Existing authentication and authorization remain functional.
* All existing Quiz Master business modules continue to work.
* Automated cryptographic and regression tests pass.
* Production configuration does not expose private keys or secrets.
* Documentation is complete.

20. HOW TO START
First, inspect my entire existing Quiz Master repository.
Do not immediately modify source code.
Give me:

1. Existing security architecture.
2. Existing authentication and authorization analysis.
3. Current API communication architecture.
4. Current security weaknesses.
5. Proposed RSA + AES architecture.
6. Required backend changes.
7. Required React changes.
8. Required database changes.
9. Key management and deployment strategy.
10. Risks, trade-offs and implementation dependencies.
11. Phase-wise implementation plan.

Identify which endpoints genuinely need application-level encryption and signing. Do not assume every endpoint should use it.
Wait for my approval before modifying source code.
After approval, implement one phase at a time and run tests before moving to the next phase.
