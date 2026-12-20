// Small API client for the setup step and for steps that need a second person (a teacher marking, an admin approving).
// Nothing here logs request bodies: they can hold passwords.
const API = process.env.E2E_API_URL || "http://localhost:8081";

async function call(method, path, { token, body } = {}) {
  const res = await fetch(`${API}${path}`, {
    method,
    headers: { "Content-Type": "application/json", ...(token ? { Authorization: `Bearer ${token}` } : {}) },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  const text = await res.text();
  let data = null;
  try { data = text ? JSON.parse(text) : null; } catch (e) { data = text; }
  if (!res.ok) {
    const err = data && data.error ? `${data.error.code || ""} ${data.error.message || ""} ${JSON.stringify(data.error.fields || {})}` : String(text).slice(0, 200);
    throw new Error(`${method} ${path} -> ${res.status} ${err}`);
  }
  return data;
}

const get = (path, token) => call("GET", path, { token });
const post = (path, token, body) => call("POST", path, { token, body: body === undefined ? {} : body });
const put = (path, token, body) => call("PUT", path, { token, body });

/** Login. Returns the login response: {jwtToken, user, memberships, activeOrganisationId, mustChangePassword, ...}. */
const login = (username, password) => call("POST", "/api/login", { body: { username, password } });

/** The browser session (what the web app keeps in localStorage) from a login response. */
const toSession = (data) => ({
  user: data.user,
  jwtToken: data.jwtToken,
  memberships: data.memberships || [],
  activeOrganisationId: data.activeOrganisationId === undefined ? null : data.activeOrganisationId,
  mustChangePassword: data.mustChangePassword === true,
  emailVerified: data.emailVerified !== false,
});

/**
 * Sign in as a person; a temporary password is replaced first; the person's only workspace is made active.
 * Returns {username, password, session}.
 */
async function signIn(username, password, { tempPassword, newPassword, organisationId } = {}) {
  let data = await login(username, tempPassword || password);
  let pw = tempPassword ? newPassword : password;
  if (tempPassword) {
    await post("/api/me/password", data.jwtToken, { currentPassword: tempPassword, newPassword });
    data = await login(username, newPassword);
  }
  if (organisationId !== undefined && data.activeOrganisationId !== organisationId) {
    const sw = await post("/api/auth/switch-organisation", data.jwtToken, { organisationId });
    data = { ...data, jwtToken: sw.jwtToken, activeOrganisationId: sw.activeOrganisationId };
  }
  return { username, password: pw, session: toSession(data) };
}

module.exports = { API, call, get, post, put, login, signIn, toSession };
