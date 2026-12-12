// Entry point: hash router, header controls and background refresh.
//
// Routes live in the hash (#/links, #/links/<code>) on purpose. Any
// single-segment path such as /links matches the server's short-code redirect
// pattern, so path-based routing would send users to a 404 on reload.

import { api } from "./api.js";
import { sound } from "./sound.js";
import { $ } from "./format.js";
import { initCompress, showCompress, refreshRecent } from "./compress.js";
import { initLinks, showLinks, refreshLinks } from "./links.js";
import { showDetail, refreshDetail, leaveDetail } from "./detail.js";
import { initAuth, showAuth } from "./auth.js";
import { session, setSession } from "./session.js";

const REFRESH_MS = 10_000;
const HEALTH_MS = 30_000;

let current = null;
// True once the signed-in app has been shown. Signing in after that reloads
// the page, so nothing loaded for one account can show up for another.
let started = false;

function parseRoute() {
  const hash = window.location.hash.replace(/^#/, "") || "/";
  const detail = hash.match(/^\/links\/([0-9A-Za-z]{1,16})\/?$/);
  if (detail) return { view: "detail", code: detail[1] };
  if (/^\/links\/?$/.test(hash)) return { view: "links" };
  return { view: "compress" };
}

function route() {
  if (!session.signedIn) return;
  const next = parseRoute();
  const changedView = !current || current.view !== next.view;
  if (current && current.view === "detail" && (next.view !== "detail" || next.code !== current.code)) {
    leaveDetail();
  }
  current = next;

  document.querySelectorAll("[data-view]").forEach((el) => {
    el.hidden = el.dataset.view !== next.view;
  });
  document.querySelectorAll("[data-route]").forEach((a) => {
    const active = a.dataset.route === next.view || (a.dataset.route === "links" && next.view === "detail");
    if (active) a.setAttribute("aria-current", "page");
    else a.removeAttribute("aria-current");
  });

  const titles = { compress: "Compression Engine", links: "Links – Compression Engine" };
  document.title = next.view === "detail" ? `${next.code} – Compression Engine` : titles[next.view];

  if (next.view === "compress") {
    showCompress();
    if (changedView && document.activeElement !== document.body) $("compress-h").focus({ preventScroll: true });
  } else if (next.view === "links") {
    showLinks();
    if (changedView) $("links-h").focus({ preventScroll: true });
  } else {
    showDetail(next.code);
  }
  if (changedView) window.scrollTo(0, 0);
}

async function checkHealth() {
  const status = await api.health();
  $("health").dataset.health = status;
  $("healthText").textContent = { up: "Online", degraded: "Degraded", down: "Offline" }[status];
}

// Light or dark. A click saves the choice; until then the system setting rules,
// and a change to it is followed live.
function initTheme() {
  const btn = $("themeToggle");
  const meta = document.querySelector('meta[name="theme-color"]');
  const system = window.matchMedia("(prefers-color-scheme: dark)");
  const apply = (theme) => {
    document.documentElement.dataset.theme = theme;
    btn.setAttribute("aria-pressed", String(theme === "dark"));
    if (meta) meta.content = theme === "dark" ? "#121513" : "#EBE7DE";
  };
  const saved = () => { try { return localStorage.getItem("ce.theme"); } catch { return null; } };
  apply(document.documentElement.dataset.theme === "dark" ? "dark" : "light");
  btn.addEventListener("click", () => {
    const next = document.documentElement.dataset.theme === "dark" ? "light" : "dark";
    try { localStorage.setItem("ce.theme", next); } catch { /* storage blocked: still switch */ }
    apply(next);
  });
  system.addEventListener("change", (e) => { if (!saved()) apply(e.matches ? "dark" : "light"); });
}

function initSound() {
  const btn = $("soundToggle");
  const sync = () => btn.setAttribute("aria-pressed", String(sound.enabled));
  sync();
  btn.addEventListener("click", () => {
    sound.setEnabled(!sound.enabled);
    sync();
  });
}

// One timer for whichever view is visible; paused while the tab is hidden.
function tick() {
  if (document.hidden || !current || !session.signedIn) return;
  if (current.view === "links") refreshLinks();
  else if (current.view === "detail") refreshDetail();
  else refreshRecent();
}

function showAccount() {
  document.body.dataset.auth = session.signedIn ? "in" : "out";
  $("account").hidden = !session.signedIn;
  $("accountName").textContent = session.username || "";
  $("accountRole").hidden = !session.admin;
}

function signedOut(s, message) {
  setSession(null);
  current = null;
  showAccount();
  showAuth(s, message);
}

function signedIn(s) {
  if (started) {
    window.location.reload();
    return;
  }
  setSession(s);
  showAccount();
  started = true;
  current = null;
  route();
  if (document.activeElement === document.body || document.activeElement?.closest("#authForm")) {
    $("compress-h").focus({ preventScroll: true });
  }
}

async function signOut() {
  const btn = $("signOut");
  btn.disabled = true;
  try {
    await api.logout();
  } catch {
    // Still leave: the reload below asks the server again who is signed in.
  }
  window.location.reload();
}

async function boot() {
  let s = null;
  try {
    s = await api.session();
  } catch (err) {
    signedOut(null, err.message);
    return;
  }
  if (s.signedIn) signedIn(s);
  else signedOut(s);
}

document.addEventListener("DOMContentLoaded", () => {
  $("originLabel").textContent = window.location.host;
  initTheme();
  initSound();
  initCompress();
  initLinks();
  initAuth({ onSignedIn: signedIn });
  $("signOut").addEventListener("click", signOut);
  window.addEventListener("hashchange", route);
  // Any API call answering 401 means the session ended (and no remember-me cookie
  // brought it back): show the sign-in screen, keeping the current address.
  window.addEventListener("auth:required", () => {
    if (session.signedIn) signedOut(null, "You've been signed out. Sign in again to continue.");
  });
  boot();

  checkHealth();
  setInterval(checkHealth, HEALTH_MS);
  setInterval(tick, REFRESH_MS);
  document.addEventListener("visibilitychange", () => { if (!document.hidden) tick(); });
});
