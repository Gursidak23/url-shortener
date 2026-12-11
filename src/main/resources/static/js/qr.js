import { api } from "./api.js";
import { identitySvg } from "./identity.js";
import { $ } from "./format.js";

let wired = false;

export function openQr(code, shortUrl) {
  const dialog = $("qrDialog");
  if (!wired) {
    wired = true;
    dialog.addEventListener("click", (e) => {
      if (e.target.closest("[data-close]") || e.target === dialog) dialog.close();
    });
  }
  const src = api.qrUrl(code);
  $("qrImg").src = src;
  $("qrImg").alt = `QR code for ${shortUrl}`;
  $("qrGlyph").innerHTML = identitySvg(code, 28);
  $("qrUrl").textContent = shortUrl.replace(/^https?:\/\//, "");
  $("qrDownload").href = src;
  $("qrDownload").setAttribute("download", `${code}-qr.svg`);
  if (typeof dialog.showModal === "function") dialog.showModal();
  else dialog.setAttribute("open", "");
}
