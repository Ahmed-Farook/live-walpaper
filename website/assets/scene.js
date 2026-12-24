// The climb, drawn as the app draws it (shared/src/com/uphill/app/scene/SceneRenderer.kt).
const TAU = Math.PI * 2, { sin, cos, min, max, abs, hypot, atan2 } = Math;
const hex = n => [n >> 16 & 255, n >> 8 & 255, n & 255];
export const mix = (a, b, t) => a.map((v, i) => v + (b[i] - v) * t);
export const css = (c, a = 1) => `rgba(${c[0] | 0},${c[1] | 0},${c[2] | 0},${a})`;
const WHITE = hex(0xffffff), BLACK = [0, 0, 0];
const light = (stops, slope, figure, night, scene = 'MOUNTAIN') => ({ stops: stops.map(hex), slope: hex(slope), figure: hex(figure), night, scene });
const LAMP = light([0xFFF4D8, 0xFFC86A, 0xEC8A2C, 0x7A360D, 0x140803], 0x1E0E05, 0x0E0603, 0);
const NIGHT = light([0xDDE5F2, 0x91A6CE, 0x3F5080, 0x161D36, 0x05070E], 0x0B0E19, 0x05060C, 1);
const DAWN = light([0xFFF0E4, 0xFFC0A2, 0xD9788A, 0x4E2F55, 0x0E0814], 0x180C16, 0x0C060C, .2);
const DAY = light([0xFFFDF0, 0xFFE6A0, 0xF3B45A, 0x98581F, 0x2A1408], 0x21110A, 0x0F0704, 0);
const DUSK = light([0xFFE7BE, 0xFFA157, 0xD55027, 0x661C10, 0x110504], 0x1B0805, 0x0D0302, .1);
const HOURS = [0, 4.5, 6.5, 9, 16, 18.5, 20.5, 24], KEYS = [NIGHT, NIGHT, DAWN, DAY, DAY, DUSK, NIGHT, NIGHT];
const GLOW = [0, .16, .42, .72, 1];
const LAMPS = {
  MOUNTAIN: LAMP,
  SNOW: light([0xFFFAEE, 0xFFE3B8, 0xA9BEDC, 0x3E587F, 0x0C1526], 0x15233A, 0x0A101C, 0, 'SNOW'),
  DESERT: light([0xFFF3D2, 0xFFCB7A, 0xEE7440, 0x96292A, 0x240810], 0x2A0D0A, 0x140504, 0, 'DESERT'),
  FOREST: light([0xFFFCE0, 0xF1E58C, 0x9DB557, 0x2F5A3C, 0x07150F], 0x0B1D13, 0x050E09, 0, 'FOREST'),
  OCEAN: light([0xFFF8E4, 0xFFDFA3, 0x62B7B2, 0x1C5A73, 0x06151F], 0x0A212D, 0x051017, 0, 'OCEAN'),
  CITY: light([0xFFF1DC, 0xFFC79A, 0xDE8588, 0x573A66, 0x120D1E], 0x1A1427, 0x0B0813, 0, 'CITY'),
  AUTUMN: light([0xFFF9DC, 0xFFDC78, 0xDFA63A, 0x7F4319, 0x1B0E06], 0x260F08, 0x120603, 0, 'AUTUMN'),
};
const PAPERS = {
  MOUNTAIN: [0x3A1E0F, 0x59361E, 0x7E5F47, 0xA29181, 0xC3B9AE, 0xDCD5CB].map(hex),
  SNOW: [0x3C5474, 0x5F7C9F, 0x8AA5C4, 0xB4C8DE, 0xD5E1EE, 0xEDF3F9].map(hex),
  DESERT: [0x5E2217, 0x87391F, 0xAE5A30, 0xCC814A, 0xE2A970, 0xF0CD9F].map(hex),
  FOREST: [0x16351F, 0x24502F, 0x3D6D42, 0x66905E, 0x96B386, 0xC6D5B4].map(hex),
  OCEAN: [0x143B4D, 0x1C566C, 0x2E7D93, 0x5CA6B4, 0x9ACBD0, 0xD8EDEB].map(hex),
  CITY: [0x2C2541, 0x443A5D, 0x66587C, 0x9083A1, 0xBAAFC3, 0xDFD8E1].map(hex),
  AUTUMN: [0x4B1812, 0x7C2B17, 0xB2501E, 0xD8812D, 0xEAB052, 0xF6DA94].map(hex),
};
const NIGHT_PAPER = hex(0x1A2036);
/** The first layer of the ocean scene that is water rather than rock. */
const SEA = 2, GULLS = [[.3, .12, .42], [.4, .02, .3], [.22, .28, .26]];
const between = (a, b, t) => ({ stops: a.stops.map((s, i) => mix(s, b.stops[i], t)), slope: mix(a.slope, b.slope, t),
  figure: mix(a.figure, b.figure, t), night: a.night + (b.night - a.night) * t, scene: b.scene });
