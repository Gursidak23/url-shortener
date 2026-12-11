// The create flow: form -> engine -> backend -> result.
//
// The request is sent the moment the user presses Shorten; the engine's creep
// runs alongside it and never delays it. Only a successful response reveals a
// token and a link. A failure restores the open machine and keeps the input.

import { api } from "./api.js";
import { createEngine } from "./engine.js";
import { identitySvg } from "./identity.js";
import { sound } from "./sound.js";
import { openQr } from "./qr.js";
import {
  $, escapeHtml, shortUrlHtml, fmtDate, fmtNumber, fmtRelative, fromLocalInput, hostAndPath,
  validateUrl, withScheme, copyText, confirmButton,
} from "./format.js";

const ALIAS_RE = /^[0-9A-Za-z]{3,16}$/;

let engine;
let busy = false;
let last = null; // last successful ShortenResponse

export function initCompress() {
  engine = createEngine($("engine"), {
    onPress: () => sound.press(),
    onEject: () => sound.release(),
  });

  $("aliasPrefix").textContent = `${window.location.host}/`;
  $("shortenForm").addEventListener("submit", onSubmit);
  $("longUrl").addEventListener("input", onUrlInput);
  $("longUrl").addEventListener("blur", () => {
    const fixed = withScheme($("longUrl").value);
    if (fixed !== $("longUrl").value.trim()) {
      $("longUrl").value = fixed;
      onUrlInput();
    }
  });
  ["utmSource", "utmMedium", "utmCampaign"].forEach((id) => $(id).addEventListener("input", onUrlInput));
  ["alias", "expiresAt", "utmSource", "utmMedium", "utmCampaign"].forEach((id) =>
    $(id).addEventListener("input", updateAdvancedCount));
  $("alias").addEventListener("input", () => setFieldError("alias", ""));
  $("expiresAt").addEventListener("input", () => setFieldError("expiresAt", ""));
  $("expiresAt").min = fmtLocalNow();

  $("outCopy").addEventListener("click", async () => {
    if (!last) return;
    const ok = await copyText(last.shortUrl);
    confirmButton($("outCopy"), ok ? "Copied" : "Copy failed");
  });
  $("outQr").addEventListener("click", () => last && openQr(last.shortCode, last.shortUrl));
  if (navigator.share) {
    $("outShare").hidden = false;
    $("outShare").addEventListener("click", () => {
      if (!last) return;
      navigator.share({ url: last.shortUrl }).catch(() => { /* dismissed */ });
    });
  }

  let resizeFrame = 0;
  window.addEventListener("resize", () => {
    cancelAnimationFrame(resizeFrame);
    resizeFrame = requestAnimationFrame(() => engine.relayout());
  });

  updateAdvancedCount();
}

export function showCompress() {
  loadRecent();
  requestAnimationFrame(() => engine.relayout());
}

/* ------------------------------------------------------------------ */

