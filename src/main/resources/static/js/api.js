// Thin client over the existing REST API (/api/v1). Every error is normalised
// into an Error with a human-readable message and the HTTP status.
//
// Signed-in requests ride on the session cookie. Anything that changes data
// also sends the XSRF-TOKEN cookie back in a header, which other sites can't
// read, so they can't forge requests. A 401 outside /auth means the session
// ended: the app is told to show the sign-in screen.

const API = "/api/v1";

const FIELD_NAMES = { url: "URL", customAlias: "Custom alias", expiresAt: "Expiry" };

function humanise(status, body, path) {
  const raw = body && (body.message || body.error);
  // Account and permission errors are already written for people.
  if (path.startsWith(`${API}/auth/`) && raw && status < 500) return raw;
  if (status === 401) return "You've been signed out. Sign in again to continue.";
  if (status === 403) return raw || "Your account doesn't have access to this.";
  if (status === 409) return "That alias is already taken. Try a different one.";
  if (status === 429) return "Too many requests in a short time. Wait a few seconds and try again.";
  if (status === 404) return "That link doesn't exist, or it has been deleted.";
  if (status >= 500) return "The server ran into a problem. Your input is kept, so you can try again.";
  if (status === 400 && raw) {
    if (/Invalid URL/i.test(raw)) return "That isn't a valid web address. It should start with https:// or http://.";
    if (/must be a future date/i.test(raw)) return "Pick an expiry time in the future.";
    if (/3-16 base62/i.test(raw)) return "Custom aliases use 3 to 16 letters or digits.";
    return raw.replace(/\b(url|customAlias|expiresAt):\s*/g, (_, f) => `${FIELD_NAMES[f]}: `);
  }
  return raw || `Request failed (${status}).`;
}

function csrfToken() {
  const match = document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]+)/);
  return match ? decodeURIComponent(match[1]) : null;
}

async function request(path, options = {}) {
  const method = (options.method || "GET").toUpperCase();
  const headers = { ...(options.headers || {}) };
  if (method !== "GET" && method !== "HEAD") {
    const token = csrfToken();
    if (token) headers["X-XSRF-TOKEN"] = token;
  }
  let resp;
  try {
    resp = await fetch(path, { ...options, headers, credentials: "same-origin" });
  } catch {
    const err = new Error("Couldn't reach the server. Check your connection and try again.");
    err.status = 0;
    throw err;
  }
  if (resp.status === 204) return null;
  let data = null;
  try { data = await resp.json(); } catch { data = null; }
  if (!resp.ok) {
    if (resp.status === 401 && !path.startsWith(`${API}/auth/`)) {
      window.dispatchEvent(new CustomEvent("auth:required"));
    }
    const err = new Error(humanise(resp.status, data, path));
    err.status = resp.status;
    throw err;
  }
  return data;
}

const json = (method, body) => ({
  method,
  headers: { "Content-Type": "application/json" },
  body: JSON.stringify(body),
});

const enc = encodeURIComponent;

export const api = {
  session: () => request(`${API}/auth/session`),
  login: (body) => request(`${API}/auth/login`, json("POST", body)),
  signup: (body) => request(`${API}/auth/signup`, json("POST", body)),
  logout: () => request(`${API}/auth/logout`, { method: "POST" }),
  shorten: (body) => request(`${API}/urls`, json("POST", body)),
  list: (limit = 200) => request(`${API}/urls?limit=${limit}`).then((d) => (Array.isArray(d) ? d : [])),
  get: (code) => request(`${API}/urls/${enc(code)}`),
  update: (code, body) => request(`${API}/urls/${enc(code)}`, json("PATCH", body)),
  remove: (code) => request(`${API}/urls/${enc(code)}`, { method: "DELETE" }),
  activity: (code, days = 30) => request(`${API}/stats/${enc(code)}/activity?days=${days}`),
  qrUrl: (code) => `${API}/urls/${enc(code)}/qr`,
  async health() {
    try {
      const resp = await fetch("/actuator/health");
      const data = await resp.json().catch(() => ({}));
      return resp.ok && data.status === "UP" ? "up" : "degraded";
    } catch {
      return "down";
    }
  },
};

export function shortUrlFor(code) {
  return `${window.location.origin}/${code}`;
}
