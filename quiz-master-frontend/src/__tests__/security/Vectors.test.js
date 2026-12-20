/**
 * @jest-environment node
 */
// The browser code reproduces the TEST VECTORS of docs/security/16.1-PROTOCOL-SPEC.md (section 17), the same file the Java side checks.
// RSA-PSS signing is randomised, so signatures are VERIFIED; everything else (canonical strings, hashes, AES-GCM, AAD) must match byte for byte.
import { encode, decode } from "../../security/b64url";
import { canonicalPath, canonicalQuery, requestLines, responseLines, popLines, toText, toBytes, aadBytes, EMPTY_BODY_HASH } from "../../security/canonical";
import { aesGcmDecrypt, aesGcmEncrypt, clientKeyId, oaepDecrypt, pssSign, pssVerifySpki, sha256B64 } from "../../security/webcrypto";
import { installNodeCrypto, vectors, importPrivate, spkiOfPublicPem } from "../../testkit/securityHelpers";

installNodeCrypto();
const V = vectors();
const text = (s) => new TextEncoder().encode(s);

describe("base64url", () => {
  test("round trips and is strict", () => {
    for (let n = 0; n < 40; n++) {
      const bytes = Uint8Array.from({ length: n }, (_, i) => (i * 37 + n) & 255);
      expect(Array.from(decode(encode(bytes)))).toEqual(Array.from(bytes));
    }
    expect(encode(text("any carnal pleas"))).not.toMatch(/[=+/]/);
    ["AA==", "A", "AAAAA", "a+b/", "ab cd", "AB", "\u00e9\u00e9\u00e9\u00e9"].forEach((bad) => expect(() => decode(bad)).toThrow());
  });
});

describe("canonical path and query (spec 5.4)", () => {
  test.each(V.pathCases)("path %s", (raw, expected) => {
    if (expected === "REJECT") expect(() => canonicalPath(raw)).toThrow(/SEC_ENVELOPE_INVALID/);
    else expect(canonicalPath(raw)).toBe(expected);
  });
  test.each(V.queryCases)("query %s", (raw, expected) => {
    if (expected === "REJECT") expect(() => canonicalQuery(raw)).toThrow(/SEC_ENVELOPE_INVALID/);
    else expect(canonicalQuery(raw)).toBe(expected);
  });
  test("an empty body hashes to the published constant", async () => {
    expect(await sha256B64(new Uint8Array(0))).toBe(V.emptySha256);
    expect(EMPTY_BODY_HASH).toBe(V.emptySha256);
  });
});

describe("key ids (spec 17.1)", () => {
  test("the client key ids are the first 16 bytes of the SPKI hash", async () => {
    const sig = spkiOfPublicPem("TEST-ONLY-client-sign.public.pem");
    expect(await sha256B64(sig)).toBe(V.cliSigSpkiSha256);
    expect(await clientKeyId("sig", sig)).toBe(V.cliSigKid);
  });
});

describe("R1: encrypted, signed request", () => {
  const r = V.r1;
  const lines = requestLines({
    alg: r.alg, kid: r.kid, ckid: r.ckid, cekid: r.cekid, method: r.method, path: r.path, query: r.query, ts: r.ts, nonce: r.nonce, rid: r.rid, idem: r.idem === "-" ? null : r.idem,
    ctype: r.ctype, ekHash: r.ekHash, iv: r.iv, bodyHash: r.bodyHash,
  });

  test("raw path and query canonicalise to the published values", () => {
    expect(canonicalPath(r.rawPath)).toBe(r.path);
    expect(canonicalQuery(r.rawQuery)).toBe(r.query);
  });
  test("the canonical string, its hash and the AAD match", async () => {
    expect(toText(lines)).toBe(r.canonical);
    expect(await sha256B64(toBytes(lines))).toBe(r.canonicalSha256);
    expect(new TextDecoder().decode(aadBytes(lines))).toBe(r.aad);
    expect(await sha256B64(aadBytes(lines))).toBe(r.aadSha256);
  });
  test("AES-GCM gives the same ciphertext, and the body and ek hashes match", async () => {
    const key = decode(r.aesKey);
    const ct = await aesGcmEncrypt(key, decode(r.iv), aadBytes(lines), decode(r.plaintext));
    expect(encode(ct)).toBe(r.ct);
    expect(await sha256B64(ct)).toBe(r.bodyHash);
    expect(await sha256B64(decode(r.ek))).toBe(r.ekHash);
    expect(encode(await aesGcmDecrypt(key, decode(r.iv), aadBytes(lines), decode(r.ct)))).toBe(r.plaintext);
  });
  test("the wrapped key unwraps with the TEST ONLY server key", async () => {
    const priv = await importPrivate("TEST-ONLY-server-enc.private.pem", { name: "RSA-OAEP", hash: "SHA-256" }, ["decrypt"]);
    expect(encode(await oaepDecrypt(priv, decode(r.ek)))).toBe(r.aesKey);
  });
  test("the Java signature and our own signature both verify", async () => {
    const pub = spkiOfPublicPem("TEST-ONLY-client-sign.public.pem");
    expect(await pssVerifySpki(pub, toBytes(lines), decode(r.sig))).toBe(true);
    expect(await pssVerifySpki(pub, toBytes(lines), decode(V.jca["r1.sig"]))).toBe(true);
    const priv = await importPrivate("TEST-ONLY-client-sign.private.pem", { name: "RSA-PSS", hash: "SHA-256" }, ["sign"]);
    const mine = await pssSign(priv, toBytes(lines));
    expect(mine).toHaveLength(384);
    expect(await pssVerifySpki(pub, toBytes(lines), mine)).toBe(true);
    const tampered = new Uint8Array(toBytes(lines));
    tampered[tampered.length - 1] ^= 1;
    expect(await pssVerifySpki(pub, tampered, decode(r.sig))).toBe(false);
  });
});

