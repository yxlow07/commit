// Draws the routine icon tiles for the watch: assets/bip.s/icons/<key>.png and <key>_p.png (the pressed
// look). Run from watch/ with `node tools/make-icons.mjs`; the PNGs are committed, so this only needs
// running when an icon changes. The keys are the ones in the phone app (RoutineIcons.kt).
//
// No libraries: each icon is a few shapes (discs, rings, thick segments, polygons) in a 0..100 box,
// rasterised with 3x3 supersampling into a rounded dark tile with a white glyph.
import { deflateSync } from 'node:zlib'
import { mkdirSync, writeFileSync } from 'node:fs'

const TILE = 110 // pixels; three tiles plus gaps fill the watch's 390 px width
const GLYPH = 0.58 // how much of the tile the 0..100 icon box covers
const SS = 3
const RADIUS = 26
const COLORS = { normal: [0x23, 0x23, 0x26], pressed: [0x3a, 0x3a, 0x40] }

// --- shapes: each takes a point (design units) and says whether it is inside --------------------
const seg = (x1, y1, x2, y2, r) => (px, py) => {
  const dx = x2 - x1, dy = y2 - y1
  const t = Math.max(0, Math.min(1, ((px - x1) * dx + (py - y1) * dy) / (dx * dx + dy * dy)))
  return Math.hypot(px - x1 - t * dx, py - y1 - t * dy) <= r
}
const disc = (cx, cy, r) => (px, py) => Math.hypot(px - cx, py - cy) <= r
const ring = (cx, cy, r, t) => (px, py) => Math.abs(Math.hypot(px - cx, py - cy) - r) <= t / 2
const rrect = (x, y, w, h, r) => (px, py) => {
  const cx = Math.min(Math.max(px, x + r), x + w - r), cy = Math.min(Math.max(py, y + r), y + h - r)
  return px >= x && px <= x + w && py >= y && py <= y + h && Math.hypot(px - cx, py - cy) <= r
}
const poly = (pts) => (px, py) => {
  let inside = false
  for (let i = 0, j = pts.length - 1; i < pts.length; j = i++) {
    const [xi, yi] = pts[i], [xj, yj] = pts[j]
    if (yi > py !== yj > py && px < ((xj - xi) * (py - yi)) / (yj - yi) + xi) inside = !inside
  }
  return inside
}
const line = (pts, r) => {
  const parts = []
  for (let i = 0; i + 1 < pts.length; i++) parts.push(seg(pts[i][0], pts[i][1], pts[i + 1][0], pts[i + 1][1], r))
  return (px, py) => parts.some((p) => p(px, py))
}
const wave = (y, amp, r) => line(Array.from({ length: 41 }, (_, i) => [10 + i * 2, y + amp * Math.sin((i / 40) * Math.PI * 4)]), r)

const heart = poly(
  Array.from({ length: 120 }, (_, i) => {
    const t = (i / 120) * Math.PI * 2
    const x = 16 * Math.sin(t) ** 3
    const y = 13 * Math.cos(t) - 5 * Math.cos(2 * t) - 2 * Math.cos(3 * t) - Math.cos(4 * t)
    return [50 + x * 2.7, 46 - y * 2.7]
  }),
)
const star = poly(
  Array.from({ length: 10 }, (_, i) => {
    const a = -Math.PI / 2 + (i * Math.PI) / 5
    const r = i % 2 === 0 ? 44 : 19
    return [50 + r * Math.cos(a), 54 + r * Math.sin(a)]
  }),
)

