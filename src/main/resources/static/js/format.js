export const $ = (id) => document.getElementById(id);

export function escapeHtml(s) {
  return String(s ?? "").replace(/[&<>"']/g, (c) =>
    ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
}

const dateFmt = new Intl.DateTimeFormat(undefined, { dateStyle: "medium", timeStyle: "short" });
const dayFmt = new Intl.DateTimeFormat(undefined, { month: "short", day: "numeric", timeZone: "UTC" });
const numFmt = new Intl.NumberFormat();

export const fmtNumber = (n) => numFmt.format(n ?? 0);

export function fmtDate(value) {
  if (!value) return "";
  const d = new Date(value);
  return Number.isNaN(d.getTime()) ? "" : dateFmt.format(d);
}

/** "2026-12-09" (UTC day) -> "Dec 9" */
export function fmtDay(isoDay) {
  const d = new Date(`${isoDay}T00:00:00Z`);
  return Number.isNaN(d.getTime()) ? isoDay : dayFmt.format(d);
}

export function fmtRelative(value) {
  if (!value) return "";
  const d = new Date(value);
  if (Number.isNaN(d.getTime())) return "";
  const diff = Date.now() - d.getTime();
  const abs = Math.abs(diff);
  const units = [
    ["year", 31536e6], ["month", 2592e6], ["day", 864e5],
    ["hour", 36e5], ["minute", 6e4],
  ];
  for (const [name, ms] of units) {
    const v = Math.floor(abs / ms);
    if (v >= 1) {
      const label = `${v} ${name}${v > 1 ? "s" : ""}`;
      return diff >= 0 ? `${label} ago` : `in ${label}`;
    }
  }
  return diff >= 0 ? "just now" : "in under a minute";
}

/** Local value for <input type="datetime-local"> from an ISO instant. */
export function toLocalInput(value) {
  if (!value) return "";
  const d = new Date(value);
  if (Number.isNaN(d.getTime())) return "";
  const pad = (n) => String(n).padStart(2, "0");
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`;
}

export function fromLocalInput(value) {
  if (!value) return null;
  const d = new Date(value);
  return Number.isNaN(d.getTime()) ? null : d.toISOString();
}

/** Mirrors the backend's UrlValidator: absolute http(s) URL with a host. */
export function validateUrl(raw) {
  const value = (raw || "").trim();
  if (!value) return { ok: false, reason: "Paste a URL to shorten." };
  if (value.length > 2048) return { ok: false, reason: "That URL is over 2,048 characters, the longest the engine accepts." };
  let url;
  try {
    url = new URL(value);
  } catch {
    return { ok: false, reason: "That isn't a complete URL. It should start with https:// or http://." };
  }
  if (url.protocol !== "http:" && url.protocol !== "https:") {
    return { ok: false, reason: "Only http:// and https:// addresses are supported." };
  }
  if (!url.hostname) return { ok: false, reason: "The URL needs a domain name." };
  return { ok: true, url };
}

/** Bare domains ("example.com/x") get https:// so the user doesn't have to type it. */
export function withScheme(raw) {
  const v = (raw || "").trim();
  if (!v || /^[a-z][a-z0-9+.-]*:/i.test(v)) return v;
  if (/^[^\s/]+\.[^\s/]{2,}(\/|$|\?|#)/.test(v)) return `https://${v}`;
  return v;
}

/** "http://host/code" -> host dimmed, code at full weight (the part that identifies the link). */
export function shortUrlHtml(shortUrl) {
  const bare = String(shortUrl || "").replace(/^https?:\/\//, "");
  const cut = bare.lastIndexOf("/") + 1;
  return `<span class="short__host">${escapeHtml(bare.slice(0, cut))}</span><span class="short__code">${escapeHtml(bare.slice(cut))}</span>`;
}

export function hostAndPath(raw) {
  try {
    const u = new URL(raw);
    const host = u.hostname.replace(/^www\./, "");
    const rest = `${u.pathname === "/" ? "" : u.pathname}${u.search}`;
    return { host, rest };
  } catch {
    return { host: "", rest: "" };
  }
}

export async function copyText(text) {
  try {
    await navigator.clipboard.writeText(text);
    return true;
  } catch {
    // Clipboard API is unavailable on insecure origins; fall back to a hidden field.
    const ta = document.createElement("textarea");
    ta.value = text;
    ta.setAttribute("readonly", "");
    ta.style.position = "fixed";
    ta.style.opacity = "0";
    document.body.appendChild(ta);
    ta.select();
    let ok = false;
    try { ok = document.execCommand("copy"); } catch { ok = false; }
    ta.remove();
    return ok;
  }
}

/** Gives a button a temporary confirmation label, then restores it. */
export function confirmButton(btn, text = "Copied", ms = 1600) {
  if (!btn) return;
  const original = btn.dataset.label || btn.textContent;
  btn.dataset.label = original;
  btn.textContent = text;
  btn.classList.add("is-confirmed");
  clearTimeout(btn._confirmTimer);
  btn._confirmTimer = setTimeout(() => {
    btn.textContent = original;
    btn.classList.remove("is-confirmed");
  }, ms);
}

export function toast(message, kind = "ok") {
  const host = $("toasts");
  if (!host) return;
  const el = document.createElement("div");
  el.className = `toast toast--${kind}`;
  el.textContent = message;
  host.appendChild(el);
  setTimeout(() => {
    el.classList.add("is-leaving");
    setTimeout(() => el.remove(), 220);
  }, 2800);
}

export const prefersReducedMotion = () =>
  window.matchMedia("(prefers-reduced-motion: reduce)").matches;
