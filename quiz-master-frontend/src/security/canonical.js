// Canonical strings of qm-sec/1 (spec section 5). Pure functions, no browser APIs except TextEncoder/TextDecoder.
export const VERSION = "qm-sec/1";
export const EMPTY_BODY_HASH = "47DEQpj8HBSa-_TImW-5JCeuQeRkm5NMpJWZG3hSuFU";

const bad = (what) => {
  const e = new Error(`SEC_ENVELOPE_INVALID: ${what}`);
  e.code = "SEC_ENVELOPE_INVALID";
  return e;
};

const HEX = "0123456789ABCDEF";
const pct = (b) => `%${HEX[b >> 4]}${HEX[b & 15]}`;
const isUnreserved = (b) => (b >= 48 && b <= 57) || (b >= 65 && b <= 90) || (b >= 97 && b <= 122) || b === 45 || b === 46 || b === 95 || b === 126;
const PATH_EXTRA = "!$&'()*+,;=:@/";
const hexVal = (c) => {
  if (c >= 48 && c <= 57) return c - 48;
  if (c >= 65 && c <= 70) return c - 55;
  if (c >= 97 && c <= 102) return c - 87;
  return -1;
};

/** 5.2: raw path -> canonical path (throws SEC_ENVELOPE_INVALID). */
export const canonicalPath = (raw) => {
  if (typeof raw !== "string" || raw[0] !== "/" || raw.length > 2048 || /[?#]/.test(raw)) throw bad("path");
  const bytes = new TextEncoder().encode(raw);
  let out = "";
  for (let i = 0; i < bytes.length; i++) {
    const b = bytes[i];
    if (b === 0x25) {
      const h = hexVal(bytes[i + 1]);
      const l = hexVal(bytes[i + 2]);
      if (h < 0 || l < 0) throw bad("percent escape");
      const v = h * 16 + l;
      if (v === 0x2f || v === 0x5c || v === 0) throw bad("encoded separator");
      out += isUnreserved(v) ? String.fromCharCode(v) : pct(v);
      i += 2;
    } else if (b < 0x80 && (isUnreserved(b) || PATH_EXTRA.includes(String.fromCharCode(b)))) {
      out += String.fromCharCode(b);
    } else {
      out += pct(b);
    }
  }
  const segments = out.slice(1).split("/");
  segments.forEach((seg, idx) => {
    if (seg === "." || seg === "..") throw bad("dot segment");
    if (seg === "" && idx !== segments.length - 1) throw bad("empty segment");
  });
  return out;
};

const formDecode = (text) => {
  const bytes = [];
  const enc = new TextEncoder();
  const chars = Array.from(text); // by code point, so a surrogate pair stays whole
  for (let i = 0; i < chars.length; i++) {
    const c = chars[i];
    if (c === "+") bytes.push(0x20);
    else if (c === "%") {
      const h = i + 1 < chars.length ? hexVal(chars[i + 1].charCodeAt(0)) : -1;
      const l = i + 2 < chars.length ? hexVal(chars[i + 2].charCodeAt(0)) : -1;
      if (h < 0 || l < 0) throw bad("percent escape in query");
      bytes.push(h * 16 + l);
      i += 2;
    } else enc.encode(c).forEach((b) => bytes.push(b));
  }
  try {
    return new TextDecoder("utf-8", { fatal: true }).decode(new Uint8Array(bytes));
  } catch (e) {
    throw bad("query is not UTF-8");
  }
};

const formEncode = (s) => {
  let out = "";
  new TextEncoder().encode(s).forEach((b) => {
    out += isUnreserved(b) ? String.fromCharCode(b) : pct(b);
  });
  return out;
};

/** 5.3: raw query (no leading '?') -> canonical query, "-" when there is none. */
export const canonicalQuery = (raw) => {
  if (raw === null || raw === undefined || raw === "") return "-";
  const pairs = [];
  String(raw)
    .split("&")
    .filter((p) => p !== "")
    .forEach((piece) => {
      const eq = piece.indexOf("=");
      const name = eq < 0 ? piece : piece.slice(0, eq);
      const value = eq < 0 ? "" : piece.slice(eq + 1);
      pairs.push([formEncode(formDecode(name)), formEncode(formDecode(value))]);
    });
  if (pairs.length === 0) return "-";
  pairs.sort((a, b) => (a[0] < b[0] ? -1 : a[0] > b[0] ? 1 : a[1] < b[1] ? -1 : a[1] > b[1] ? 1 : 0));
  return pairs.map(([n, v]) => `${n}=${v}`).join("&");
};

const dash = (v) => (v === null || v === undefined || v === "" ? "-" : String(v));

/** 5.5: the 17 request lines. `p` carries the values as sent; absent values are "-". */
export const requestLines = (p) => [
  VERSION, "REQ", p.alg, dash(p.kid), p.ckid, dash(p.cekid), p.method, p.path, p.query, String(p.ts), p.nonce, p.rid, dash(p.idem), dash(p.ctype), dash(p.ekHash), dash(p.iv), p.bodyHash,
];

/** 5.6: the 17 response lines. */
export const responseLines = (p) => [
  VERSION, "RES", p.alg, p.kid, dash(p.ckid), dash(p.cekid), p.method, p.path, p.query, String(p.ts), p.respId, dash(p.rid), String(p.status).padStart(3, "0"), dash(p.ctype), dash(p.ekHash), dash(p.iv), p.bodyHash,
];

export const toText = (lines) => lines.join("\n");
export const toBytes = (lines) => new TextEncoder().encode(toText(lines));
/** 5.7: AAD = the first 14 lines. */
export const aadBytes = (lines) => new TextEncoder().encode(lines.slice(0, 14).join("\n"));

/** 9.2: the proof-of-possession string (9 lines). `deviceId` is "-" for REGISTER. */
export const popLines = ({ purpose, challengeId, challenge, deviceId, sigKid, sigSpkiHash, encKid, encSpkiHash }) => [
  VERSION, purpose, challengeId, challenge, dash(deviceId), sigKid, sigSpkiHash, encKid, encSpkiHash,
];