// --- the icons --------------------------------------------------------------------------------
const ICONS = {
  dumbbell: [seg(22, 50, 78, 50, 4.5), rrect(12, 27, 13, 46, 5), rrect(75, 27, 13, 46, 5), rrect(27, 36, 9, 28, 3), rrect(64, 36, 9, 28, 3)],
  run: [
    disc(62, 18, 9), seg(55, 32, 45, 58, 6.5), seg(54, 36, 70, 48, 4.5), seg(54, 36, 38, 42, 4.5), seg(38, 42, 30, 54, 4.5),
    seg(45, 58, 62, 70, 5.5), seg(62, 70, 58, 90, 5.5), seg(45, 58, 34, 76, 5.5), seg(34, 76, 18, 80, 5.5),
  ],
  bike: [
    ring(25, 68, 17, 6), ring(75, 68, 17, 6), seg(25, 68, 48, 68, 3.2), seg(48, 68, 40, 40, 3.2), seg(40, 40, 25, 68, 3.2),
    seg(40, 40, 66, 40, 3.2), seg(66, 40, 75, 68, 3.2), seg(66, 40, 72, 31, 3.2), seg(33, 34, 46, 34, 3.5),
  ],
  swim: [disc(72, 30, 9), seg(22, 54, 62, 44, 7), seg(60, 45, 78, 56, 4.5), wave(72, 5, 3.2), wave(88, 5, 3.2)],
  stretch: [disc(50, 16, 9), seg(50, 28, 50, 62, 6.5), seg(50, 34, 30, 12, 4.5), seg(50, 34, 70, 12, 4.5), seg(50, 62, 38, 90, 5.5), seg(50, 62, 62, 90, 5.5)],
  boxing: [rrect(26, 14, 50, 50, 22), rrect(34, 62, 34, 22, 5), disc(28, 44, 10), seg(40, 36, 62, 36, 1)],
  heart: [heart],
  bolt: [poly([[58, 4], [22, 54], [46, 54], [38, 96], [78, 40], [54, 40]])],
  mountain: [poly([[4, 86], [36, 26], [54, 56], [68, 38], [96, 86]])],
  flame: [poly([[50, 4], [64, 26], [78, 50], [76, 74], [62, 92], [38, 92], [24, 74], [22, 52], [34, 38], [42, 54], [44, 26]])],
  timer: [ring(50, 58, 34, 7), seg(50, 58, 50, 36, 4), seg(50, 58, 64, 66, 4), rrect(40, 8, 20, 9, 3), seg(50, 16, 50, 22, 3)],
  star: [star],
  // Gym splits, as little people: push-up, pull-up, squat, overhead press.
  push: [
    rrect(4, 88, 92, 5, 2.5), disc(86, 46, 8), seg(10, 78, 68, 52, 7), seg(68, 52, 74, 84, 5), seg(10, 78, 10, 86, 5),
  ],
  pull: [
    rrect(12, 6, 76, 7, 3.5), seg(32, 10, 28, 30, 4.5), seg(28, 30, 44, 40, 4.5), seg(68, 10, 72, 30, 4.5), seg(72, 30, 56, 40, 4.5),
    disc(50, 26, 9), seg(50, 42, 50, 68, 9), seg(50, 68, 42, 94, 5.5), seg(50, 68, 58, 94, 5.5),
  ],
  legs: [
    disc(40, 14, 9), seg(42, 28, 34, 54, 9), seg(34, 54, 64, 58, 9), seg(64, 58, 56, 90, 7.5), seg(56, 90, 76, 92, 5.5),
    seg(44, 32, 72, 38, 5),
  ],
  // Core: a block of abs, two columns of three.
  core: [
    rrect(25, 8, 22, 26, 8), rrect(53, 8, 22, 26, 8),
    rrect(25, 37, 22, 26, 8), rrect(53, 37, 22, 26, 8),
    rrect(27, 66, 20, 26, 8), rrect(53, 66, 20, 26, 8),
  ],
  upper: [
    rrect(10, 8, 80, 7, 3.5), rrect(4, 2, 9, 19, 3), rrect(87, 2, 9, 19, 3),
    seg(50, 54, 28, 20, 5), seg(50, 54, 72, 20, 5), disc(50, 36, 9), seg(50, 50, 50, 76, 10), seg(50, 76, 40, 95, 6), seg(50, 76, 60, 95, 6),
  ],
}

// --- PNG ----------------------------------------------------------------------------------------
const crcTable = new Uint32Array(256).map((_, n) => {
  let c = n
  for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1
  return c >>> 0
})
const crc = (b) => {
  let c = 0xffffffff
  for (const x of b) c = crcTable[(c ^ x) & 255] ^ (c >>> 8)
  return (c ^ 0xffffffff) >>> 0
}
const chunk = (type, data) => {
  const out = Buffer.alloc(12 + data.length)
  out.writeUInt32BE(data.length, 0)
  out.write(type, 4)
  data.copy(out, 8)
  out.writeUInt32BE(crc(out.subarray(4, 8 + data.length)), 8 + data.length)
  return out
}
const png = (size, raw) => {
  const ihdr = Buffer.alloc(13)
  ihdr.writeUInt32BE(size, 0)
  ihdr.writeUInt32BE(size, 4)
  ihdr[8] = 8
  ihdr[9] = 6
  return Buffer.concat([Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]), chunk('IHDR', ihdr), chunk('IDAT', deflateSync(raw)), chunk('IEND', Buffer.alloc(0))])
}

