// Envelope of qm-sec/1 (spec 4, 5, 7.2): sign-only (16.5) and encrypted (16.6/16.7) requests, and opening of signed or encrypted responses.
import { decode, encode } from "./b64url";
import { aadBytes, canonicalPath, canonicalQuery, requestLines, responseLines, toBytes, EMPTY_BODY_HASH } from "./canonical";
import { aesGcmDecrypt, aesGcmEncrypt, newNonce, oaepDecrypt, oaepEncrypt, pssSign, pssVerifySpki, randomBytes, sha256B64, uuid4 } from "./webcrypto";

export const SIGN_ONLY_ALG = "-|-|PS256";
export const ENCRYPTED_ALG = "A256GCM|RSA-OAEP-256|PS256";
export const MAX_SKEW_MS = 120000;

const parts = (url) => {
  const u = new URL(url, typeof window !== "undefined" && window.location ? window.location.origin : "http://localhost");
  return { path: canonicalPath(u.pathname), query: canonicalQuery(u.search.replace(/^\?/, "")) };
};

/**
 * Builds a sign-only request. Returns {headers, body, remembered}: send `body` exactly as it is (bytes, or null), with `headers`;
 * `remembered` is what verifyResponse needs later.
 */
export const buildSignOnly = async ({ method, url, bodyBytes = null, contentType = null, ckid, cekid = null, signKey, offsetMs = 0, now = Date.now() }) => {
  const { path, query } = parts(url);
  const m = method.toUpperCase();
  const ts = now + offsetMs;
  const rid = uuid4();
  const nonce = newNonce();
  const ctype = bodyBytes && bodyBytes.length ? contentType : null;
  const bodyHash = bodyBytes && bodyBytes.length ? await sha256B64(bodyBytes) : EMPTY_BODY_HASH;
  const lines = requestLines({ alg: SIGN_ONLY_ALG, kid: null, ckid, cekid, method: m, path, query, ts, nonce, rid, idem: null, ctype, ekHash: null, iv: null, bodyHash });
  const sig = encode(await pssSign(signKey, toBytes(lines)));
  const headers = {
    "QM-Sec-Version": "qm-sec/1",
    "QM-Sec-Alg": SIGN_ONLY_ALG,
    "QM-Sec-Kid": "-",
    "QM-Sec-Ckid": ckid,
    "QM-Sec-Cekid": cekid || "-",
    "QM-Sec-Ts": String(ts),
    "QM-Sec-Nonce": nonce,
    "QM-Sec-Rid": rid,
    "QM-Sec-Content-Type": ctype || "-",
    "QM-Sec-Sig": sig,
  };
  if (ctype) headers["Content-Type"] = ctype;
  return { headers, body: bodyBytes && bodyBytes.length ? bodyBytes : null, remembered: { rid, method: m, path, query, ckid, cekid: cekid || null, ts } };
};

const header = (headers, name) => {
  if (!headers) return null;
  if (typeof headers.get === "function") return headers.get(name);
  const lower = name.toLowerCase();
  const key = Object.keys(headers).find((k) => k.toLowerCase() === lower);
  return key ? headers[key] : null;
};

/**
 * 7.2 for a sign-only answer: rebuilds the response canonical string from the REMEMBERED request values and verifies the signature
 * with a pinned server signing key. `pinnedSpki` maps a server signing kid to its SPKI bytes (only keys that passed the pin check).
 * Resolves to true only when everything checks; never throws.
 */
export const verifySignedResponse = async ({ status, headers, bodyBytes, remembered, pinnedSpki, offsetMs = 0, now = Date.now() }) => {
  try {
    if (header(headers, "QM-Sec-Version") !== "qm-sec/1") return false;
    if (header(headers, "QM-Sec-Alg") !== SIGN_ONLY_ALG) return false;
    const kid = header(headers, "QM-Sec-Kid");
    const spki = pinnedSpki.get(kid);
    if (!spki) return false;
    const ts = header(headers, "QM-Sec-Ts");
    if (!/^[1-9][0-9]{0,15}$/.test(ts || "")) return false;
    if (Math.abs(Number(ts) - (now + offsetMs)) > MAX_SKEW_MS) return false;
    const sig = decode(header(headers, "QM-Sec-Sig") || "");
    const ctype = header(headers, "QM-Sec-Content-Type");
    const lines = responseLines({
      alg: SIGN_ONLY_ALG, kid, ckid: remembered.ckid, cekid: header(headers, "QM-Sec-Cekid") || null, method: remembered.method, path: remembered.path, query: remembered.query,
      ts, respId: header(headers, "QM-Sec-Resp-Id"), rid: remembered.rid, status, ctype: ctype === "-" ? null : ctype, ekHash: null, iv: null,
      bodyHash: bodyBytes && bodyBytes.byteLength ? await sha256B64(bodyBytes) : EMPTY_BODY_HASH,
    });
    return await pssVerifySpki(spki, toBytes(lines), sig);
  } catch (e) {
    return false;
  }
};

/**
 * The general request builder (16.6): sign-only or encrypted, with an optional Idempotency-Key. `serverEnc` = {kid, spki} of the server key that wraps the AES key.
 * Returns {headers, body, remembered} like buildSignOnly; the body is the ciphertext when encrypted. The HTTP Content-Type is set in `headers`.
 */
