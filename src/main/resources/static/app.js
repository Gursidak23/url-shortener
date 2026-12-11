"use strict";

const $ = (id) => document.getElementById(id);
const API = "/api/v1";

const state = {
  autoRefresh: true,
  refreshTimer: null,
  lastCode: "",
};

/* ----------------------------- helpers ----------------------------- */

function toast(message, kind = "ok") {
  const el = document.createElement("div");
  el.className = `toast ${kind}`;
  el.textContent = message;
  $("toasts").appendChild(el);
  setTimeout(() => {
    el.style.opacity = "0";
    el.style.transition = "opacity 250ms ease";
    setTimeout(() => el.remove(), 260);
  }, 2600);
}

function setStatus(id, text, kind = "info") {
  const el = $(id);
  el.textContent = text;
  el.className = `status ${kind}`;
}

async function api(path, options) {
  const resp = await fetch(path, options);
  let data = null;
  try {
    data = await resp.json();
  } catch {
    data = null;
  }
  if (!resp.ok) {
    const msg = (data && (data.message || data.error)) || `Request failed (${resp.status})`;
    const err = new Error(msg);
    err.status = resp.status;
    err.body = data;
    throw err;
  }
  return data;
}

function toIsoUtc(localDatetime) {
  if (!localDatetime) return null;
  const d = new Date(localDatetime);
  return Number.isNaN(d.getTime()) ? null : d.toISOString();
}

function fmtAbsolute(value) {
  if (!value) return "-";
  const d = new Date(value);
  return Number.isNaN(d.getTime()) ? "-" : d.toLocaleString();
}

function fmtRelative(value) {
  if (!value) return "never";
  const d = new Date(value);
  if (Number.isNaN(d.getTime())) return "-";
  const diff = Date.now() - d.getTime();
  const abs = Math.abs(diff);
  const units = [
    ["year", 31536e6], ["month", 2592e6], ["day", 864e5],
    ["hour", 36e5], ["minute", 6e4], ["second", 1e3],
  ];
  for (const [name, ms] of units) {
    const v = Math.floor(abs / ms);
    if (v >= 1) {
      const label = `${v} ${name}${v > 1 ? "s" : ""}`;
      return diff >= 0 ? `${label} ago` : `in ${label}`;
    }
  }
  return "just now";
}

function codeFromUrl(shortUrl) {
  try {
    return new URL(shortUrl).pathname.replace(/^\//, "");
  } catch {
    return "";
  }
}

async function copy(text, label = "Link") {
  try {
    await navigator.clipboard.writeText(text);
    toast(`${label} copied to clipboard`);
  } catch {
    toast("Clipboard blocked by browser", "err");
  }
}

/* ----------------------------- create ------------------------------ */

async function createLink() {
  const url = $("longUrl").value.trim();
  const alias = $("alias").value.trim();
  const expiresAt = toIsoUtc($("expiresAt").value);

  if (!url) {
    setStatus("createStatus", "Enter a URL to shorten.", "err");
    return;
  }

  const body = { url };
  if (alias) body.customAlias = alias;
  if (expiresAt) body.expiresAt = expiresAt;

  $("createBtn").disabled = true;
  setStatus("createStatus", "Creating short link...", "info");

  try {
    const data = await api(`${API}/urls`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
    });

    renderResult(data);
    setStatus("createStatus", "Short link created.", "ok");
    toast("Short link created");
    $("alias").value = "";
    $("expiresAt").value = "";
    await loadLinks();
  } catch (err) {
    setStatus("createStatus", err.message, "err");
    toast(err.message, "err");
  } finally {
    $("createBtn").disabled = false;
  }
}

function renderResult(data) {
  const shortUrl = data.shortUrl || "";
  const code = data.shortCode || codeFromUrl(shortUrl);
  state.lastCode = code;

  $("resultLink").textContent = shortUrl;
  $("resultLink").href = shortUrl;
  $("mCode").textContent = code || "—";
  $("mTarget").textContent = data.longUrl || "—";
  $("mTarget").title = data.longUrl || "";
  $("mCreated").textContent = fmtAbsolute(data.createdAt);
  $("mExpires").textContent = data.expiresAt ? fmtAbsolute(data.expiresAt) : "never";
  $("mShard").textContent = "…";

  const tag = $("result");
  tag.hidden = false;
  restartAnimation(tag);

  $("copyResult").onclick = () => copy(shortUrl);
  $("inspectResult").onclick = () => inspect(code);

  loadShard(code).then((shard) => { $("mShard").textContent = shard || "—"; });
}

async function loadShard(code) {
  try {
    const s = await api(`${API}/admin/shard/${encodeURIComponent(code)}`);
    return s && s.shard ? s.shard : null;
  } catch {
    return null;
  }
}

// Replay the CSS "strike" keyframes each time a tag is minted (respects
// reduced-motion, since the animation itself is gated in the stylesheet).
function restartAnimation(el) {
  el.style.animation = "none";
  void el.offsetWidth;
  el.style.animation = "";
}

/* ------------------------------ list ------------------------------- */

async function loadLinks() {
  try {
    const payload = await api(`${API}/urls?limit=100`);
    // The body can legitimately be null when the response carries no JSON, so
    // never read .length off it directly - that throws and kills the refresh loop.
    const items = Array.isArray(payload) ? payload : [];
    renderLinks(items);
    $("linkCount").textContent = items.length;
  } catch (err) {
    $("linksBody").innerHTML =
      `<tr><td colspan="6" class="empty">Could not load links: ${escapeHtml(err.message)}</td></tr>`;
  }
}