/** The light at an hour of the day; null is the warm lamp. */
export const lightAt = (hour, scene = 'MOUNTAIN') => {
  if (hour == null) return LAMPS[scene];
  const h = (hour % 24 + 24) % 24;
  let i = 0; while (i < HOURS.length - 2 && h >= HOURS[i + 1]) i++;
  return { ...between(KEYS[i], KEYS[i + 1], (h - HOURS[i]) / (HOURS[i + 1] - HOURS[i])), scene };
};
const luminance = c => { const f = v => (v /= 255) <= .03928 ? v / 12.92 : ((v + .055) / 1.055) ** 2.4; return .2126 * f(c[0]) + .7152 * f(c[1]) + .0722 * f(c[2]); };
const random = seed => () => { seed = seed + 0x6D2B79F5 | 0; let t = Math.imul(seed ^ seed >>> 15, 1 | seed); t = t + Math.imul(t ^ t >>> 7, 61 | t) ^ t; return ((t ^ t >>> 14) >>> 0) / 4294967296; };
const rnd = random(7), STARS = Array.from({ length: 70 }, () => [rnd(), rnd() * .55, rnd()]), DROPS = Array.from({ length: 60 }, () => [rnd(), rnd()]);

function geometry(w, h, scene) {
  const r = min(w, h) * .075, tall = h > 1.4 * w, footY = (tall ? .62 : .92) * h, rise = tall ? min(.4 * h, .62 * w) : .6 * h;
  const summitY = footY - rise, P = [[-.05 * w, footY], [.25 * w, footY - rise * .05], [.55 * w, summitY + rise * .15], [.82 * w, summitY]];
  const N = 240, xs = [], ys = [], cum = [0];
  for (let i = 0; i <= N; i++) {
    const t = i / N, m = 1 - t, k = [m * m * m, 3 * m * m * t, 3 * m * t * t, t * t * t];
    xs[i] = k.reduce((s, v, j) => s + v * P[j][0], 0); ys[i] = k.reduce((s, v, j) => s + v * P[j][1], 0);
    if (i) cum[i] = cum[i - 1] + hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1]);
  }
  const find = (list, v) => { let lo = 0, hi = N; while (hi - lo > 1) { const m = lo + hi >> 1; list[m] < v ? lo = m : hi = m; } return lo; };
  const curveY = x => {
    if (x <= xs[0]) return ys[0];
    if (x >= P[3][0]) { const t = min(1, (x - P[3][0]) / (w * .4)); return summitY + rise * .12 * t * t; }
    const i = find(xs, x); return ys[i] + (ys[i + 1] - ys[i]) * (x - xs[i]) / (xs[i + 1] - xs[i]);
  };
  const at = s => { s = max(0, min(cum[N], s)); const i = find(cum, s); return [i, (s - cum[i]) / (cum[i + 1] - cum[i])]; };
  return {
    w, h, r, rise, scene, summitY, summitX: P[3][0], glow: max(w, rise * 2.4) * .95, length: cum[N], start: cum[xs.findIndex(x => x >= .3 * w)],
    ridge: x => { const t = x / w; return curveY(x) + r * .035 * (.5 * sin(t * 37 + 1) + .3 * sin(t * 71 + 2) + .2 * sin(t * 133 + 3) + 1); },
    layer: (x, i) => {
      const t = x / w, k = i + 1, y = curveY(x);
      if (scene === 'DESERT') return y + (h - y) * .14 * k + rise * (.05 + .035 * k) - rise * (.05 + .01 * k) * (.6 * sin(t * (4 + k) + k * 1.7) + .3 * sin(t * (9 + k) + k * 2.9));
      if (scene === 'OCEAN' && i >= SEA) {
        // Waves: sharp crests between round troughs, on a sea that lies flatter than the hill.
        const level = y + (footY - y) * .45, crest = 1 - abs(sin(t * (11 + 2.2 * k) + k * 1.3));
        return level + (h - level) * .14 * k + rise * (.02 + .035 * k) - rise * (.04 + .007 * k) * crest - rise * .015 * sin(t * (5 + k) + k);
      }
      if (scene === 'CITY') return y + (h - y) * .14 * k + rise * (.05 + .035 * k) - rise * .03 * (.6 * sin(t * (4 + k) + k * 1.7) + .4 * sin(t * (9 + k) + k * 2.9));
      if (scene === 'AUTUMN') return y + (h - y) * .14 * k + rise * (.05 + .035 * k) - rise * (.045 + .008 * k) * (.6 * sin(t * (6 + k) + k * 2.1) + .35 * sin(t * (12 + k) + k * .8));
      const n = .5 * sin(t * (5 + k) + k * 1.7) + .3 * sin(t * (13 + 2 * k) + k * 2.9) + .35 * abs(sin(t * (27 + 3 * k) + k * .7));
      return y + (h - y) * .14 * k + rise * (.05 + .035 * k) - rise * (.05 + .008 * k) * n;
    },
    point: s => { const [i, f] = at(s); return [xs[i] + (xs[i + 1] - xs[i]) * f, ys[i] + (ys[i + 1] - ys[i]) * f]; },
    normal: s => { const [i] = at(s), a = atan2(ys[i + 1] - ys[i], xs[i + 1] - xs[i]); return [sin(a), -cos(a)]; },
  };
}