export const buildRequest = async ({ method, url, bodyBytes = null, contentType = null, ckid, cekid = null, signKey, offsetMs = 0, now = Date.now(), encrypt = false, serverEnc = null, idem = null }) => {
  const { path, query } = parts(url);
  const m = method.toUpperCase();
  const ts = now + offsetMs;
  const rid = uuid4();
  const nonce = newNonce();
  const hasBody = !!(bodyBytes && bodyBytes.length);
  const ctype = hasBody ? contentType : null;
  const alg = encrypt ? ENCRYPTED_ALG : SIGN_ONLY_ALG;
  let ek = null;
  let iv = null;
  let ekHash = null;
  let aesKey = null;
  if (encrypt) {
    aesKey = randomBytes(32);
    iv = randomBytes(12);
    ek = await oaepEncrypt(serverEnc.spki, aesKey);
    ekHash = await sha256B64(ek);
  }
  const draft = { alg, kid: encrypt ? serverEnc.kid : null, ckid, cekid, method: m, path, query, ts, nonce, rid, idem, ctype, ekHash, iv: iv ? encode(iv) : null, bodyHash: EMPTY_BODY_HASH };
  let payload = hasBody ? bodyBytes : null;
  if (encrypt) payload = await aesGcmEncrypt(aesKey, iv, aadBytes(requestLines(draft)), hasBody ? bodyBytes : new Uint8Array(0));
  draft.bodyHash = payload && payload.length ? await sha256B64(payload) : EMPTY_BODY_HASH;
  const sig = encode(await pssSign(signKey, toBytes(requestLines(draft))));
  const headers = {
    "QM-Sec-Version": "qm-sec/1",
    "QM-Sec-Alg": alg,
    "QM-Sec-Kid": encrypt ? serverEnc.kid : "-",
    "QM-Sec-Ckid": ckid,
    "QM-Sec-Cekid": cekid || "-",
    "QM-Sec-Ts": String(ts),
    "QM-Sec-Nonce": nonce,
    "QM-Sec-Rid": rid,
    "QM-Sec-Content-Type": ctype || "-",
    "QM-Sec-Sig": sig,
  };
  if (encrypt) {
    headers["QM-Sec-Ek"] = encode(ek);
    headers["QM-Sec-Iv"] = encode(iv);
    headers["Content-Type"] = "application/qm-sec";
  } else if (ctype) {
    headers["Content-Type"] = ctype;
  }
  if (idem) headers["Idempotency-Key"] = idem;
  return { headers, body: payload && payload.length ? payload : null, remembered: { rid, method: m, path, query, ckid, cekid: cekid || null, ts } };
};

/**
 * 7.2 for a sign-only or encrypted answer. Resolves to {ok:true, plain, ctype, encrypted} or {ok:false, reason}; never throws.
 * reasons: "unknown-kid" (the caller refetches the key set once), "invalid" (anything else, with no detail on purpose).
 */
export const openResponse = async ({ status, headers, bodyBytes, remembered, pinnedSpki, offsetMs = 0, encPrivateKey = null, now = Date.now() }) => {
  try {
    if (header(headers, "QM-Sec-Version") !== "qm-sec/1") return { ok: false, reason: "invalid" };
    const alg = header(headers, "QM-Sec-Alg");
    const encrypted = alg === ENCRYPTED_ALG;
    if (!encrypted && alg !== SIGN_ONLY_ALG) return { ok: false, reason: "invalid" };
    const kid = header(headers, "QM-Sec-Kid");
    const spki = pinnedSpki.get(kid);
    if (!spki) return { ok: false, reason: "unknown-kid" };
    const ts = header(headers, "QM-Sec-Ts");
    if (!/^[1-9][0-9]{0,15}$/.test(ts || "")) return { ok: false, reason: "invalid" };
    if (Math.abs(Number(ts) - (now + offsetMs)) > MAX_SKEW_MS) return { ok: false, reason: "invalid" };
    const sig = decode(header(headers, "QM-Sec-Sig") || "");
    const ctype = header(headers, "QM-Sec-Content-Type");
    const cekid = header(headers, "QM-Sec-Cekid");
    const ek = encrypted ? header(headers, "QM-Sec-Ek") : null;
    const iv = encrypted ? header(headers, "QM-Sec-Iv") : null;
    if (encrypted && (!ek || !iv || !encPrivateKey || cekid !== remembered.cekid)) return { ok: false, reason: "invalid" };
    const lines = responseLines({
      alg, kid, ckid: remembered.ckid, cekid: cekid === "-" ? null : cekid, method: remembered.method, path: remembered.path, query: remembered.query, ts,
      respId: header(headers, "QM-Sec-Resp-Id"), rid: remembered.rid, status, ctype: ctype === "-" ? null : ctype, ekHash: encrypted ? await sha256B64(decode(ek)) : null, iv: encrypted ? iv : null,
      bodyHash: bodyBytes && bodyBytes.byteLength ? await sha256B64(bodyBytes) : EMPTY_BODY_HASH,
    });
    if (!(await pssVerifySpki(spki, toBytes(lines), sig))) return { ok: false, reason: "invalid" };
    if (!encrypted) return { ok: true, plain: bodyBytes && bodyBytes.byteLength ? new Uint8Array(bodyBytes) : new Uint8Array(0), ctype: ctype === "-" ? null : ctype, encrypted: false };
    const aes = await oaepDecrypt(encPrivateKey, decode(ek));
    if (aes.length !== 32) return { ok: false, reason: "invalid" };
    const plain = await aesGcmDecrypt(aes, decode(iv), aadBytes(lines), bodyBytes);
    return { ok: true, plain, ctype: ctype === "-" ? null : ctype, encrypted: true };
  } catch (e) {
    return { ok: false, reason: "invalid" };
  }
};
