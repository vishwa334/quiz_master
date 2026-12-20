// Build-time settings of the browser side of qm-sec/1. Everything is off unless server key pins are configured (spec 8.1, D9).
const PIN_KID = /^[A-Za-z0-9._-]{1,64}$/;
const PIN_HASH = /^[A-Za-z0-9_-]{43}$/;

/** REACT_APP_QMSEC_PINS = "kid:spkiSha256,kid:spkiSha256" -> Map(kid -> base64url SHA-256 of the SPKI). Malformed entries are ignored. */
export const pins = () => {
  const map = new Map();
  String(process.env.REACT_APP_QMSEC_PINS || "")
    .split(",")
    .map((s) => s.trim())
    .filter(Boolean)
    .forEach((entry) => {
      const at = entry.indexOf(":");
      if (at < 1) return;
      const kid = entry.slice(0, at);
      const hash = entry.slice(at + 1);
      if (PIN_KID.test(kid) && PIN_HASH.test(hash)) map.set(kid, hash);
    });
  return map;
};

/** With true, a key set that cannot be verified is a hard failure; with false it is treated as "not enabled". */
export const required = () => String(process.env.REACT_APP_QMSEC_REQUIRED || "").trim().toLowerCase() === "true";

/** The browser does nothing at all (no request, no key, no storage access) unless at least one pin is configured. */
export const isConfigured = () => pins().size > 0;