function render(shapes, [br, bg, bb], size = TILE) {
  const radius = (RADIUS * size) / TILE
  const insideTile = (x, y) => {
    const cx = Math.min(Math.max(x, radius), size - radius), cy = Math.min(Math.max(y, radius), size - radius)
    return Math.hypot(x - cx, y - cy) <= radius
  }
  const stride = size * 4 + 1
  const raw = Buffer.alloc(size * stride)
  const scale = (size * GLYPH) / 100
  const offset = (size - 100 * scale) / 2
  for (let y = 0; y < size; y++) {
    raw[y * stride] = 0
    for (let x = 0; x < size; x++) {
      let tile = 0, glyph = 0
      for (let sy = 0; sy < SS; sy++) {
        for (let sx = 0; sx < SS; sx++) {
          const px = x + (sx + 0.5) / SS, py = y + (sy + 0.5) / SS
          if (insideTile(px, py)) tile++
          const gx = (px - offset) / scale, gy = (py - offset) / scale
          if (shapes.some((s) => s(gx, gy))) glyph++
        }
      }
      const a = tile / (SS * SS), g = glyph / (SS * SS)
      const o = y * stride + 1 + x * 4
      raw[o] = Math.round(br + (255 - br) * g)
      raw[o + 1] = Math.round(bg + (255 - bg) * g)
      raw[o + 2] = Math.round(bb + (255 - bb) * g)
      raw[o + 3] = Math.round(255 * a)
    }
  }
  return png(size, raw)
}

const dir = new URL('../assets/bip.s/icons/', import.meta.url)
mkdirSync(dir, { recursive: true })
for (const [key, shapes] of Object.entries(ICONS)) {
  writeFileSync(new URL(key + '.png', dir), render(shapes, COLORS.normal))
  writeFileSync(new URL(key + '_p.png', dir), render(shapes, COLORS.pressed))
  writeFileSync(new URL('r_' + key + '.png', dir), render(shapes, COLORS.normal, 64)) // the small one for list rows
}
console.log('wrote', Object.keys(ICONS).length * 3, 'tiles to', dir.pathname)

// --- list row images: a tick circle (open and done) and a hairline divider ---------------------
// Transparent PNGs, drawn from layers of shapes in a 0..100 box (alpha-blended, 3x3 supersampled).
function pngSized(w, h, raw) {
  const ihdr = Buffer.alloc(13)
  ihdr.writeUInt32BE(w, 0)
  ihdr.writeUInt32BE(h, 4)
  ihdr[8] = 8
  ihdr[9] = 6
  return Buffer.concat([Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]), chunk('IHDR', ihdr), chunk('IDAT', deflateSync(raw)), chunk('IEND', Buffer.alloc(0))])
}

function renderLayers(w, h, layers, pixels = false) {
  const stride = w * 4 + 1
  const raw = Buffer.alloc(h * stride)
  for (let y = 0; y < h; y++) {
    for (let x = 0; x < w; x++) {
      let r = 0, g = 0, b = 0, a = 0
      for (const { shape, color } of layers) {
        let cover = 0
        for (let sy = 0; sy < SS; sy++) for (let sx = 0; sx < SS; sx++) {
          const px = x + (sx + 0.5) / SS, py = y + (sy + 0.5) / SS
          if (pixels ? shape(px, py) : shape((px / w) * 100, (py / h) * 100)) cover++
        }
        const c = cover / (SS * SS)
        if (c === 0) continue
        const outA = c + a * (1 - c)
        r = (color[0] * c + r * a * (1 - c)) / outA
        g = (color[1] * c + g * a * (1 - c)) / outA
        b = (color[2] * c + b * a * (1 - c)) / outA
        a = outA
      }
      const o = y * stride + 1 + x * 4
      raw[o] = Math.round(r); raw[o + 1] = Math.round(g); raw[o + 2] = Math.round(b); raw[o + 3] = Math.round(a * 255)
    }
  }
  return pngSized(w, h, raw)
}

