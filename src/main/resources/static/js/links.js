// Link management: search, filter and sort over the most recent links the API
// returns (it caps a page at 200), with copy / open / details / delete per row.

import { api } from "./api.js";
import { identitySvg } from "./identity.js";
import { otherOwner } from "./session.js";
import {
  $, escapeHtml, fmtDate, fmtNumber, fmtRelative, hostAndPath, shortUrlHtml, copyText, confirmButton, toast,
} from "./format.js";

const PAGE = 200;

const state = {
  items: [],
  loaded: false,
  error: "",
  query: "",
  filter: "all",
  sort: "newest",
  renderedKey: "",
};

const SORTS = {
  newest: (a, b) => new Date(b.createdAt) - new Date(a.createdAt),
  oldest: (a, b) => new Date(a.createdAt) - new Date(b.createdAt),
  clicks: (a, b) => b.clickCount - a.clickCount || SORTS.newest(a, b),
  "recent-click": (a, b) =>
    (b.lastAccessed ? new Date(b.lastAccessed) : 0) - (a.lastAccessed ? new Date(a.lastAccessed) : 0)
    || SORTS.newest(a, b),
  dest: (a, b) => hostAndPath(a.longUrl).host.localeCompare(hostAndPath(b.longUrl).host)
    || a.longUrl.localeCompare(b.longUrl),
};

const FILTERS = {
  all: () => true,
  active: (it) => !it.expired,
  expired: (it) => it.expired,
  custom: (it) => it.custom,
};

export function initLinks() {
  let t = 0;
  $("linkSearch").addEventListener("input", (e) => {
    clearTimeout(t);
    t = setTimeout(() => { state.query = e.target.value.trim().toLowerCase(); render(); }, 80);
  });
  $("linkSort").addEventListener("change", (e) => { state.sort = e.target.value; render(); });
  document.querySelectorAll("[data-filter]").forEach((btn) =>
    btn.addEventListener("click", () => {
      state.filter = btn.dataset.filter;
      document.querySelectorAll("[data-filter]").forEach((b) =>
        b.setAttribute("aria-pressed", String(b === btn)));
      render();
    }));

  $("linkList").addEventListener("click", onRowAction);
}

export async function showLinks() {
  if (!state.loaded) {
    $("linkList").innerHTML = `<li class="empty">Loading links…</li>`;
  }
  await refreshLinks();
}

export async function refreshLinks() {
  try {
    state.items = await api.list(PAGE);
    state.error = "";
  } catch (err) {
    state.error = err.message;
  }
  state.loaded = true;
  render();
}

function visibleItems() {
  const q = state.query;
  return state.items
    .filter(FILTERS[state.filter])
    .filter((it) => !q || it.shortCode.toLowerCase().includes(q) || it.longUrl.toLowerCase().includes(q)
      || (otherOwner(it.owner) || "").includes(q))
    .sort(SORTS[state.sort]);
}

function render() {
  const list = $("linkList");
  const total = state.items.length;
  const items = visibleItems();

  for (const [name, test] of Object.entries(FILTERS)) {
    const el = document.querySelector(`[data-count="${name}"]`);
    if (el) el.textContent = total ? fmtNumber(state.items.filter(test).length) : "";
  }

  const summary = total === 0
    ? ""
    : items.length === total
      ? `${fmtNumber(total)} ${total === 1 ? "link" : "links"}${total >= PAGE ? `, the ${PAGE} most recent` : ""}`
      : `Showing ${fmtNumber(items.length)} of ${fmtNumber(total)}`;
  $("linksSummary").textContent = summary;

  // Skip identical re-renders from the background refresh so focus and hover
  // state inside the list are not disturbed.
  const key = JSON.stringify([state.error, items]);
  if (key === state.renderedKey) return;
  state.renderedKey = key;

  if (state.error && !total) {
    list.innerHTML = `<li class="empty empty--error">Couldn't load links. ${escapeHtml(state.error)}
      <button type="button" class="textlink" data-retry>Try again</button></li>`;
    return;
  }
  if (!total) {
    list.innerHTML = `<li class="empty">No links yet. <a class="textlink" href="#/">Shorten your first URL</a></li>`;
    return;
  }
  if (!items.length) {
    list.innerHTML = `<li class="empty">No links match these filters.</li>`;
    return;
  }

  list.innerHTML = items.map(row).join("");
}

