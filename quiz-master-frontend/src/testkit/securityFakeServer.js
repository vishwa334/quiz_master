// A small stand-in for the Phase 16.4 backend, driven through an axios adapter. It uses the TEST ONLY server signing key, so a pinned client
// accepts its answers. It verifies the client's proof of possession and seals exactly as the real server does (spec 5, 7, 9).
import axios from "axios";
import { decode, encode } from "../security/b64url";
import { popLines, requestLines, responseLines, toBytes } from "../security/canonical";
import { oaepEncrypt, pssSign, pssVerifySpki, sha256, sha256B64, uuid4, randomBytes } from "../security/webcrypto";
import { importPrivate, spkiOfPublicPem, vectors } from "./securityHelpers";

export const V = vectors();
export const PIN = `${V.srvSignKid}:${V.srvSignSpkiSha256}`;

const header = (config, name) => {
  const h = config.headers;
  const v = h && typeof h.get === "function" ? h.get(name) : h ? h[name] : undefined;
  return v === undefined || v === null ? null : String(v);
};
export const bytesOf = (data) => (data === undefined || data === null ? new Uint8Array(0) : typeof data === "string" ? new TextEncoder().encode(data) : new Uint8Array(data.buffer ? data.buffer.slice(data.byteOffset, data.byteOffset + data.byteLength) : data));
const pathOf = (config) => new URL(config.url, "http://localhost").pathname;
const queryOf = (config) => new URL(config.url, "http://localhost").search.replace(/^\?/, "");