function renderLinks(items) {
  if (!items.length) {
    $("linksBody").innerHTML =
      `<tr><td colspan="6" class="empty">No links yet. Create one above to get started.</td></tr>`;
    return;
  }

  $("linksBody").innerHTML = items.map((it) => {
    const badges = [
      it.custom ? `<span class="tag custom">custom</span>` : "",
      it.expired ? `<span class="tag expired">expired</span>` : `<span class="tag active">active</span>`,
    ].join(" ");
    const safeTarget = escapeHtml(it.longUrl);
    const safeCode = escapeHtml(it.shortCode);
    return `
      <tr>
        <td class="code"><a href="${escapeAttr(it.shortUrl)}" target="_blank" rel="noopener">${safeCode}</a></td>
        <td class="target"><span title="${escapeAttr(it.longUrl)}">${safeTarget}</span></td>
        <td class="clicks">${it.clickCount}</td>
        <td class="when" title="${fmtAbsolute(it.createdAt)}">${fmtRelative(it.createdAt)}</td>
        <td>${badges}</td>
          <td class="row-actions">
            <button class="rowbtn" data-open="${escapeAttr(it.shortUrl)}">Open</button>
            <button class="rowbtn" data-copy="${escapeAttr(it.shortUrl)}">Copy</button>
            <button class="rowbtn rowbtn--go" data-inspect="${escapeAttr(it.shortCode)}">Trace</button>
          </td>
      </tr>`;
  }).join("");
}

function escapeHtml(s) {
  return String(s ?? "").replace(/[&<>"']/g, (c) =>
    ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
}
function escapeAttr(s) { return escapeHtml(s); }

/* ----------------------------- inspect ----------------------------- */

async function inspect(codeArg) {
  const code = (codeArg || $("inspectCode").value || state.lastCode || "").trim();
  if (!code) {
    setStatus("inspectStatus", "Enter a short code to inspect.", "err");
    return;
  }
  $("inspectCode").value = code;
  setStatus("inspectStatus", `Loading ${code}...`, "info");
  $("inspectBtn").disabled = true;

  try {
    const [stats, shard] = await Promise.all([
      api(`${API}/stats/${encodeURIComponent(code)}`),
      api(`${API}/admin/shard/${encodeURIComponent(code)}`).catch(() => null),
    ]);

    $("sClicks").textContent = stats.clickCount ?? 0;
    $("sLast").textContent = stats.lastAccessed ? fmtRelative(stats.lastAccessed) : "never";
    $("sShard").textContent = shard ? shard.shard : "-";
    $("inspectPanel").hidden = false;
    setStatus("inspectStatus", `Showing analytics for ${code}.`, "ok");
  } catch (err) {
    $("inspectPanel").hidden = true;
    setStatus("inspectStatus", err.message, "err");
  } finally {
    $("inspectBtn").disabled = false;
  }
}

/* ------------------------------ health ----------------------------- */

async function checkHealth() {
  const dot = $("healthDot");
  const label = $("healthLabel");
  try {
    const resp = await fetch("/actuator/health");
    const data = await resp.json().catch(() => ({}));
    const up = resp.ok && data.status === "UP";
    dot.className = `lamp ${up ? "up" : "down"}`;
    label.textContent = up ? "ONLINE" : "DEGRADED";
  } catch {
    dot.className = "lamp down";
    label.textContent = "OFFLINE";
  }
}

/* --------------------------- auto refresh -------------------------- */

function applyAutoRefresh() {
  if (state.refreshTimer) clearInterval(state.refreshTimer);
  if (state.autoRefresh) {
    state.refreshTimer = setInterval(() => {
      loadLinks();
      checkHealth();
    }, 5000);
  }
}

/* ------------------------------ wire-up ---------------------------- */

document.addEventListener("DOMContentLoaded", () => {
  $("apiBase").textContent = window.location.origin;

  $("createBtn").addEventListener("click", createLink);
  $("longUrl").addEventListener("keydown", (e) => { if (e.key === "Enter") createLink(); });
  $("inspectBtn").addEventListener("click", () => inspect());
  $("inspectCode").addEventListener("keydown", (e) => { if (e.key === "Enter") inspect(); });
  $("refreshBtn").addEventListener("click", loadLinks);

  $("autoRefresh").addEventListener("change", (e) => {
    state.autoRefresh = e.target.checked;
    applyAutoRefresh();
  });

  document.querySelectorAll(".chip").forEach((c) =>
    c.addEventListener("click", () => { $("longUrl").value = c.dataset.url; }));

  // Event delegation for the dynamically rendered table.
  $("linksBody").addEventListener("click", (e) => {
    const t = e.target.closest("button");
    if (!t) return;
    if (t.dataset.open) window.open(t.dataset.open, "_blank", "noopener");
    else if (t.dataset.copy) copy(t.dataset.copy);
    else if (t.dataset.inspect) {
      inspect(t.dataset.inspect);
      $("inspectPanel").scrollIntoView({ behavior: "smooth", block: "nearest" });
    }
  });

  checkHealth();
  loadLinks();
  applyAutoRefresh();
});
