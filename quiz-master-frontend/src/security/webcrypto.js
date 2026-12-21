/* global globalThis */
// Thin wrapper over Web Crypto for qm-sec/1 (spec section 3). Nothing here runs at import time; every function asks for crypto when it is called.
import { encode } from "./b64url";

export const notReady = (why) => {
  const e = new Error(`SEC_CLIENT_NOT_READY: ${why}`);
  e.code = "SEC_CLIENT_NOT_READY";
  return e;
};

const subtle = () => {
  const c = typeof globalThis !== "undefined" ? globalThis.crypto : null;
  if (!c || !c.subtle) throw notReady("Web Crypto is not available");
  return c.subtle;
};

export const randomBytes = (n) => {
  const c = globalThis.crypto;
  if (!c || !c.getRandomValues) throw notReady("random numbers are not available");
  return c.getRandomValues(new Uint8Array(n));
};

/** UUID v4, lower case (spec section 2). */
export const uuid4 = () => {
  const b = randomBytes(16);
  b[6] = (b[6] & 0x0f) | 0x40;
  b[8] = (b[8] & 0x3f) | 0x80;
  const h = Array.from(b, (x) => x.toString(16).padStart(2, "0")).join("");
  return `${h.slice(0, 8)}-${h.slice(8, 12)}-${h.slice(12, 16)}-${h.slice(16, 20)}-${h.slice(20)}`;
};

/** 22-character nonce (16 random bytes). */
export const newNonce = () => encode(randomBytes(16));

const view = (data) => (data instanceof Uint8Array ? data : new Uint8Array(data));

export const sha256 = async (data) => new Uint8Array(await subtle().digest("SHA-256", view(data)));
export const sha256B64 = async (data) => encode(await sha256(data));

const PSS = { name: "RSA-PSS", saltLength: 32 };
const SIG_ALG = { name: "RSA-PSS", modulusLength: 3072, publicExponent: new Uint8Array([1, 0, 1]), hash: "SHA-256" };
const ENC_ALG = { name: "RSA-OAEP", modulusLength: 3072, publicExponent: new Uint8Array([1, 0, 1]), hash: "SHA-256" };

/** Private keys are generated non-exportable (spec 3.2); the public half is always exportable. */
export const generateSigPair = () => subtle().generateKey(SIG_ALG, false, ["sign", "verify"]);
export const generateEncPair = () => subtle().generateKey(ENC_ALG, false, ["encrypt", "decrypt"]);
export const exportSpki = async (publicKey) => new Uint8Array(await subtle().exportKey("spki", publicKey));

/** D5: prefix + base64url(first 16 bytes of SHA-256(SPKI DER)). */
export const clientKeyId = async (kind, spki) => `dev-${kind}-${encode((await sha256(spki)).slice(0, 16))}`;

export const pssSign = async (privateKey, bytes) => new Uint8Array(await subtle().sign(PSS, privateKey, view(bytes)));

export const importSigSpki = (spki) => subtle().importKey("spki", view(spki), { name: "RSA-PSS", hash: "SHA-256" }, false, ["verify"]);
export const importEncSpki = (spki) => subtle().importKey("spki", view(spki), { name: "RSA-OAEP", hash: "SHA-256" }, false, ["encrypt"]);

/** Verifies an RSA-PSS (SHA-256, salt 32) signature made with the key in `spki`; false on any failure. */
export const pssVerifySpki = async (spki, bytes, signature) => {
  try {
    const key = await importSigSpki(spki);
    return await subtle().verify(PSS, key, view(signature), view(bytes));
  } catch (e) {
    return false;
  }
};

export const oaepDecrypt = async (privateKey, bytes) => new Uint8Array(await subtle().decrypt({ name: "RSA-OAEP" }, privateKey, view(bytes)));
export const oaepEncrypt = async (spki, bytes) => new Uint8Array(await subtle().encrypt({ name: "RSA-OAEP" }, await importEncSpki(spki), view(bytes)));

/** AES-256-GCM, 128-bit tag; the result of encrypt is ciphertext||tag. Used by 16.6 and 16.7; here so the vectors prove the byte format now. */
export const aesGcmEncrypt = async (rawKey, iv, aad, plaintext) => {
  const key = await subtle().importKey("raw", view(rawKey), "AES-GCM", false, ["encrypt"]);
  return new Uint8Array(await subtle().encrypt({ name: "AES-GCM", iv: view(iv), additionalData: view(aad), tagLength: 128 }, key, view(plaintext)));
};
export const aesGcmDecrypt = async (rawKey, iv, aad, ciphertext) => {
  const key = await subtle().importKey("raw", view(rawKey), "AES-GCM", false, ["decrypt"]);
  return new Uint8Array(await subtle().decrypt({ name: "AES-GCM", iv: view(iv), additionalData: view(aad), tagLength: 128 }, key, view(ciphertext)));
};