describe("R2: sign-only GET with a query", () => {
  const r = V.r2;
  const lines = requestLines({
    alg: "-|-|PS256", kid: null, ckid: V.cliSigKid, cekid: null, method: r.method, path: r.path, query: r.query, ts: r.ts, nonce: r.nonce, rid: r.rid, idem: null, ctype: null, ekHash: null, iv: null,
    bodyHash: r.bodyHash,
  });
  test("canonical string and signatures", async () => {
    expect(canonicalQuery(r.rawQuery)).toBe(r.query);
    expect(toText(lines)).toBe(r.canonical);
    expect(await sha256B64(toBytes(lines))).toBe(r.canonicalSha256);
    const pub = spkiOfPublicPem("TEST-ONLY-client-sign.public.pem");
    expect(await pssVerifySpki(pub, toBytes(lines), decode(r.sig))).toBe(true);
    expect(await pssVerifySpki(pub, toBytes(lines), decode(V.jca["r2.sig"]))).toBe(true);
  });
});

describe("S1: encrypted, signed response", () => {
  const s = V.s1;
  const lines = responseLines({
    alg: "A256GCM|RSA-OAEP-256|PS256", kid: V.srvSignKid, ckid: V.cliSigKid, cekid: V.cliEncKid, method: V.r1.method, path: V.r1.path, query: V.r1.query, ts: s.ts, respId: s.respId, rid: V.r1.rid,
    status: s.status, ctype: s.ctype, ekHash: s.ekHash, iv: s.iv, bodyHash: s.bodyHash,
  });
  test("canonical string, AAD, ciphertext and signature", async () => {
    expect(toText(lines)).toBe(s.canonical);
    expect(await sha256B64(toBytes(lines))).toBe(s.canonicalSha256);
    expect(await sha256B64(aadBytes(lines))).toBe(s.aadSha256);
    expect(encode(await aesGcmEncrypt(decode(s.aesKey), decode(s.iv), aadBytes(lines), decode(s.plaintext)))).toBe(s.ct);
    const pub = spkiOfPublicPem("TEST-ONLY-server-sign.public.pem");
    expect(await pssVerifySpki(pub, toBytes(lines), decode(s.sig))).toBe(true);
    expect(await pssVerifySpki(pub, toBytes(lines), decode(V.jca["s1.sig"]))).toBe(true);
  });
  test("the client unwraps the response key with its own TEST ONLY encryption key", async () => {
    const priv = await importPrivate("TEST-ONLY-client-enc.private.pem", { name: "RSA-OAEP", hash: "SHA-256" }, ["decrypt"]);
    expect(encode(await oaepDecrypt(priv, decode(s.ek)))).toBe(s.aesKey);
  });
});

describe("P1: registration proof of possession", () => {
  const p = V.p1;
  test("canonical string, signatures and the encryption-key proof", async () => {
    const sigSpki = spkiOfPublicPem("TEST-ONLY-client-sign.public.pem");
    const encSpki = spkiOfPublicPem("TEST-ONLY-client-enc.public.pem");
    const lines = popLines({
      purpose: "REGISTER", challengeId: p.challengeId, challenge: p.challenge, deviceId: null, sigKid: V.cliSigKid, sigSpkiHash: V.cliSigSpkiSha256, encKid: V.cliEncKid, encSpkiHash: V.cliEncSpkiSha256,
    });
    expect(toText(lines)).toBe(p.canonical);
    expect(await sha256B64(toBytes(lines))).toBe(p.canonicalSha256);
    expect(await clientKeyId("enc", encSpki)).toBe(V.cliEncKid);
    expect(await pssVerifySpki(sigSpki, toBytes(lines), decode(p.sig))).toBe(true);
    expect(await pssVerifySpki(sigSpki, toBytes(lines), decode(V.jca["p1.sig"]))).toBe(true);
    const encPriv = await importPrivate("TEST-ONLY-client-enc.private.pem", { name: "RSA-OAEP", hash: "SHA-256" }, ["decrypt"]);
    expect(encode(await oaepDecrypt(encPriv, decode(p.encProof)))).toBe(p.encProofSecret);
  });
});
