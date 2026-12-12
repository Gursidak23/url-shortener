// One link, inspected: identity, destination, real click activity, editing and QR.
// Everything shown comes from the API. A section with no data says so instead of
// drawing a placeholder chart.

import { api } from "./api.js";
import { identitySvg } from "./identity.js";
import { otherOwner } from "./session.js";
import { openQr } from "./qr.js";
import { armOrDelete, forgetLink } from "./links.js";
import {
  $, escapeHtml, shortUrlHtml, fmtDate, fmtDay, fmtNumber, fmtRelative, toLocalInput, fromLocalInput,
  validateUrl, withScheme, copyText, confirmButton, toast,
} from "./format.js";

const DEVICE_LABELS = { desktop: "Desktop", mobile: "Mobile", tablet: "Tablet", bot: "Bots and scripts", unknown: "Unknown" };

const state = { code: null, meta: null, days: 30, liveKey: "" };

export async function showDetail(code) {
  const body = $("detailBody");
  state.code = code;
  state.liveKey = "";
  body.innerHTML = `<p class="empty">Loading ${escapeHtml(code)}…</p>`;

  let meta;
  try {
    meta = await api.get(code);
  } catch (err) {
    if (state.code !== code) return;
    body.innerHTML = `
      <div class="page-head"><h1 id="detail-h" tabindex="-1" class="mono">${escapeHtml(code)}</h1></div>
      <p class="empty empty--error">${escapeHtml(err.message)}</p>`;
    $("detail-h").focus();
    return;
  }
  if (state.code !== code) return; // user navigated away mid-request
  state.meta = meta;
  body.innerHTML = layout(meta);
  wire(meta);
  $("detail-h").focus({ preventScroll: true });
  await refreshDetail();
}

export async function refreshDetail() {
  const code = state.code;
  if (!code || !state.meta) return;
  let activity;
  try {
    activity = await api.activity(code, state.days);
  } catch (err) {
    if (state.code !== code) return;
    $("live").innerHTML = `<p class="empty empty--error">Couldn't load activity. ${escapeHtml(err.message)}</p>`;
    return;
  }
  if (state.code !== code || !$("live")) return;
  const key = JSON.stringify(activity);
  if (key === state.liveKey) return;
  state.liveKey = key;
  $("live").innerHTML = live(activity);
  wireChart();
}

export function leaveDetail() {
  state.code = null;
  state.meta = null;
}

/* ----------------------------- markup ------------------------------ */

// One plain sentence about where the link stands, instead of status badges.
function metaLine(meta) {
  const owner = otherOwner(meta.owner);
  const by = owner ? ` by <strong>${escapeHtml(owner)}</strong>` : "";
  const created = `${meta.custom ? "Custom alias, created" : "Created"} ${escapeHtml(fmtDate(meta.createdAt))}${by}.`;
  let expiry;
  if (!meta.expiresAt) expiry = `<span class="status--none">Never expires.</span>`;
  else if (meta.expired) expiry = `<span class="status--expired">Expired ${escapeHtml(fmtDate(meta.expiresAt))}; visits now get a 404.</span>`;
  else expiry = `Expires ${escapeHtml(fmtDate(meta.expiresAt))}, ${escapeHtml(fmtRelative(meta.expiresAt))}.`;
  return `${created} ${expiry}`;
}