function row(it) {
  const code = escapeHtml(it.shortCode);
  const href = `#/links/${encodeURIComponent(it.shortCode)}`;
  const { host, rest } = hostAndPath(it.longUrl);
  const status = expiryStatus(it);
  const shortDisplay = it.shortUrl.replace(/^https?:\/\//, "");
  const owner = otherOwner(it.owner);

  return `
  <li class="linkrow" data-code="${code}">
    <a class="linkrow__glyph" href="${href}" tabindex="-1" aria-hidden="true">${identitySvg(it.shortCode, 32)}</a>
    <div class="linkrow__main">
      <a class="linkrow__short mono" href="${href}" aria-label="${escapeHtml(shortDisplay)}">${shortUrlHtml(it.shortUrl)}</a>
      <span class="linkrow__dest" title="${escapeHtml(it.longUrl)}"><span class="linkrow__host">${escapeHtml(host)}</span><span class="linkrow__path">${escapeHtml(rest)}</span></span>
      ${owner ? `<span class="linkrow__owner">by ${escapeHtml(owner)}</span>` : ""}
    </div>
    <div class="linkrow__clicks num"><span class="linkrow__k">Clicks</span>${fmtNumber(it.clickCount)}</div>
    <div class="linkrow__when" title="${escapeHtml(fmtDate(it.createdAt))}"><span class="linkrow__k">Created</span>${escapeHtml(fmtRelative(it.createdAt))}</div>
    <div class="linkrow__status">${status}</div>
    <div class="linkrow__actions">
      <button type="button" class="rowbtn" data-copy="${escapeHtml(it.shortUrl)}" aria-label="Copy ${code}">Copy</button>
      <a class="rowbtn" href="${escapeHtml(it.shortUrl)}" target="_blank" rel="noopener" aria-label="Open ${code} in a new tab">Open</a>
      <button type="button" class="rowbtn rowbtn--danger" data-delete="${code}" aria-label="Delete ${code}">Delete</button>
    </div>
  </li>`;
}

/**
 * Says exactly where a link stands instead of a generic badge:
 * "No expiry", "Expires in 3 days", "Expired 2 hours ago".
 */
export function expiryStatus(it) {
  if (it.expired) {
    return `<span class="status status--expired" title="${escapeHtml(fmtDate(it.expiresAt))}">Expired ${escapeHtml(fmtRelative(it.expiresAt))}</span>`;
  }
  if (!it.expiresAt) return `<span class="status status--none">No expiry</span>`;
  const soon = new Date(it.expiresAt) - Date.now() < 864e5;
  return `<span class="status${soon ? " status--soon" : ""}" title="${escapeHtml(fmtDate(it.expiresAt))}">Expires ${escapeHtml(fmtRelative(it.expiresAt))}</span>`;
}

async function onRowAction(e) {
  const retry = e.target.closest("[data-retry]");
  if (retry) { refreshLinks(); return; }

  const copyBtn = e.target.closest("[data-copy]");
  if (copyBtn) {
    const ok = await copyText(copyBtn.dataset.copy);
    confirmButton(copyBtn, ok ? "Copied" : "Failed");
    return;
  }

  const del = e.target.closest("[data-delete]");
  if (del) armOrDelete(del, del.dataset.delete, async () => {
    const rowEl = del.closest(".linkrow");
    rowEl.classList.add("is-leaving");
    state.items = state.items.filter((it) => it.shortCode !== del.dataset.delete);
    setTimeout(render, 220);
  });
}

/**
 * Two-step delete without a browser dialog: the first press arms the button
 * ("Confirm delete"), a second press within 4s deletes. Shared with the detail view.
 */
export function armOrDelete(btn, code, onDeleted) {
  if (btn.dataset.armed !== "true") {
    btn.dataset.armed = "true";
    btn.dataset.label = btn.dataset.label || btn.textContent;
    btn.textContent = "Confirm delete";
    btn.classList.add("is-armed");
    clearTimeout(btn._disarm);
    btn._disarm = setTimeout(() => disarm(btn), 4000);
    return;
  }
  clearTimeout(btn._disarm);
  btn.disabled = true;
  btn.textContent = "Deleting…";
  api.remove(code)
    .then(() => {
      toast(`Deleted ${code}`);
      state.renderedKey = "";
      onDeleted();
    })
    .catch((err) => {
      toast(err.message, "error");
      btn.disabled = false;
      disarm(btn);
    });
}

function disarm(btn) {
  btn.dataset.armed = "false";
  btn.textContent = btn.dataset.label || "Delete";
  btn.classList.remove("is-armed");
}

/** Lets other views drop a deleted link from the cached list. */
export function forgetLink(code) {
  state.items = state.items.filter((it) => it.shortCode !== code);
  state.renderedKey = "";
}