const uiDir = new URL('../assets/bip.s/ui/', import.meta.url)
mkdirSync(uiDir, { recursive: true })
// The big arrow on the right of a row, and the hairline under it.
writeFileSync(new URL('chev.png', uiDir), renderLayers(40, 40, [{ shape: line([[34, 16], [66, 50], [34, 84]], 7.5), color: [0xdc, 0xdc, 0xdf] }]))
writeFileSync(new URL('line.png', uiDir), renderLayers(334, 2, [{ shape: () => true, color: [0x2a, 0x2a, 0x2e] }]))
// Strike-through bars in 4 px steps: a row picks the one closest to its text's width.
for (let w = 8; w <= 304; w += 4) {
  writeFileSync(new URL('s' + w + '.png', uiDir), renderLayers(w, 2, [{ shape: () => true, color: [0xcf, 0xcf, 0xd4] }]))
}
// The big button on an item's page: a pill with a tick (mark as done) or a back arrow (mark as not done).
const PILL_W = 310, PILL_H = 88
const pill = rrect(0, 0, PILL_W, PILL_H, PILL_H / 2)
const tick = line([[124, 46], [148, 68], [192, 24]], 5)
const back = line([[190, 44], [128, 44]], 4.5)
const head = line([[150, 22], [126, 44], [150, 66]], 4.5)
const pillImage = (bg, glyph, shapes) => renderLayers(PILL_W, PILL_H, [{ shape: pill, color: bg }, ...shapes.map((shape) => ({ shape, color: glyph }))], true)
writeFileSync(new URL('tick.png', uiDir), pillImage([0xff, 0xff, 0xff], [0, 0, 0], [tick]))
writeFileSync(new URL('tick_p.png', uiDir), pillImage([0xcf, 0xcf, 0xd4], [0, 0, 0], [tick]))
const play = poly([[139, 22], [139, 66], [180, 44]])
writeFileSync(new URL('start.png', uiDir), pillImage([0xff, 0xff, 0xff], [0, 0, 0], [play]))
writeFileSync(new URL('start_p.png', uiDir), pillImage([0xcf, 0xcf, 0xd4], [0, 0, 0], [play]))
writeFileSync(new URL('untick.png', uiDir), pillImage([0x3a, 0x3a, 0x40], [0xff, 0xff, 0xff], [back, head]))
writeFileSync(new URL('untick_p.png', uiDir), pillImage([0x55, 0x55, 0x5c], [0xff, 0xff, 0xff], [back, head]))
console.log('wrote list row images to', uiDir.pathname)

// --- the same icons for the phone app ----------------------------------------------------------
// White glyph on a transparent background (alpha = coverage), so the phone can tint it like any icon.
// Written to the app's drawable-nodpi folder as routine_icon_<key>.png; ui/workout/RoutineIcons.kt lists them.
const APP_SIZE = 144 // 24 dp at 6x, far more than any phone needs
const APP_GLYPH = 0.84 // how much of the image the 0..100 box covers, so the glyph has the margin a Material icon has
function renderMask(shapes, size) {
  const stride = size * 4 + 1
  const raw = Buffer.alloc(size * stride)
  const scale = (size * APP_GLYPH) / 100
  const offset = (size - 100 * scale) / 2
  for (let y = 0; y < size; y++) {
    for (let x = 0; x < size; x++) {
      let glyph = 0
      for (let sy = 0; sy < SS; sy++) {
        for (let sx = 0; sx < SS; sx++) {
          const gx = (x + (sx + 0.5) / SS - offset) / scale, gy = (y + (sy + 0.5) / SS - offset) / scale
          if (shapes.some((s) => s(gx, gy))) glyph++
        }
      }
      const o = y * stride + 1 + x * 4
      raw[o] = raw[o + 1] = raw[o + 2] = 255
      raw[o + 3] = Math.round((255 * glyph) / (SS * SS))
    }
  }
  return png(size, raw)
}
const appDir = new URL('../../app/src/main/res/drawable-nodpi/', import.meta.url)
mkdirSync(appDir, { recursive: true })
for (const [key, shapes] of Object.entries(ICONS)) writeFileSync(new URL('routine_icon_' + key + '.png', appDir), renderMask(shapes, APP_SIZE))
console.log('wrote', Object.keys(ICONS).length, 'phone icons to', appDir.pathname)
