// Deterministic geometric identity for a short code.
//
// The same code always yields the same mark: the code is hashed (FNV-1a) and the
// hash bits pick a family and its parameters. Nothing here is random, and nothing
// depends on render order, so a link looks identical in every view.
//
// Families (all drawn on a 32-unit grid, legible down to ~20px):
//   fold     - a 2x2 lattice of right triangles, each turned to one of four corners
//   loops    - two or three interlocking rings along a turned axis
//   rings    - concentric broken rings, each gap at its own angle
//   segments - a mirrored 3x3 block pattern

const FAMILIES = ["fold", "loops", "rings", "segments"];

export function hashCode(str) {
  let h = 0x811c9dc5;
  for (let i = 0; i < str.length; i++) {
    h ^= str.charCodeAt(i);
    h = Math.imul(h, 0x01000193);
  }
  // Final avalanche so codes differing in one trailing character still diverge.
  h ^= h >>> 16;
  h = Math.imul(h, 0x85ebca6b);
  h ^= h >>> 13;
  return h >>> 0;
}

function bits(h) {
  let cursor = 0;
  return (n) => {
    const v = (h >>> cursor) & ((1 << n) - 1);
    cursor = (cursor + n) % 30;
    return v;
  };
}

export function identityFamily(code) {
  return FAMILIES[hashCode(String(code)) % FAMILIES.length];
}

function fold(take) {
  const cells = [[3, 3], [17, 3], [3, 17], [17, 17]];
  const s = 12;
  const accent = take(2);
  return cells.map(([x, y], i) => {
    const corner = take(2);
    const pts = [
      [[x, y], [x + s, y], [x, y + s]],
      [[x, y], [x + s, y], [x + s, y + s]],
      [[x + s, y], [x + s, y + s], [x, y + s]],
      [[x, y], [x + s, y + s], [x, y + s]],
    ][corner].map((p) => p.join(",")).join(" ");
    const cls = i === accent ? "id-accent" : "id-ink";
    return `<polygon class="${cls}" points="${pts}"/>`;
  }).join("");
}

function loops(take) {
  const count = 2 + (take(1));
  const angle = [0, 45, 90, 135][take(2)];
  const r = count === 2 ? 8 : 6.5;
  const step = count === 2 ? 9 : 8.5;
  const accent = take(2) % count;
  const circles = [];
  for (let i = 0; i < count; i++) {
    const off = (i - (count - 1) / 2) * step;
    circles.push({ cx: 16 + off, i });
  }
  const fills = circles.filter((c) => c.i === accent)
    .map((c) => `<circle class="id-accent" cx="${c.cx}" cy="16" r="${r - 1.5}"/>`).join("");
  const strokes = circles
    .map((c) => `<circle class="id-line" cx="${c.cx}" cy="16" r="${r}"/>`).join("");
  return `<g transform="rotate(${angle} 16 16)">${fills}${strokes}</g>`;
}

function rings(take) {
  const radii = [13, 9, 5];
  const out = radii.map((r) => {
    const gap = [14, 22, 30, 38][take(2)];
    const rot = take(3) * 45;
    return `<circle class="id-line" cx="16" cy="16" r="${r}" pathLength="100"
      stroke-dasharray="${100 - gap} ${gap}" transform="rotate(${rot} 16 16)"/>`;
  }).join("");
  return `${out}<circle class="id-accent" cx="16" cy="16" r="2.4"/>`;
}

function segments(take) {
  // Mirrored left/right, so only columns 0 and 1 are chosen.
  let pattern = take(6);
  if (popcount(pattern) < 3) pattern |= 0b010101;
  const accentRow = take(2) % 3;
  const size = 8;
  const gap = 2;
  const origin = 3;
  let out = "";
  for (let row = 0; row < 3; row++) {
    for (let col = 0; col < 3; col++) {
      const srcCol = col === 2 ? 0 : col;
      const on = (pattern >> (row * 2 + srcCol)) & 1;
      if (!on) continue;
      const x = origin + col * (size + gap);
      const y = origin + row * (size + gap);
      const cls = row === accentRow && col === 1 ? "id-accent" : "id-ink";
      out += `<rect class="${cls}" x="${x}" y="${y}" width="${size}" height="${size}" rx="1"/>`;
    }
  }
  // Keep at least the frame of the centre column visible when it is empty.
  return out || `<rect class="id-ink" x="13" y="3" width="6" height="26" rx="1"/>`;
}

function popcount(n) {
  let c = 0;
  while (n) { c += n & 1; n >>= 1; }
  return c;
}

const DRAW = { fold, loops, rings, segments };

/** Returns an inline SVG string. `size` is the rendered pixel size. */
export function identitySvg(code, size = 32, label) {
  const h = hashCode(String(code));
  const family = FAMILIES[h % FAMILIES.length];
  const take = bits(h >>> 2);
  const body = DRAW[family](take);
  const a11y = label
    ? `role="img" aria-label="${label}"`
    : `aria-hidden="true" focusable="false"`;
  return `<svg class="identity identity--${family}" viewBox="0 0 32 32" width="${size}" height="${size}" ${a11y}>${body}</svg>`;
}