function layout(meta) {
  const short = meta.shortUrl.replace(/^https?:\/\//, "");
  const share = navigator.share ? `<button type="button" class="btn btn--line" data-act="share">Share</button>` : "";
  return `
  <header class="specimen">
    <div class="specimen__mark">${identitySvg(meta.shortCode, 52, `Identity mark for ${meta.shortCode}`)}</div>
    <div class="specimen__body">
      <h1 class="specimen__short mono" id="detail-h" tabindex="-1" aria-label="${escapeHtml(short)}">${shortUrlHtml(meta.shortUrl)}</h1>
      <p class="specimen__dest">Redirects to <a class="mono" href="${escapeHtml(meta.longUrl)}" target="_blank" rel="noopener noreferrer" id="detailDest">${escapeHtml(meta.longUrl)}</a></p>
      <p class="specimen__meta" id="detailStatus">${metaLine(meta)}</p>
    </div>
    <div class="specimen__actions">
      <button type="button" class="btn btn--ink" data-act="copy">Copy</button>
      <a class="btn btn--line" href="${escapeHtml(meta.shortUrl)}" target="_blank" rel="noopener">Open</a>
      <button type="button" class="btn btn--line" data-act="qr">QR code</button>
      ${share}
      <button type="button" class="btn btn--line btn--danger" data-act="delete">Delete</button>
    </div>
  </header>

  <div id="live" aria-live="off"></div>

  <div class="detail-grid">
    <section class="panel" aria-labelledby="edit-h">
      <h2 id="edit-h">Edit link</h2>
      <p class="help">The short link stays the same. Changes apply to new visits.</p>
      <form id="editForm" novalidate>
        <div class="field">
          <label class="label" for="editUrl">Destination</label>
          <input class="input input--mono" id="editUrl" type="url" spellcheck="false" autocomplete="off" maxlength="2048" />
        </div>
        <div class="field">
          <label class="label" for="editExpires">Expires</label>
          <input class="input" id="editExpires" type="datetime-local" />
          <label class="check"><input type="checkbox" id="editNoExpiry" /> <span>Never expires</span></label>
        </div>
        <p class="field-msg" id="editMsg" aria-live="polite"></p>
        <div class="form-actions">
          <button type="submit" class="btn btn--ink" id="editSave">Save changes</button>
          <button type="reset" class="btn btn--quiet" id="editReset">Reset</button>
        </div>
      </form>
    </section>

    <section class="panel panel--qr" aria-labelledby="qr-side-h">
      <h2 id="qr-side-h">QR code</h2>
      <div class="qr-inline">
        <img src="${api.qrUrl(meta.shortCode)}" width="148" height="148" alt="QR code for ${escapeHtml(meta.shortUrl)}" loading="lazy" />
        <div>
          <p class="help">Scans open <span class="mono">${escapeHtml(short)}</span>, so the code keeps working if you change the destination.</p>
          <div class="form-actions">
            <button type="button" class="btn btn--line" data-act="qr">Enlarge</button>
            <a class="btn btn--quiet" href="${api.qrUrl(meta.shortCode)}" download="${escapeHtml(meta.shortCode)}-qr.svg">Download SVG</a>
          </div>
        </div>
      </div>
    </section>
  </div>`;
}

function live(a) {
  const total = a.totalClicks;
  const headline = total === 0
    ? `No clicks yet`
    : `<span class="num">${fmtNumber(total)}</span> ${total === 1 ? "click" : "clicks"}`;
  const last = a.lastAccessed
    ? `<span class="activity__last" title="${escapeHtml(fmtDate(a.lastAccessed))}">the last one ${escapeHtml(fmtRelative(a.lastAccessed))}</span>`
    : "";

  const untracked = a.totalClicks - a.trackedClicks;
  const note = untracked > 0
    ? `<p class="help">${fmtNumber(untracked)} ${untracked === 1 ? "click was" : "clicks were"} counted before per-click tracking was added. They are in the total but not in the charts below.</p>`
    : "";

  const sum = a.daily.reduce((s, d) => s + d.count, 0);
  const ranges = [7, 30, 90].map((d) =>
    `<button type="button" data-days="${d}" aria-pressed="${d === a.days}">${d} days</button>`).join("");
  const windowNote = `${fmtNumber(sum)} of them in the last ${a.days} days. Days are UTC.`;

  const chart = sum === 0
    ? `<p class="empty">No clicks in the last ${a.days} days.${a.totalClicks === 0 ? " Share the link and visits will appear here." : ""}</p>`
    : barChart(a.daily);

  return `
  <section class="activity" aria-labelledby="activity-h">
    <div class="activity__head">
      <h2 class="activity__total" id="activity-h">${headline}${last ? "," : ""} ${last}</h2>
      <div class="filters filters--small" role="group" aria-label="Time range">${ranges}</div>
    </div>
    ${total ? `<p class="help activity__window">${windowNote}</p>` : ""}
    ${note}
    ${chart}
  </section>
  <div class="breakdowns">
    ${breakdown("Referrers", a.referrers, (l) => (l === "direct" ? "Direct or unknown" : l), true)}
    ${breakdown("Devices", a.devices, (l) => DEVICE_LABELS[l] || l)}
    ${breakdown("Browsers", a.browsers, (l) => l)}
  </div>`;
}

function barChart(daily) {
  const max = Math.max(...daily.map((d) => d.count));
  const nice = niceMax(max);
  const cols = daily.map((d, i) => `
      <div class="bars__col" data-i="${i}" data-label="${escapeHtml(fmtDay(d.label))}" data-count="${d.count}">
        <span class="bars__bar${d.count === 0 ? " is-zero" : ""}" style="--h:${(d.count / nice).toFixed(4)}"></span>
      </div>`).join("");
  const mid = Math.floor((daily.length - 1) / 2);
  const rows = daily.map((d) => `<tr><th scope="row">${escapeHtml(fmtDay(d.label))}</th><td>${fmtNumber(d.count)}</td></tr>`).join("");
  return `
    <figure class="chart">
      <div class="chart__plot">
        <div class="chart__grid" aria-hidden="true">
          <span style="--y:1"><em>${fmtNumber(nice)}</em></span>
          <span style="--y:.5"><em>${fmtNumber(nice / 2)}</em></span>
          <span style="--y:0"><em>0</em></span>
        </div>
        <div class="bars" style="--n:${daily.length}" role="img" aria-label="Daily clicks, ${escapeHtml(fmtDay(daily[0].label))} to ${escapeHtml(fmtDay(daily[daily.length - 1].label))}. Peak ${fmtNumber(max)}.">${cols}</div>
        <div class="chart__tip" hidden></div>
      </div>
      <div class="chart__x" aria-hidden="true">
        <span>${escapeHtml(fmtDay(daily[0].label))}</span>
        <span>${escapeHtml(fmtDay(daily[mid].label))}</span>
        <span>${escapeHtml(fmtDay(daily[daily.length - 1].label))}</span>
      </div>
      <details class="chart__table">
        <summary>View as table</summary>
        <table><thead><tr><th scope="col">Day (UTC)</th><th scope="col">Clicks</th></tr></thead><tbody>${rows}</tbody></table>
      </details>
    </figure>`;
}

// Smallest round axis maximum at or above the peak whose midpoint is a whole number.
function niceMax(max) {
  if (max <= 2) return 2;
  const pow = 10 ** Math.floor(Math.log10(max));
  for (const step of [1, 1.5, 2, 2.5, 3, 4, 5, 6, 8, 10]) {
    const v = step * pow;
    if (v >= max && Number.isInteger(v / 2)) return v;
  }
  return 10 * pow;
}

function breakdown(title, rows, label, mono = false) {
  const total = rows.reduce((s, r) => s + r.count, 0);
  const body = !rows.length
    ? `<p class="empty empty--small">Nothing recorded yet.</p>`
    : `<ul class="meter" role="list">${rows.map((r) => {
      const pct = total ? Math.round((r.count / total) * 100) : 0;
      return `<li>
          <span class="meter__label${mono && r.label !== "direct" ? " mono" : ""}">${escapeHtml(label(r.label))}</span>
          <span class="meter__value"><span class="num">${fmtNumber(r.count)}</span> <span class="meter__pct">${pct}%</span></span>
          <span class="meter__track" aria-hidden="true"><span style="--w:${(r.count / rows[0].count).toFixed(4)}"></span></span>
        </li>`;
    }).join("")}</ul>`;
  return `<section class="breakdown"><h3>${title}</h3>${body}</section>`;
}

/* ----------------------------- behaviour --------------------------- */

function wire(meta) {
  const body = $("detailBody");
  body.onclick = async (e) => {
    const act = e.target.closest("[data-act]");
    const days = e.target.closest("[data-days]");
    if (days) {
      state.days = Number(days.dataset.days);
      refreshDetail();
      return;
    }
    if (!act) return;
    const m = state.meta;
    switch (act.dataset.act) {
      case "copy": {
        const ok = await copyText(m.shortUrl);
        confirmButton(act, ok ? "Copied" : "Copy failed");
        break;
      }
      case "qr": openQr(m.shortCode, m.shortUrl); break;
      case "share": navigator.share({ url: m.shortUrl }).catch(() => {}); break;
      case "delete":
        armOrDelete(act, m.shortCode, () => {
          forgetLink(m.shortCode);
          window.location.hash = "#/links";
        });
        break;
      default: break;
    }
  };

  const form = $("editForm");
  const fill = () => {
    $("editUrl").value = state.meta.longUrl;
    $("editExpires").value = toLocalInput(state.meta.expiresAt);
    $("editNoExpiry").checked = !state.meta.expiresAt;
    $("editExpires").disabled = !state.meta.expiresAt;
    setEditMsg("");
  };
  fill();
  $("editNoExpiry").addEventListener("change", (e) => {
    $("editExpires").disabled = e.target.checked;
    if (!e.target.checked && !$("editExpires").value) $("editExpires").focus();
  });
  form.addEventListener("reset", (e) => { e.preventDefault(); fill(); });
  form.addEventListener("submit", (e) => { e.preventDefault(); save(); });
}

function setEditMsg(text, kind = "error") {
  const el = $("editMsg");
  el.textContent = text;
  el.dataset.kind = text ? kind : "";
}

async function save() {
  const m = state.meta;
  const body = {};
  const url = withScheme($("editUrl").value);
  if (url !== m.longUrl) {
    const check = validateUrl(url);
    if (!check.ok) { setEditMsg(check.reason); $("editUrl").focus(); return; }
    body.url = url;
  }
  const noExpiry = $("editNoExpiry").checked;
  if (noExpiry && m.expiresAt) {
    body.removeExpiry = true;
  } else if (!noExpiry) {
    const iso = fromLocalInput($("editExpires").value);
    if (!iso) { setEditMsg("Pick an expiry time, or choose Never expires."); $("editExpires").focus(); return; }
    const changed = !m.expiresAt || Math.abs(new Date(iso) - new Date(m.expiresAt)) >= 60_000;
    if (changed) {
      if (new Date(iso) <= new Date()) { setEditMsg("Pick an expiry time in the future."); $("editExpires").focus(); return; }
      body.expiresAt = iso;
    }
  }
  if (!Object.keys(body).length) { setEditMsg("Nothing to save. Change the destination or expiry first.", "info"); return; }

  const btn = $("editSave");
  btn.disabled = true;
  try {
    const updated = await api.update(m.shortCode, body);
    state.meta = updated;
    $("detailDest").textContent = updated.longUrl;
    $("detailDest").href = updated.longUrl;
    $("detailStatus").innerHTML = metaLine(updated);
    $("editUrl").value = updated.longUrl;
    setEditMsg("Saved.", "ok");
    confirmButton(btn, "Saved");
    toast("Link updated");
    state.liveKey = "";
    refreshDetail();
  } catch (err) {
    setEditMsg(err.message);
  } finally {
    btn.disabled = false;
  }
}

function wireChart() {
  const plot = document.querySelector("#live .chart__plot");
  if (!plot) return;
  const tip = plot.querySelector(".chart__tip");
  const show = (col) => {
    plot.querySelectorAll(".bars__col.is-hover").forEach((c) => c.classList.remove("is-hover"));
    if (!col) { tip.hidden = true; return; }
    col.classList.add("is-hover");
    const n = Number(col.dataset.count);
    tip.innerHTML = `<strong class="num">${fmtNumber(n)}</strong> ${n === 1 ? "click" : "clicks"}<span>${escapeHtml(col.dataset.label)}</span>`;
    tip.hidden = false;
    const pr = plot.getBoundingClientRect();
    const cr = col.getBoundingClientRect();
    const x = cr.left - pr.left + cr.width / 2;
    tip.style.left = `${Math.min(Math.max(x, 48), pr.width - 48)}px`;
  };
  plot.addEventListener("pointermove", (e) => show(e.target.closest(".bars__col")));
  plot.addEventListener("pointerleave", () => show(null));
}