export const createFakeServer = ({ enabled = true, tamperActivateSignature = false, deviceLimit = false, keysStatus = 200 } = {}) => {
  const server = { log: [], devices: new Map(), challenges: new Map(), tamperActivateSignature, deviceLimit, enabled, keysStatus };
  let signKey = null;
  const serverSignKey = async () => signKey || (signKey = await importPrivate("TEST-ONLY-server-sign.private.pem", { name: "RSA-PSS", hash: "SHA-256" }, ["sign"]));

  const seal = async (config, status, bodyObj, extraHeaders = {}) => {
    const body = new TextEncoder().encode(JSON.stringify(bodyObj));
    const ckid = header(config, "QM-Sec-Ckid");
    const rid = header(config, "QM-Sec-Rid");
    const respId = uuid4();
    const ts = String(Date.now());
    const lines = responseLines({
      alg: "-|-|PS256", kid: V.srvSignKid, ckid, cekid: null, method: config.method.toUpperCase(), path: pathOf(config), query: queryOf(config) ? queryOf(config) : "-", ts, respId, rid, status,
      ctype: "application/json", ekHash: null, iv: null, bodyHash: await sha256B64(body),
    });
    let sig = encode(await pssSign(await serverSignKey(), toBytes(lines)));
    if (extraHeaders.tamper) sig = sig.slice(0, -4) + (sig.slice(-4) === "AAAA" ? "BBBB" : "AAAA");
    return {
      status, statusText: "", config, request: {},
      data: body.buffer.slice(body.byteOffset, body.byteOffset + body.byteLength),
      headers: {
        "qm-sec-version": "qm-sec/1", "qm-sec-alg": "-|-|PS256", "qm-sec-kid": V.srvSignKid, "qm-sec-ckid": ckid || "-", "qm-sec-cekid": "-", "qm-sec-ts": ts, "qm-sec-resp-id": respId,
        "qm-sec-rid": rid || "-", "qm-sec-content-type": "application/json", "qm-sec-sig": sig,
      },
    };
  };
  const plain = (config, status, obj) => ({ status, statusText: "", config, request: {}, headers: { "content-type": "application/json" }, data: JSON.stringify(obj) });

  const respond = async (config) => {
    const method = config.method.toUpperCase();
    const path = pathOf(config);
    server.log.push({ method, path, query: queryOf(config), headers: config.headers });
    if (method === "GET" && path === "/api/security/keys") {
      if (server.keysStatus !== 200) return plain(config, server.keysStatus, { error: { code: "X" } });
      if (!server.enabled) return plain(config, 200, { protocols: ["qm-sec/1"], enabled: false, serverTime: Date.now(), modes: {}, keys: [], policy: [] });
      const spki = spkiOfPublicPem("TEST-ONLY-server-sign.public.pem");
      return seal(config, 200, {
        protocols: ["qm-sec/1"], enabled: true, serverTime: Date.now(), modes: { group1: "report-only", group2: "report-only" }, reportOnlyUntil: "2027-01-01", autosaveSignOnly: false,
        keys: [{ kid: V.srvEncKid, use: "enc", alg: "RSA-OAEP-256", bits: 3072, spki: encode(spkiOfPublicPem("TEST-ONLY-server-enc.public.pem")), status: "ACTIVE" },
          { kid: V.srvSignKid, use: "sig", alg: "PS256", bits: 3072, spki: encode(spki), status: "ACTIVE" }],
        policy: [],
      });
    }
    if (method === "POST" && path === "/api/security/devices/challenges") {
      const id = uuid4();
      const challenge = encode(randomBytes(32));
      server.challenges.set(id, challenge);
      return plain(config, 201, { challengeId: id, challenge, expiresAt: new Date(Date.now() + 300000).toISOString().replace(/\.\d+Z$/, "Z") });
    }
    if (method === "POST" && path === "/api/security/devices") {
      const body = typeof config.data === "string" ? JSON.parse(config.data) : config.data;
      if (server.deviceLimit) return plain(config, 409, { error: { code: "SEC_DEVICE_LIMIT", message: "Too many devices", data: { limit: 10, active: 10 } } });
      const challenge = server.challenges.get(body.challengeId);
      server.challenges.delete(body.challengeId);
      const sigSpki = decode(body.sigKey.spki);
      const encSpki = decode(body.encKey.spki);
      const lines = popLines({ purpose: "REGISTER", challengeId: body.challengeId, challenge, deviceId: null, sigKid: body.sigKey.kid, sigSpkiHash: await sha256B64(sigSpki), encKid: body.encKey.kid, encSpkiHash: await sha256B64(encSpki) });
      if (!challenge || !(await pssVerifySpki(sigSpki, toBytes(lines), decode(body.popSig)))) return plain(config, 400, { error: { code: "SEC_REGISTRATION_INVALID" } });
      const secret = randomBytes(32);
      const deviceId = uuid4();
      server.devices.set(deviceId, { sigKid: body.sigKey.kid, encKid: body.encKey.kid, sigSpki, secretHash: await sha256B64(secret), label: body.label, status: "PENDING" });
      return plain(config, 201, { deviceId, status: "PENDING", sigKid: body.sigKey.kid, encKid: body.encKey.kid, encProof: encode(await oaepEncrypt(encSpki, secret)), activateBy: "2026-12-20T10:05:00Z" });
    }
    const m = /^\/api\/security\/devices\/([0-9a-f-]+)\/activate$/.exec(path);
    if (method === "POST" && m) {
      const dev = server.devices.get(m[1]);
      const bodyBytes = bytesOf(config.data);
      if (!dev || header(config, "QM-Sec-Ckid") !== dev.sigKid || header(config, "QM-Sec-Version") !== "qm-sec/1") return plain(config, 403, { error: { code: "SEC_DEVICE_NOT_REGISTERED" } });
      const lines = requestLines({
        alg: header(config, "QM-Sec-Alg"), kid: null, ckid: header(config, "QM-Sec-Ckid"), cekid: header(config, "QM-Sec-Cekid") === "-" ? null : header(config, "QM-Sec-Cekid"), method, path, query: queryOf(config) || "-",
        ts: header(config, "QM-Sec-Ts"), nonce: header(config, "QM-Sec-Nonce"), rid: header(config, "QM-Sec-Rid"), idem: null, ctype: header(config, "QM-Sec-Content-Type"), ekHash: null, iv: null, bodyHash: await sha256B64(bodyBytes),
      });
      if (header(config, "QM-Sec-Cekid") !== dev.encKid || !(await pssVerifySpki(dev.sigSpki, toBytes(lines), decode(header(config, "QM-Sec-Sig"))))) return plain(config, 401, { error: { code: "SEC_SIGNATURE_INVALID" } });
      const proof = JSON.parse(new TextDecoder().decode(bodyBytes)).encProof;
      if ((await sha256B64(decode(proof))) !== dev.secretHash) return plain(config, 400, { error: { code: "SEC_ACTIVATION_INVALID" } });
      dev.status = "ACTIVE";
      return seal(config, 200, { deviceId: m[1], label: dev.label, status: "ACTIVE", sigKid: dev.sigKid, encKid: dev.encKid, expiresAt: new Date(Date.now() + 90 * 86400000).toISOString().replace(/\.\d+Z$/, "Z") },
        { tamper: server.tamperActivateSignature });
    }
    if (method === "DELETE" && /^\/api\/security\/devices\/[0-9a-f-]+$/.test(path)) {
      server.log[server.log.length - 1].revoked = path.split("/").pop();
      return { status: 204, statusText: "", config, request: {}, headers: {}, data: "" };
    }
    return plain(config, 200, { ok: true });
  };

  /** Installs this server as axios's default adapter (axios.create() instances copy it). */
  server.install = () => {
    axios.defaults.adapter = async (config) => {
      const res = await respond(config);
      const ok = config.validateStatus ? config.validateStatus(res.status) : res.status >= 200 && res.status < 300;
      if (ok) return res;
      throw new axios.AxiosError(`Request failed with status code ${res.status}`, "ERR_BAD_REQUEST", config, res.request, res);
    };
  };
  return server;
};
