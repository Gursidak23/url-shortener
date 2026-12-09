// Runs in <head>, before first paint, so a dark page never flashes light.
// A saved choice ("light" or "dark") wins; otherwise follow the system.
(function () {
  var choice = null;
  try { choice = localStorage.getItem("ce.theme"); } catch (e) { /* storage blocked */ }
  var dark = choice === "dark" ||
    (choice !== "light" && window.matchMedia("(prefers-color-scheme: dark)").matches);
  document.documentElement.setAttribute("data-theme", dark ? "dark" : "light");
})();
