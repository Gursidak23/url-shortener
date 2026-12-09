// Optional mechanical sound for the press. Off by default, synthesised with
// Web Audio (no audio files), and the AudioContext is only created after the
// user switches sound on - so nothing can autoplay.

const KEY = "ce.sound";
let ctx = null;
let enabled = localStorage.getItem(KEY) === "on";

function context() {
  if (!ctx) {
    const AC = window.AudioContext || window.webkitAudioContext;
    if (!AC) return null;
    ctx = new AC();
  }
  if (ctx.state === "suspended") ctx.resume();
  return ctx;
}

export const sound = {
  get enabled() { return enabled; },

  setEnabled(on) {
    enabled = on;
    localStorage.setItem(KEY, on ? "on" : "off");
    if (on) context(); // created inside the click that enabled it
  },

  /** Low, damped thud: the plates meeting. */
  press() {
    if (!enabled) return;
    const ac = context();
    if (!ac) return;
    const t = ac.currentTime;

    const osc = ac.createOscillator();
    const og = ac.createGain();
    osc.type = "sine";
    osc.frequency.setValueAtTime(140, t);
    osc.frequency.exponentialRampToValueAtTime(55, t + 0.14);
    og.gain.setValueAtTime(0.0001, t);
    og.gain.exponentialRampToValueAtTime(0.12, t + 0.008);
    og.gain.exponentialRampToValueAtTime(0.0001, t + 0.18);
    osc.connect(og).connect(ac.destination);
    osc.start(t);
    osc.stop(t + 0.2);

    const len = Math.floor(ac.sampleRate * 0.05);
    const buf = ac.createBuffer(1, len, ac.sampleRate);
    const data = buf.getChannelData(0);
    for (let i = 0; i < len; i++) data[i] = (Math.random() * 2 - 1) * (1 - i / len);
    const noise = ac.createBufferSource();
    noise.buffer = buf;
    const lp = ac.createBiquadFilter();
    lp.type = "lowpass";
    lp.frequency.value = 900;
    const ng = ac.createGain();
    ng.gain.value = 0.05;
    noise.connect(lp).connect(ng).connect(ac.destination);
    noise.start(t);
  },

  /** Short, quiet tick: the token released. */
  release() {
    if (!enabled) return;
    const ac = context();
    if (!ac) return;
    const t = ac.currentTime;
    const osc = ac.createOscillator();
    const g = ac.createGain();
    osc.type = "triangle";
    osc.frequency.setValueAtTime(1800, t);
    g.gain.setValueAtTime(0.0001, t);
    g.gain.exponentialRampToValueAtTime(0.03, t + 0.004);
    g.gain.exponentialRampToValueAtTime(0.0001, t + 0.05);
    osc.connect(g).connect(ac.destination);
    osc.start(t);
    osc.stop(t + 0.06);
  },
};