const chanceOf = (k, i) => abs(sin(k * 12.9898 + i * 78.233) * 43758.547) % 1;
const shaper = sheet => (...q) => { q.forEach((v, n) => n ? sheet.lineTo(...v) : sheet.moveTo(...v)); sheet.closePath(); };
/** Sails on the nearer waves. */
function boats(sheet, g, i) {
  if (i < SEA || i > 4) return;
  const shape = shaper(sheet), gap = g.w * (.3 + .06 * i);
  for (let x = -.1 * g.w, k = 0; x < g.w * 1.2; x += gap, k++) {
    const chance = chanceOf(k, i), p = x + gap * (chance - .5) * .8, y = g.layer(p, i), z = g.rise * (.075 + .014 * i) * (.8 + .4 * chance);
    if (chance <= .35) continue;
    shape([p - z * .55, y - z * .16], [p + z * .6, y - z * .16], [p + z * .4, y + z * .2], [p - z * .42, y + z * .2]);
    shape([p - z * .5, y - z * .24], [p - z * .03, y - z * 1.3], [p - z * .03, y - z * .24]);
    shape([p + z * .05, y - z * .24], [p + z * .05, y - z * 1.12], [p + z * .5, y - z * .24]);
  }
}
/** A street of houses and towers, side by side; returns their windows. */
function buildings(sheet, g, i) {
  const panes = new Path2D(), shape = shaper(sheet), pane = shaper(panes), gap = g.w * (.052 + .012 * i);
  if (i === 1 || i > 4) return panes;
  const block = (l, r, top, foot) => shape([l, foot], [l, top], [r, top], [r, foot]);
  for (let x = -.2 * g.w, k = 0; x < g.w * 1.2; x += gap, k++) {
    const chance = chanceOf(k, i), half = gap * (.34 + .14 * chanceOf(k + 40, i)), l = x - half, r = x + half;
    const foot = max(g.layer(l, i), g.layer(r, i)) + g.rise * .02, top = g.layer(x, i) - g.rise * (.03 + .012 * i + (.075 + .012 * i) * chance);
    block(l, r, top, foot);
    if (k % 5 === 0) block(x - half * .08, x + half * .08, top - half * 1.1, top + 1);
    if (k % 5 === 2) block(x - half * .55, x + half * .55, top - half * .6, top + 1);
    if (k % 5 === 3) shape([l, top + 1], [x, top - half * .8], [r, top + 1]);
    const columns = half * 2 > gap * .82 ? 3 : 2, q = half * 2 / (columns * 2 + 1);
    for (let y = top + q, row = 0; y + q * 1.3 < foot - g.rise * .03 && row < 6; y += q * 2.4, row++) for (let n = 0; n < columns; n++) if (chanceOf(k * 7 + row * 3 + n, i + 9) > .42) {
      const a = l + q * (1 + n * 2); pane([a, y + q * 1.3], [a, y], [a + q, y], [a + q, y + q * 1.3]);
    }
  }
  return panes;
}
/** Broad trees with round crowns, in loose groups. */
function trees(sheet, g, i) {
  if (i === 1 || i > 4) return;
  const shape = shaper(sheet), gap = g.w * (.085 + .022 * i), crown = (x, y, r) => shape(...Array.from({ length: 16 }, (_, a) => [x + cos(TAU * a / 16) * r, y + sin(TAU * a / 16) * r]));
  for (let x = -.2 * g.w, k = 0; x < g.w * 1.2; x += gap, k++) {
    const chance = chanceOf(k, i), p = x + gap * (chance - .5) * .9, y = g.layer(p, i), z = g.rise * (.08 + .018 * i) * (.75 + .5 * chance);
    if (chance <= .18) continue;
    shape([p - z * .05, y + z * .1], [p - z * .05, y - z * .5], [p + z * .05, y - z * .5], [p + z * .05, y + z * .1]);
    crown(p, y - z * .72, z * .34); crown(p - z * .24, y - z * .52, z * .24); crown(p + z * .25, y - z * .55, z * .25);
  }
}

