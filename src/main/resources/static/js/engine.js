// The Compression Engine: two plates, a URL tape between them, and the token
// that comes out. This module only animates; it never decides whether a link
// was created. The caller drives it from real request outcomes:
//
//   load(url)        tape shows the URL, plates open             (state: loaded)
//   start()          plates creep inward while the request runs  (state: compressing)
//   complete(result) press -> eject token; resolves when settled (state: done)
//   fail()           plates retract, tape restored               (state: error)
//   clear()          empty chamber                               (state: idle)
//
// Plates move with transform only. Gap targets are computed from the measured
// chamber, so the same code drives the horizontal (desktop) and vertical
// (narrow screens) layouts; the axis is read from the CSS layout itself.

import { identitySvg } from "./identity.js";
import { prefersReducedMotion } from "./format.js";

const HOLD = 700;    // creep while waiting on the server
const PRESS = 300;   // final squeeze once the server has answered
const EJECT = 420;   // plates back off, token settles
const RETRACT = 450; // failure: plates open again

const STATUS_TEXT = {
  idle: "Ready",
  loaded: "URL loaded",
  compressing: "Compressing",
  done: "Compressed",
  error: "Stopped",
};

export function createEngine(root, { onPress, onEject } = {}) {
  const chamber = root.querySelector("[data-chamber]");
  const plateA = root.querySelector("[data-plate='a']");
  const tape = root.querySelector("[data-tape]");
  const tapeText = root.querySelector("[data-tape-text]");
  const token = root.querySelector("[data-token]");
  const tokenGlyph = root.querySelector("[data-token-glyph]");
  const tokenCode = root.querySelector("[data-token-code]");
  const statusText = root.querySelector("[data-status]");
  const inCount = root.querySelector("[data-in]");
  const outCount = root.querySelector("[data-out]");
  const saved = root.querySelector("[data-saved]");

  let state = "idle";
  let timers = [];
  let settle = null; // resolves a pending complete() if it is interrupted
  let run = 0;       // invalidates pending timers when a newer action starts

  const axis = () => (getComputedStyle(chamber).getPropertyValue("--axis").trim() === "y" ? "y" : "x");

  function setState(next) {
    state = next;
    root.dataset.state = next;
    statusText.textContent = STATUS_TEXT[next];
  }

  function clearTimers() {
    timers.forEach(clearTimeout);
    timers = [];
    if (settle) { const s = settle; settle = null; s(); }
  }

  function later(ms, fn) {
    const t = setTimeout(fn, prefersReducedMotion() ? 0 : ms);
    timers.push(t);
  }

  // Distance between the plates' inner faces when fully open, along the axis.
  function geometry() {
    const ax = axis();
    const c = ax === "x" ? chamber.clientWidth : chamber.clientHeight;
    const p = ax === "x" ? plateA.offsetWidth : plateA.offsetHeight;
    const inset = parseFloat(getComputedStyle(plateA)[ax === "x" ? "left" : "top"]) || 0;
    const open = c - 2 * (inset + p);
    const tapeSize = ax === "x" ? tape.offsetWidth : tape.offsetHeight;
    const tokenSize = ax === "x" ? token.offsetWidth : token.offsetHeight;
    return { ax, open, tapeSize, tokenSize };
  }

  // Positions both plates so their faces are `gap` apart, and scales the tape to fit.
  function setGap(gap, ms, easing) {
    const g = geometry();
    const clamped = Math.max(0, Math.min(gap, g.open));
    const travel = (g.open - clamped) / 2;
    const scale = g.tapeSize > 0 ? Math.max(0.04, Math.min(1, (clamped - 12) / g.tapeSize)) : 1;
    chamber.style.setProperty("--t", `${prefersReducedMotion() ? 0 : ms}ms`);
    chamber.style.setProperty("--ease", easing);
    chamber.style.setProperty("--travel", `${travel}px`);
    chamber.style.setProperty("--squeeze", scale.toFixed(4));
  }

  const open = (ms = RETRACT) => {
    const g = geometry();
    setGap(g.open, ms, "cubic-bezier(.25,.8,.25,1)");
  };

  function setCounts(input, output) {
    inCount.textContent = input ? input.toLocaleString() : "0";
    outCount.textContent = output ? output.toLocaleString() : "–";
    if (input && output) {
      const pct = Math.max(0, Math.round((1 - output / input) * 100));
      saved.textContent = `${pct}% shorter`;
    } else {
      saved.textContent = "";
    }
  }

  return {
    get state() { return state; },

    clear() {
      run++; clearTimers();
      root.classList.remove("has-tape", "has-token", "is-long");
      tapeText.textContent = "";
      setCounts(0, 0);
      open();
      setState("idle");
    },

    load(url) {
      if (state === "compressing") return; // never disturb an in-flight request
      run++; clearTimers();
      tapeText.textContent = url;
      root.classList.add("has-tape");
      root.classList.remove("has-token");
      setCounts(url.length, 0);
      // Long-URL fade is only applied when the text truly overflows the tape.
      requestAnimationFrame(() => {
        const ax = axis();
        const overflow = ax === "x"
          ? tapeText.scrollWidth > tape.clientWidth - 24
          : tapeText.scrollHeight > tape.clientHeight - 16;
        root.classList.toggle("is-long", overflow);
      });
      open();
      setState("loaded");
    },

    start() {
      run++; clearTimers();
      root.classList.add("has-tape");
      root.classList.remove("has-token");
      setState("compressing");
      const g = geometry();
      setGap(g.open * 0.46, HOLD, "cubic-bezier(.2,.7,.2,1)");
    },

    /** Resolves after the token is settled (immediately under reduced motion). */
    complete({ code, shortUrl }) {
      const id = ++run;
      clearTimers();
      tokenGlyph.innerHTML = identitySvg(code, 28);
      tokenCode.textContent = code;
      setCounts(tapeText.textContent.length, shortUrl.length);

      return new Promise((done) => {
        const resolve = () => { if (settle === done) settle = null; done(); };
        settle = done;
        const g = geometry();
        if (onPress) onPress();
        setGap(Math.max(g.tokenSize - 14, 12), PRESS, "cubic-bezier(.7,0,.3,1)");
        later(PRESS, () => {
          if (id !== run) return resolve();
          root.classList.add("has-token");
          root.classList.remove("has-tape");
          if (onEject) onEject();
          setGap(g.tokenSize + 44, EJECT, "cubic-bezier(.2,.8,.2,1)");
          setState("done");
          later(EJECT, resolve);
        });
      });
    },

    fail() {
      run++; clearTimers();
      root.classList.remove("has-token");
      if (tapeText.textContent) root.classList.add("has-tape");
      open(RETRACT);
      setState("error");
    },

    /** Re-applies the current geometry after a resize or axis change. */
    relayout() {
      if (state === "done") {
        const g = geometry();
        setGap(g.tokenSize + 44, 0, "linear");
      } else if (state === "compressing") {
        const g = geometry();
        setGap(g.open * 0.46, 0, "linear");
      } else {
        open(0);
      }
    },
  };
}
