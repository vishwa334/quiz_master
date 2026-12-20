// Sign-only envelope of qm-sec/1 (spec 4, 5, 7.2): build a signed request, verify a signed response. Encryption comes in 16.6/16.7.
import { decode, encode } from "./b64url";
import { canonicalPath, canonicalQuery, requestLines, responseLines, toBytes, EMPTY_BODY_HASH } from "./canonical";
import { newNonce, pssSign, pssVerifySpki, sha256B64, uuid4 } from "./webcrypto";

export const SIGN_ONLY_ALG = "-|-|PS256";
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
