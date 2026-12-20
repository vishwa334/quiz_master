// Shared helpers of the qm-sec/1 tests (not a test file). Node's Web Crypto stands in for the browser's.
const fs = require("fs");
const path = require("path");
const util = require("util");
const nodeCrypto = require("crypto");

const FIX = path.join(__dirname, "..", "security", "__fixtures__");

exports.installNodeCrypto = () => {
  if (!globalThis.crypto || !globalThis.crypto.subtle) globalThis.crypto = nodeCrypto.webcrypto;
  if (!globalThis.TextEncoder) globalThis.TextEncoder = util.TextEncoder;
  if (!globalThis.TextDecoder) globalThis.TextDecoder = util.TextDecoder;
};
exports.vectors = () => JSON.parse(fs.readFileSync(path.join(FIX, "vectors.json"), "utf8"));
exports.pem = (name) => fs.readFileSync(path.join(FIX, name), "utf8");
const der = (pemText) => Buffer.from(pemText.replace(/-----[^-]+-----/g, "").replace(/\s+/g, ""), "base64");
exports.der = der;
exports.importPrivate = (name, algorithm, usages) => globalThis.crypto.subtle.importKey("pkcs8", der(exports.pem(name)), algorithm, false, usages);
exports.spkiOfPublicPem = (name) => new Uint8Array(der(exports.pem(name)));
exports.nodeCrypto = nodeCrypto;
