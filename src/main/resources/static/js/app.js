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

const REFRESH_MS = 10_000;
const HEALTH_MS = 30_000;

let current = null;

function parseRoute() {
  const hash = window.location.hash.replace(/^#/, "") || "/";
  const detail = hash.match(/^\/links\/([0-9A-Za-z]{1,16})\/?$/);
  if (detail) return { view: "detail", code: detail[1] };
  if (/^\/links\/?$/.test(hash)) return { view: "links" };
  return { view: "compress" };
}

function route() {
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
  if (document.hidden || !current) return;
  if (current.view === "links") refreshLinks();
  else if (current.view === "detail") refreshDetail();
  else refreshRecent();
}

document.addEventListener("DOMContentLoaded", () => {
  $("originLabel").textContent = window.location.host;
  initTheme();
  initSound();
  initCompress();
  initLinks();
  window.addEventListener("hashchange", route);
  route();

  checkHealth();
  setInterval(checkHealth, HEALTH_MS);
  setInterval(tick, REFRESH_MS);
  document.addEventListener("visibilitychange", () => { if (!document.hidden) tick(); });
});