function fmtLocalNow() {
  const d = new Date(Date.now() + 60_000);
  const pad = (n) => String(n).padStart(2, "0");
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`;
}

function finalUrl() {
  const base = withScheme($("longUrl").value);
  const tags = {
    utm_source: $("utmSource").value.trim(),
    utm_medium: $("utmMedium").value.trim(),
    utm_campaign: $("utmCampaign").value.trim(),
  };
  if (!Object.values(tags).some(Boolean)) return base;
  try {
    const u = new URL(base);
    Object.entries(tags).forEach(([k, v]) => { if (v) u.searchParams.set(k, v); });
    return u.toString();
  } catch {
    return base;
  }
}

function onUrlInput() {
  setMessage("");
  const raw = $("longUrl").value.trim();
  const url = finalUrl();

  const preview = $("utmPreview");
  const tagged = url !== withScheme(raw) && raw;
  preview.hidden = !tagged;
  if (tagged) preview.innerHTML = `Destination will be <span class="mono">${escapeHtml(url)}</span>`;

  if (busy) return;
  if (!raw) {
    engine.clear();
    $("engineDest").textContent = "";
    return;
  }
  engine.load(url);
  const { host, rest } = hostAndPath(url);
  $("engineDest").innerHTML = host
    ? `<span class="engine__host">${escapeHtml(host)}</span><span class="engine__path">${escapeHtml(rest)}</span>`
    : "";
}

function updateAdvancedCount() {
  const n = ["alias", "expiresAt"].filter((id) => $(id).value.trim()).length
    + (["utmSource", "utmMedium", "utmCampaign"].some((id) => $(id).value.trim()) ? 1 : 0);
  $("advancedCount").textContent = n ? `${n} set` : "";
}

function setMessage(text, kind = "error") {
  const el = $("urlMsg");
  el.textContent = text;
  el.dataset.kind = text ? kind : "";
  $("longUrl").setAttribute("aria-invalid", text && kind === "error" ? "true" : "false");
}

function setFieldError(id, text) {
  const help = $(`${id}Help`);
  const input = $(id);
  if (!help.dataset.default) help.dataset.default = help.textContent;
  help.textContent = text || help.dataset.default;
  help.classList.toggle("is-error", Boolean(text));
  input.setAttribute("aria-invalid", text ? "true" : "false");
}

async function onSubmit(event) {
  event.preventDefault();
  if (busy) return; // rapid repeated presses create exactly one link

  $("longUrl").value = withScheme($("longUrl").value);
  const url = finalUrl();
  const check = validateUrl(url);
  if (!check.ok) {
    setMessage(check.reason);
    engine.fail();
    $("longUrl").focus();
    return;
  }

  const alias = $("alias").value.trim();
  if (alias && !ALIAS_RE.test(alias)) {
    $("advanced").open = true;
    setFieldError("alias", "Use 3 to 16 letters or digits, with no spaces or symbols.");
    $("alias").focus();
    return;
  }
  const expiresAt = fromLocalInput($("expiresAt").value);
  if (expiresAt && new Date(expiresAt) <= new Date()) {
    $("advanced").open = true;
    setFieldError("expiresAt", "Pick a time in the future.");
    $("expiresAt").focus();
    return;
  }

  const body = { url };
  if (alias) body.customAlias = alias;
  if (expiresAt) body.expiresAt = expiresAt;

  busy = true;
  setMessage("");
  $("shortenBtn").disabled = true;
  $("shortenBtn").setAttribute("aria-busy", "true");
  $("output").hidden = true;
  engine.load(url);
  engine.start();

  let created;
  try {
    created = await api.shorten(body);
  } catch (err) {
    engine.fail();
    busy = false;
    $("shortenBtn").disabled = false;
    $("shortenBtn").removeAttribute("aria-busy");
    if (err.status === 409) {
      // The URL is fine; the problem is the alias, so the message goes there.
      $("advanced").open = true;
      setFieldError("alias", err.message);
      $("alias").focus();
    } else {
      setMessage(err.message);
      $("longUrl").focus();
    }
    return;
  }

  last = created;
  await engine.complete({ code: created.shortCode, shortUrl: created.shortUrl });
  renderOutput(created);
  busy = false;
  $("shortenBtn").disabled = false;
  $("shortenBtn").removeAttribute("aria-busy");

  // Advanced values are per-link; clear them so the next link starts plain.
  ["alias", "expiresAt", "utmSource", "utmMedium", "utmCampaign"].forEach((id) => { $(id).value = ""; });
  $("utmPreview").hidden = true;
  updateAdvancedCount();
  loadRecent();
}

function renderOutput(r) {
  $("outGlyph").innerHTML = identitySvg(r.shortCode, 40);
  $("outUrl").innerHTML = shortUrlHtml(r.shortUrl);
  $("outUrl").href = r.shortUrl;
  $("outOpen").href = r.shortUrl;
  $("outDetails").href = `#/links/${encodeURIComponent(r.shortCode)}`;
  $("outDest").textContent = r.longUrl;
  $("outDest").title = r.longUrl;
  $("outExpiry").textContent = r.expiresAt ? `. Expires ${fmtDate(r.expiresAt)}.` : "";
  $("output").hidden = false;

  $("announcer").textContent = `Short link created: ${r.shortUrl}`;
  $("outCopy").focus({ preventScroll: true });
  const rect = $("output").getBoundingClientRect();
  if (rect.bottom > window.innerHeight) {
    $("output").scrollIntoView({ block: "nearest", behavior: "smooth" });
  }
}

let recentKey = "";

async function loadRecent() {
  const list = $("recentList");
  let items;
  try {
    items = await api.list(5);
  } catch (err) {
    list.innerHTML = `<li class="empty">Couldn't load recent links. ${escapeHtml(err.message)}</li>`;
    recentKey = "";
    return;
  }
  const key = JSON.stringify(items);
  if (key === recentKey) return; // nothing changed: leave the DOM alone
  recentKey = key;

  if (!items.length) {
    list.innerHTML = `<li class="empty">Links you shorten will be listed here.</li>`;
    return;
  }
  list.innerHTML = items.map((it) => {
    const { host, rest } = hostAndPath(it.longUrl);
    return `
      <li>
        <a class="recent__item" href="#/links/${encodeURIComponent(it.shortCode)}">
          ${identitySvg(it.shortCode, 28)}
          <span class="recent__code mono">${escapeHtml(it.shortCode)}</span>
          <span class="recent__dest"><span class="recent__host">${escapeHtml(host)}</span><span class="recent__path">${escapeHtml(rest)}</span></span>
          <span class="recent__clicks"><span class="num">${fmtNumber(it.clickCount)}</span> ${it.clickCount === 1 ? "click" : "clicks"}</span>
          <span class="recent__when" title="${escapeHtml(fmtDate(it.createdAt))}">${escapeHtml(fmtRelative(it.createdAt))}</span>
        </a>
      </li>`;
  }).join("");
}

export function refreshRecent() {
  if (!busy) loadRecent();
}