/** Pines or cacti, cut from the same sheet as layer i. None on the one that carries the cairns. */
function plant(sheet, g, i) {
  if (!['SNOW', 'DESERT', 'FOREST'].includes(g.scene) || i === 1 || i > 4) return;
  const pines = g.scene !== 'DESERT', forest = g.scene === 'FOREST', gap = g.w * (forest ? .06 + .016 * i : .17 + .05 * i);
  const shape = (...q) => { q.forEach((v, n) => n ? sheet.lineTo(...v) : sheet.moveTo(...v)); sheet.closePath(); };
  const post = (x, foot, top, half) => shape([x - half, foot], ...Array.from({ length: 9 }, (_, a) => [x - half * cos(Math.PI * a / 8), top + half - half * sin(Math.PI * a / 8)]), [x + half, foot]);
  const bar = (from, to, y, half) => shape([from, y + half], [from, y - half], [to, y - half], [to, y + half]);
  for (let x = -.2 * g.w, k = 0; x < g.w * 1.2; x += gap, k++) {
    const chance = abs(sin(k * 12.9898 + i * 78.233) * 43758.547) % 1, px = x + gap * (chance - .5) * .8, y = g.layer(px, i);
    let z = g.rise * (pines ? .085 + .02 * i : .06 + .0144 * i) * (.75 + .5 * chance);
    if (!forest && chance <= .3) continue;
    if (pines) for (let n = 0; n < 3; n++) { const foot = y + z * .08 - z * .27 * n, half = z * (.27 - .06 * n); shape([px - half, foot], [px, foot - z * .5], [px + half, foot]); }
    else {
      post(px, y + z * .1, y - z, z * .11); post(px - z * .34, y - z * .36, y - z * .72, z * .08); post(px + z * .34, y - z * .5, y - z * .9, z * .08);
      bar(px - z * .4, px, y - z * .36, z * .075); bar(px, px + z * .4, y - z * .5, z * .075);
    }
  }
}

