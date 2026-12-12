// Sign in / create account. One form, two modes; the server checks everything
// again, this only catches the obvious mistakes before a round trip.

import { api } from "./api.js";
import { $ } from "./format.js";

const USERNAME = /^[a-z0-9][a-z0-9._-]{2,31}$/;

let mode = "signin";
let options = { signupEnabled: true, inviteRequired: false };
let onSignedIn = () => {};
let busy = false;

export function initAuth(handlers) {
  onSignedIn = handlers.onSignedIn;
  $("authForm").addEventListener("submit", onSubmit);
  document.querySelectorAll("[data-auth-mode]").forEach((btn) =>
    btn.addEventListener("click", () => setMode(btn.dataset.authMode, true)));
  $("authUser").addEventListener("input", () => clearError("authUser"));
  $("authPass").addEventListener("input", () => clearError("authPass"));
  $("authInvite").addEventListener("input", () => clearError("authInvite"));
}

/** Shows the sign-in screen. {@code s} is the server's session answer (sign-up options). */
export function showAuth(s, message = "") {
  if (s) options = { signupEnabled: s.signupEnabled, inviteRequired: s.inviteRequired };
  document.querySelectorAll("[data-view]").forEach((el) => { el.hidden = el.dataset.view !== "auth"; });
  document.title = "Sign in – Compression Engine";
  $("authModes").hidden = !options.signupEnabled;
  setMode(options.signupEnabled ? mode : "signin", false);
  setMessage(message, message ? "info" : "error");
  $("auth-h").focus({ preventScroll: true });
}

function setMode(next, focus) {
  mode = next === "signup" && options.signupEnabled ? "signup" : "signin";
  const signup = mode === "signup";
  document.querySelectorAll("[data-auth-mode]").forEach((btn) =>
    btn.setAttribute("aria-pressed", String(btn.dataset.authMode === mode)));
  $("authSubmitLabel").textContent = signup ? "Create account" : "Sign in";
  $("authPass").autocomplete = signup ? "new-password" : "current-password";
  $("authUserHelp").hidden = !signup;
  $("authPassHelp").hidden = !signup;
  $("inviteField").hidden = !(signup && options.inviteRequired);
  $("rememberField").hidden = signup;
  setMessage("");
  ["authUser", "authPass", "authInvite"].forEach(clearError);
  if (focus) $("authUser").focus();
}

function setMessage(text, kind = "error") {
  const el = $("authMsg");
  el.textContent = text;
  el.dataset.kind = kind;
}

function fieldError(id, text) {
  $(id).setAttribute("aria-invalid", "true");
  setMessage(text);
  $(id).focus();
}

function clearError(id) {
  $(id).removeAttribute("aria-invalid");
}

async function onSubmit(event) {
  event.preventDefault();
  if (busy) return;
  const username = $("authUser").value.trim().toLowerCase();
  const password = $("authPass").value;

  if (!username) return fieldError("authUser", "Enter your username.");
  if (!password) return fieldError("authPass", "Enter your password.");
  if (mode === "signup") {
    if (!USERNAME.test(username)) {
      return fieldError("authUser", "Usernames are 3 to 32 characters: letters, digits, dots, dashes or underscores.");
    }
    if (password.length < 10) return fieldError("authPass", "Use a password of at least 10 characters.");
    if (options.inviteRequired && !$("authInvite").value.trim()) {
      return fieldError("authInvite", "Enter the invite code you were given.");
    }
  }

  busy = true;
  const btn = $("authSubmit");
  btn.disabled = true;
  btn.setAttribute("aria-busy", "true");
  setMessage("");
  try {
    const s = mode === "signup"
      ? await api.signup({ username, password, inviteCode: $("authInvite").value.trim() || null })
      : await api.login({ username, password, remember: $("authRemember").checked });
    $("authPass").value = "";
    onSignedIn(s);
  } catch (err) {
    setMessage(err.message);
    if (err.status === 409) $("authUser").focus();
    else if (err.status === 401) { $("authPass").select(); $("authPass").focus(); }
  } finally {
    busy = false;
    btn.disabled = false;
    btn.removeAttribute("aria-busy");
  }
}
