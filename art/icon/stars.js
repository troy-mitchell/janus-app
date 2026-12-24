// SPDX-License-Identifier: GPL-3.0-only
// The stars around the ring, each one a point in space: a broad, faint Milky Way far behind, and a narrow
// river that comes from the upper left, runs through the ring and leaves to the lower right.

const SEED = 2399460293;

const rotate = (x, y, a) => [x * Math.cos(a) - y * Math.sin(a), x * Math.sin(a) + y * Math.cos(a)];

// Between the space of the canvas and that of the ring, as toRing() in ring.frag
const SIZE = 1.07;
function fromRing([x, y, z]) {
  [y, z] = rotate(y, z, .80);
  [x, y] = rotate(x, y, .5);
  return [(x - .02) * SIZE, (y + .02) * SIZE, z * SIZE];
}
function toRing([x, y, z]) {
  [x, y, z] = [x / SIZE + .02, y / SIZE - .02, z / SIZE];
  [x, y] = rotate(x, y, -.5);
  [y, z] = rotate(y, z, -.80);
  return [x, y, z];
}

// Distance to the glass, as map() in ring.frag
function distance(p) {
  const [x, y, z] = toRing(p), c = rotate(Math.hypot(x, z) - .56, y, Math.atan2(z, x) * .5 + .35);
  const u = Math.abs(c[0]) - .005, v = Math.abs(c[1]) - .25;
  return Math.hypot(Math.max(u, 0), Math.max(v, 0)) + Math.min(Math.max(u, v), 0) - .06;
}

function numbers(state) {
  return () => {
    state |= 0;
    state = state + 0x6D2B79F5 | 0;
    let t = Math.imul(state ^ state >>> 15, 1 | state);
    t = t + Math.imul(t ^ t >>> 7, 61 | t) ^ t;
    return ((t ^ t >>> 14) >>> 0) / 4294967296;
  };
}

const smooth = (a, b, x) => {
  x = Math.max(0, Math.min(1, (x - a) / (b - a)));
  return x * x * (3 - 2 * x);
};

// Clouds of five sizes on each other, 0 to 1. MilkyWay.kt in ui:glass has the same for the app's own sky
function noise(x, y) {
  let sum = 0, share = .5;
  for (let octave = 0; octave < 5; octave++) {
    const i = Math.floor(x), j = Math.floor(y);
    const corner = (a, b) => {
      const wave = Math.sin(a * 127.1 + b * 311.7 + octave * 17.3) * 43758.5453;
      return wave - Math.floor(wave);
    };
    const ease = e => e * e * (3 - 2 * e);
    const a = corner(i, j), b = corner(i + 1, j), c = corner(i, j + 1), d = corner(i + 1, j + 1);
    const u = ease(x - i), v = ease(y - j);
    sum += share * ((a + (b - a) * u) * (1 - v) + (c + (d - c) * u) * v);
    x = x * 2.03 + 3.1;
    y = y * 2.03 + 1.7;
    share *= .5;
  }
  return sum;
}

function sky() {
  const random = numbers(SEED), out = [];
  const bell = () => Math.sqrt(-2 * Math.log(1 - random())) * Math.cos(6.28318 * random());
  // As in a real sky there are the more stars the fainter they are
  const add = (place, light) => {
    const bright = Math.min(.070 * Math.pow(1 - random() * .9998, -.66), 8) * light;
    const size = .0019 + .00095 * Math.min(3, Math.pow(bright, .55));
    out.push({ place, bright, size, chance: random() });
  };

  // The river, in the space of the ring; u is the way along it
  const half = u => .026 + .085 * Math.pow(Math.abs(u) / 1.8, 1.5);
  for (let i = 0; i < 15500; i++) {
    const u = (random() - .5) * 3.6;
    const wide = half(u) * (random() < .5 ? .55 : random() < .75 ? 1 : 1.8), a = bell(), b = bell();
    const across = a * wide / half(u);
    const bend = noise(u * 2.1 + 30, across * .5 + 4) - .5;
    const clump = noise(u * 3.3 + 7, across * 1.1 + bend * 2 + 9);
    if (random() > .28 + .72 * Math.pow(clump * 1.85, 3.4)) continue;
    const x = -.40 * u - .10 * Math.sin(u * 2.1), y = u * .86, z = .16 * Math.sin(u * 1.9);
    add(fromRing([x + a * wide * .80 + b * wide * .25, y + a * wide * .45, z + b * wide - a * wide * .2]), 1.2);
  }
  // The Milky Way far behind, with dark lanes
  for (let i = 0; i < 190000; i++) {
    const x = (random() * 2 - 1) * 2.1, y = bell() * .27;
    const bend = noise(x * 2.2 + 4, y * 2.2 + 9) - .5;
    const lane = noise(x * 3.1 + 20, y * 7.5 + bend * 3 + 3), clump = noise(x * 4 + 7, y * 6 + bend * 2);
    const dark = .92 * smooth(.44, .60, lane) * Math.exp(-y * y / .02);
    if (random() > Math.pow(clump * 1.7, 3.6) * .42 * (1 - dark)) continue;
    add([...rotate(x, y + .10 * Math.sin(x * 1.4), -.60), -1.05], .46);
  }
  // A few anywhere
  for (let i = 0; i < 260; i++) add([(random() * 2 - 1) * 1.6, (random() * 2 - 1) * 1.6, -1.2], .55);
  return out;
}

/** What stands before the glass, and what is seen past or through it: x, y, size, red, green, blue of each. */
function layers() {
  const front = [], behind = [];
  for (const { place: [x, y, z], bright, size, chance } of sky()) {
    let hidden = false;
    for (let h = z; h < 1.05 && !hidden; h += .018) hidden = distance([x, y, h]) < .004;
    const far = .996 - .022 * z, u = x / far, v = y / far;
    if (Math.abs(u) > 1.6 || Math.abs(v) > 1.6) continue;
    // Hardly any color: a little warmer where the glass is warm, a little cooler where it is cool
    const warm = Math.max(0, Math.min(1, .5 - .55 * (u * .75 + v * .65) + (chance - .5) * .9));
    const color = [.80 + .38 * warm, .90 + .02 * warm, 1.25 - .55 * warm];
    (hidden || z < -1.1 ? behind : front).push([u, v, size, ...color.map(c => bright * c)]);
    // The brightest have a halo
    if (bright > 2.2) (hidden ? behind : front).push([u, v, size * 3.2, ...color.map(c => c * bright * .028)]);
  }
  return [front, behind];
}