function draw(c, g, L, f) {
  const { w, h, r } = g, s = g.start + (g.length - g.start) * f.progress, p = g.point(s), n = g.normal(s);
  const C = [p[0] + n[0] * r, p[1] + n[1] * r], glow = [C[0] + r * .7, C[1] + r * 1.3], summit = f.progress >= .999;
  const line = (a, b, width) => { c.lineWidth = width; c.beginPath(); c.moveTo(...a); c.lineTo(...b); c.stroke(); };
  const dot = (x, y, q) => { c.beginPath(); c.arc(x, y, q, 0, TAU); c.fill(); };
  const poly = (...q) => { c.beginPath(); q.forEach((v, i) => i ? c.lineTo(...v) : c.moveTo(...v)); c.closePath(); c.fill(); };
  const trace = (fn, step, close) => { const q = new Path2D(); for (let x = -.05 * w, i = 0; x <= w * 1.06; x += w / step) i++ ? q.lineTo(x, fn(x)) : q.moveTo(x, fn(x)); if (close) { q.lineTo(w * 1.06, h * 1.1); q.lineTo(-.05 * w, h * 1.1); q.closePath(); } return q; };
  c.lineCap = c.lineJoin = 'round';

  const sky = c.createRadialGradient(...glow, 0, ...glow, g.glow);
  L.stops.forEach((v, i) => sky.addColorStop(GLOW[i], css(v)));
  c.fillStyle = sky; c.fillRect(0, 0, w, h);

  if (L.night > .02) {
    const mr = min(w, h) * .042, mx = w * .2, my = max(g.summitY - g.rise * .55, h * .13 + mr);
    for (const [x, y, b] of STARS) if ((f.moon || x > .5) && y * h < g.summitY && hypot(x * w - mx, y * h - my) > mr * 1.4) {
      c.fillStyle = `rgba(244,238,223,${L.night * (.35 + .5 * b)})`; dot(x * w, y * h, (1 + b * 1.5) * min(w, 1100) / 1080 * 1.3);
    }
    c.beginPath();
    for (let i = 0; f.moon && i < 64; i++) {
      const a = Math.PI * i / 32, along = cos(a) * mr, out = abs(sin(a)) * mr * (i <= 32 ? 1 : .5);
      c.lineTo(mx + sin(-.5) * along - cos(-.5) * out, my - cos(-.5) * along - sin(-.5) * out);
    }
    c.fillStyle = `rgba(241,238,220,${L.night})`; c.fill();
  }

  if (g.scene === 'OCEAN' && L.night <= .6) {
    c.strokeStyle = css(L.stops[1], .8 * (1 - L.night)); c.lineWidth = r * .07;
    for (const [gx, gy, size] of GULLS) {
      const x = w * gx, y = g.summitY + g.rise * gy, z = r * size;
      c.beginPath(); c.moveTo(x - z, y - z * .22); c.lineTo(x - z * .55, y - z * .42); c.lineTo(x, y); c.lineTo(x + z * .55, y - z * .42); c.lineTo(x + z, y - z * .22); c.stroke();
    }
  }

  c.fillStyle = css(L.slope); c.fill(trace(g.ridge, 140, true));
  c.strokeStyle = css(L.stops[2], .55); c.lineWidth = w / 360; c.stroke(trace(g.ridge, 140));
  if (g.scene === 'SNOW') {
    const cap = trace(g.ridge, 140);
    for (let x = 1.06 * w; x >= -.06 * w; x -= w / 140) { const t = x / w; cap.lineTo(x, g.ridge(x) + r * (.3 + .12 * sin(t * 23 + 1) + .08 * sin(t * 61))); }
    c.fillStyle = css(mix(mix(hex(0xF3F7FC), L.stops[2], .25), NIGHT_PAPER, L.night * .45)); c.fill(cap);
  }

  // The flag, dark or cream, whichever stands out against the sky behind it.
  const fx = g.summitX + r * 1.3, fy = g.ridge(fx), top = fy - r * 1.4, d = min(.9999, hypot(fx - glow[0], fy - r * .84 - glow[1]) / g.glow);
  const j = GLOW.findIndex(v => d < v) - 1, behind = mix(L.stops[j], L.stops[j + 1], (d - GLOW[j]) / (GLOW[j + 1] - GLOW[j]));
  const flag = luminance(behind) > .17 ? css(L.figure) : '#FFF2D6';
  c.strokeStyle = flag; line([fx, fy], [fx, top], r * .07);
  c.fillStyle = summit ? '#B0121B' : flag; poly([fx, top], [fx + r * .6, top + r * .18], [fx, top + r * .36]);

  for (let i = 0; f.dust > .01 && i < 7; i++) {
    const q = g.point(max(0, s - r * (.2 + i * .28))), sp = 1 - f.dust;
    c.fillStyle = css(mix(L.stops[1], hex(0xF3E6D3), .5), .5 * f.dust);
    dot(q[0] - r * .2 * sp * i / 7, q[1] - r * (.15 + .5 * sp) * (1 + i % 3) / 2, r * (.18 + .35 * sp) * (.6 + i % 4 * .2));
  }

  // Boulder
  const roll = s / r, cr = cos(roll), sr = sin(roll), body = g.scene === 'SNOW' ? mix(hex(0x9DB2CF), L.slope, .25 + .35 * L.night) : mix(L.slope, L.stops[2], .2);
  const v = Array.from({ length: 13 }, (_, k) => { const a = k * TAU / 13 + roll, q = r * (1 + .07 * sin(k * 2.3) + .05 * cos(k * 5.1)); return [C[0] + cos(a) * q, C[1] + sin(a) * q]; });
  c.fillStyle = css(mix(L.stops[1], body, .35)); poly(...v);
  c.fillStyle = css(body); poly(...v.map(q => [q[0] + r * .06, q[1] + r * .07]));
  const inner = (x, y) => [C[0] + (x * cr - y * sr) * r, C[1] + (x * sr + y * cr) * r], a = inner(-.3, -.2), b = inner(.25, -.05), e = inner(-.05, .35);
  c.fillStyle = css(L.stops[2], .14); poly(a, v[9], v[11], b);
  c.fillStyle = css(L.stops[2], .08); poly(b, v[1], e);
  c.strokeStyle = css(L.stops[1], .3); c.lineWidth = r * .03; c.beginPath();
  for (const q of [[v[8], a, b, v[0]], [a, e, v[4]], [b, v[12]], [e, v[6]]]) q.forEach((z, i) => i ? c.lineTo(...z) : c.moveTo(...z));
  c.stroke();

  // Climber
  c.strokeStyle = c.fillStyle = css(L.figure);
  if (summit) {
    const u = r * 1.05, x = C[0] + r * .05, y = C[1] - r * .9, S = [x - .12 * u, y - .92 * u];
    line([x, y], [x + .55 * u, y - .12 * u], .26 * u); line([x + .55 * u, y - .12 * u], [x + .72 * u, y + .6 * u], .18 * u);
    line([x, y], [x + .5 * u, y + .02 * u], .26 * u); line([x + .5 * u, y + .02 * u], [x + .55 * u, y + .68 * u], .18 * u);
    line([x, y], S, .34 * u); line(S, [x - .42 * u, y + .05 * u], .13 * u); line(S, [S[0] + .05 * u, S[1] - .3 * u], .13 * u);
    dot(S[0] + .06 * u, S[1] - .32 * u, .21 * u);
  } else {
    const u = r * 1.12, push = f.pushing, up = push ? .1 : .35;
    let lean = (push ? 50 : 32) * Math.PI / 180, back;
    const pose = q => { const m = g.point(q), H = [m[0] + .08 * u, m[1] - u], S = [H[0] + sin(lean) * u, H[1] - cos(lean) * u]; return [H, S, [S[0] + .85 * u * cos(up), S[1] - .85 * u * sin(up) + (push ? 0 : .25 * u)]]; };
    // Step back until the hands rest on the stone; where the hill is steep, stand up straighter to reach it.
    for (;; lean -= .06) {
      let gap;
      for (back = r * .3; back < r * 5; back += r * .03) { const H = pose(max(0, s - back))[2]; gap = hypot(H[0] - C[0], H[1] - C[1]) - r * .97; if (gap >= 0 && H[0] < C[0]) break; }
      if (gap < r * .06 || lean < .2) break;
    }
    const F = max(0, s - back), [H, S, A] = pose(F), swing = push ? sin(f.phase) * .22 * u : 0;
    const bf = g.point(max(0, F - .7 * u + swing)), ff = g.point(F + .25 * u - swing);
    const bk = [(H[0] + bf[0]) / 2 + .04 * u, (H[1] + bf[1]) / 2 + .03 * u], fk = [(H[0] + ff[0]) / 2 + .34 * u, (H[1] + ff[1]) / 2 - .12 * u];
    line(H, bk, .26 * u); line(bk, bf, .18 * u); line(H, fk, .27 * u); line(fk, ff, .19 * u); line(bf, [bf[0] + .16 * u, bf[1] - .02 * u], .12 * u);
    line(H, S, .34 * u); dot(H[0] + (S[0] - H[0]) * .72, H[1] + (S[1] - H[1]) * .72, .22 * u);
    line(S, A, .14 * u); line([S[0] - .04 * u, S[1] + .06 * u], [A[0] - .02 * u, A[1] + .12 * u], .13 * u);
    const Q = [S[0] + sin(lean + .25) * .34 * u, S[1] - cos(lean + .25) * .34 * u]; line(S, Q, .13 * u); dot(...Q, .21 * u);
  }

  if (g.scene === 'SNOW') {
    c.fillStyle = `rgba(255,255,255,${.75 - .3 * L.night})`;
    DROPS.forEach(([x, y], i) => dot(x * w + sin(f.time * .6 + i) * w * .01, (y + f.time * (.02 + .015 * (i % 3))) % 1 * h, min(w, h) * (.0022 + .0013 * (i % 4))));
  }

  if (g.scene === 'AUTUMN') DROPS.slice(0, 26).forEach(([px, py], i) => {
    const y = (py + f.time * (.025 + .012 * (i % 3))) % 1 * h, x = (px + f.time * .012) % 1 * w + sin(f.time * .9 + i) * w * .02;
    const turn = i * 1.3 + f.time * (.5 + .2 * (i % 3)), z = min(w, h) * .011 * (.8 + .2 * (i % 4)), dx = cos(turn) * z, dy = sin(turn) * z;
    c.fillStyle = css(mix(PAPERS.AUTUMN[2 + i % 3], NIGHT_PAPER, L.night * .55), .95);
    poly([x - dx, y - dy], [x - dy * .5, y + dx * .5], [x + dx, y + dy], [x + dy * .5, y - dx * .5]);
  });

  // Stacked paper, back to front
  PAPERS[g.scene].forEach((base, i) => {
    const y = x => g.layer(x, i), sheet = trace(y, 120, true), col = mix(mix(base, L.stops[2], .12), NIGHT_PAPER, L.night * .6);
    const panes = g.scene === 'CITY' ? buildings(sheet, g, i) : null, foam = g.scene === 'OCEAN' && i >= SEA;
    if (g.scene === 'OCEAN') boats(sheet, g, i); else if (g.scene === 'AUTUMN') trees(sheet, g, i); else plant(sheet, g, i);
    c.save(); c.translate(w * .004, w * .012); c.fillStyle = 'rgba(0,0,0,.35)'; c.fill(sheet); c.restore();
    c.fillStyle = css(col); c.fill(sheet);
    // Dark panes by day, lit ones by lamp and by night.
    if (panes) { c.fillStyle = css(mix(mix(col, BLACK, .2), hex(0xFFDC96), f.lamp ? .9 : L.night ** .6 * .9)); c.fill(panes); }
    c.save(); c.clip(sheet); c.lineWidth = max(.7, w / 720); c.strokeStyle = i < 2 ? css(mix(col, WHITE, .5), .45) : css(mix(col, BLACK, .35), .5);
    for (let k = 1; k < 5; k++) c.stroke(trace(x => y(x) + g.rise * (.032 * k + sin(x / w * (19 + k * 7) + i * 1.9 + k) * .008 * k), 120));
    c.restore();
    c.strokeStyle = foam ? css(mix(col, WHITE, .65 - .3 * L.night), .9) : css(mix(col, L.stops[1], .5), .7); c.lineWidth = w / (foam ? 260 : 500); c.stroke(trace(y, 120));
    if (i === 1) {
      c.fillStyle = css(mix(col, WHITE, .55)); const q = min(w, h * 1.2) * .009;
      const oval = (x, top, bottom, half) => { c.beginPath(); c.ellipse(x, (top + bottom) / 2, half, (bottom - top) / 2, 0, 0, TAU); c.fill(); };
      for (let k = 0; k < f.cairns; k++) {
        const x = w * (.05 + k * .03), t = y(x);
        oval(x, t - q * 1.1, t + q * .2, q * 1.2); oval(x, t - q * 2, t - q * .9, q * .85); oval(x, t - q * 2.7, t - q * 1.85, q * .5);
      }
    }
  });
  if (f.mist > 0) {
    // Mist, and then drizzle, on an afternoon with nothing done yet.
    const fog = c.createLinearGradient(0, h * .2, 0, h * .9); fog.addColorStop(0, 'rgba(185,175,164,0)'); fog.addColorStop(1, `rgba(185,175,164,${.34 * f.mist})`);
    c.fillStyle = fog; c.fillRect(0, 0, w, h);
    for (let i = 0; i < 4; i++) {
      const x = w * ((f.time * .01 + i * .31) % 1.6 - .3), y = h * (.4 + i * .1), cloud = c.createRadialGradient(0, 0, 0, 0, 0, w * .45);
      cloud.addColorStop(0, `rgba(225,216,204,${.16 * f.mist})`); cloud.addColorStop(1, 'rgba(225,216,204,0)');
      c.save(); c.translate(x, y); c.scale(1, .3); c.fillStyle = cloud; dot(0, 0, w * .45); c.restore();
    }
    if (f.mist > .5 && g.scene !== 'SNOW') {
      c.strokeStyle = `rgba(216,207,196,${.22 * (f.mist - .5) * 2})`;
      for (const [x, y] of DROPS) { const top = (y + f.time * .6) % 1 * h; line([x * w, top], [x * w - w * .008, top + h * .025], w / 540); }
    }
  }
  const edge = c.createRadialGradient(w / 2, h / 2, 0, w / 2, h / 2, hypot(w, h) * .62);
  edge.addColorStop(.6, 'rgba(0,0,0,0)'); edge.addColorStop(1, 'rgba(0,0,0,.6)');
  c.fillStyle = edge; c.fillRect(0, 0, w, h);
}

/** One still picture. */
export function still(canvas, { progress = 0, hour = null, cairns = 0, mist = 0, moon = true, scene = 'MOUNTAIN' } = {}) {
  const w = canvas.clientWidth, h = canvas.clientHeight, k = min(2, devicePixelRatio || 1), c = canvas.getContext('2d');
  if (!w || !h) return;
  canvas.width = w * k; canvas.height = h * k; c.scale(k, k);
  paintScene(c, w, h, { progress, hour, cairns, mist, moon, scene });
}
/** The scene as part of another drawing, from its top left corner. */
export function paintScene(c, w, h, { progress = 0, hour = null, cairns = 0, mist = 0, moon = true, scene = 'MOUNTAIN', pushing = false } = {}) {
  draw(c, geometry(w, h, scene), lightAt(hour, scene), { progress, cairns, mist, moon, lamp: hour == null, phase: 0, dust: 0, time: 0, pushing });
}

/** Keeps a canvas at its target: set({ progress, hour, cairns, focusing, mist, scene }). It only draws while something moves. */
export function climb(canvas, first, onLight) {
  const c = canvas.getContext('2d'), still = matchMedia('(prefers-reduced-motion: reduce)');
  let to = { progress: 0, hour: null, cairns: 0, focusing: false, moon: true, mist: 0, scene: 'MOUNTAIN', ...first }, L = lightAt(to.hour, to.scene), from = L, goal = L, fade = 1;
  let progress = first.from ?? to.progress, phase = 0, dust = 0, time = 0, last = 0, frame = 0, g, seen = true;
  const wake = () => { if (!frame && seen) { last = 0; frame = requestAnimationFrame(tick); } };
  const paint = pushing => { if (g) draw(c, g, L, { progress, phase, dust, pushing, cairns: to.cairns, lamp: to.hour == null, moon: to.moon, mist: to.mist, time }); };
  function tick(now) {
    frame = 0;
    const dt = last ? min(.05, (now - last) / 1000) : 0; last = now;
    if (still.matches) { progress = to.progress; fade = 1; dust = 0; }
    const diff = to.progress - progress, moving = abs(diff) > .0015;
    if (moving) { const v = max(abs(diff) * 2.2, .06) * dt; progress += diff > 0 ? min(v, diff) : max(-v, diff); } else progress = to.progress;
    if (fade < 1) fade = min(1, fade + dt * 1.6);
    L = fade < 1 ? between(from, goal, fade * fade * (3 - 2 * fade)) : goal; onLight?.(L);
    const pushing = moving && diff > 0 || to.focusing && !still.matches;
    if (pushing) phase += dt * (moving ? 7 : 2.6);
    dust = max(0, dust - dt * .6); time += dt;
    paint(pushing);
    if (moving || dust || fade < 1 || pushing) frame = requestAnimationFrame(tick);
  }
  new ResizeObserver(() => {
    const w = canvas.clientWidth, h = canvas.clientHeight, k = min(2, devicePixelRatio || 1);
    if (!w || !h) return;
    canvas.width = w * k; canvas.height = h * k; c.setTransform(k, 0, 0, k, 0, 0); g = geometry(w, h, to.scene); paint(false); wake();
  }).observe(canvas);
  new IntersectionObserver(([e]) => { seen = e.isIntersecting; wake(); }).observe(canvas);
  return {
    set(next, quick) {
      if (next.progress - to.progress >= .18 && !still.matches) dust = 1;
      const { hour, scene } = to;
      to = { ...to, ...next };
      if (to.scene !== scene) { from = L = goal = lightAt(to.hour, to.scene); if (g) g = geometry(g.w, g.h, to.scene); }
      else if (to.hour !== hour) { from = L; goal = lightAt(to.hour, to.scene); fade = quick ? 1 : 0; }
      wake();
    },
  };
}
