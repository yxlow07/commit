// A scrolling list screen with a cached copy: shows what the watch saved last time at once, asks the
// phone for fresh data, and re-draws. Agenda, Lists and one list's entries all use it.
//
// Each row is one block: the name (one line, cut with "..."), a smaller line under it, a big arrow on
// the right, and a hairline underneath. Done rows are muted with a bar through the name and sit at the
// bottom. Tapping a row calls cfg.tap, which opens the item's own page.
import * as hmUI from '@zos/ui'
import { safePage } from './safe.js'
import { C, W, H, label, setText, destroy, fit } from './ui.js'
import { fetchCached, statusText } from './net.js'
import { load } from './store.js'

const ROW_H = 100
const TOP = 86
const TEXT_X = 18
const ARROW = 40
const TEXT_W = W - 20 - TEXT_X - ARROW - 18 // 292
const DIV_W = W - 20 - 2 * TEXT_X // 334
const ICON_SIZE = 64 // the small tiles, assets/bip.s/icons/r_<key>.png
const ICON_TEXT_X = 14 + ICON_SIZE + 14
const ICON_TEXT_W = W - 20 - ICON_TEXT_X - ARROW - 18
const NAME_SIZE = 30
const SUB_SIZE = 22
const NAME_Y = 10
const NAME_H = 44

/** Pixel width of one line of text, so a strike-through bar can match it. Falls back to a rough guess. */
function textWidth(text, size) {
  try {
    const r = hmUI.getTextLayout(text, { text_size: size, text_width: TEXT_W, wrapped: 0 })
    if (r && r.width > 0) return Math.min(TEXT_W, Math.ceil(r.width))
  } catch (e) {
    // Estimate below.
  }
  return Math.min(TEXT_W, Math.ceil(text.length * size * 0.52))
}

/** Width of the strike-through bar for a name `width` px wide: the nearest of the 4 px steps in assets. */
function strikeWidth(width) {
  return Math.min(304, Math.max(8, Math.round(width / 4) * 4))
}

// Zepp list rows can't align text: it is centred in its box. So each row gets its own config whose text
// boxes are exactly as wide as the text (plus a few pixels), which puts the text at the left edge.
const SLACK = 8

function rowConfig(typeId, entry, name, sub) {
  const textX = entry.icon ? ICON_TEXT_X : TEXT_X
  const textW = entry.icon ? ICON_TEXT_W : TEXT_W
  const struck = entry.done
  // With no second line (no due date, no description) the name sits in the middle of the row.
  const nameY = sub ? NAME_Y : Math.round((ROW_H - NAME_H) / 2)
  const nameColor = entry.done ? C.muted : C.ink
  const subColor = entry.done ? C.muted : entry.hot ? C.danger : C.muted
  const images = [
    { x: TEXT_X, y: ROW_H - 2, w: DIV_W, h: 2, key: 'line' },
  ]
  if (!entry.noArrow) images.push({ x: W - 20 - ARROW - 14, y: (ROW_H - ARROW) / 2, w: ARROW, h: ARROW, key: 'arrow', action: true })
  if (entry.icon) images.push({ x: 14, y: (ROW_H - ICON_SIZE) / 2, w: ICON_SIZE, h: ICON_SIZE, key: 'icon', action: true })
  const nameText = textWidth(name, NAME_SIZE)
  const nameW = Math.min(textW, nameText + SLACK)
  // The bar goes through the middle of the name. Its box is exactly as wide as its picture (a wider box
  // would centre the picture inside it), and it is centred on the name's own box.
  if (struck) {
    const w = strikeWidth(nameText)
    images.push({ x: textX + Math.round((nameW - w) / 2), y: nameY + NAME_H / 2, w, h: 2, key: 'strike' })
  }
  const subW = Math.min(textW, textWidth(sub, SUB_SIZE) + SLACK)
  return {
    type_id: typeId,
    item_height: ROW_H,
    item_bg_color: 0x000000,
    item_bg_radius: 0,
    text_view: [
      { x: textX, y: nameY, w: nameW, h: NAME_H, key: 'name', color: nameColor, text_size: NAME_SIZE, action: true },
      { x: textX, y: 56, w: subW, h: 32, key: 'sub', color: subColor, text_size: SUB_SIZE, action: true },
    ],
    text_view_count: 2,
    image_view: images,
    image_view_count: images.length,
  }
}

// A list row scrolls its text sideways when it doesn't fit, so every row is cut to fit up front.
function prepare(entries) {
  return entries.map((e, i) => {
    const textW = e.icon ? ICON_TEXT_W : TEXT_W
    const name = fit(e.name, NAME_SIZE, textW)
    const sub = fit(e.sub, SUB_SIZE, textW)
    return {
      config: rowConfig(i + 1, e, name, sub),
      data: {
        name,
        sub,
        arrow: 'ui/chev.png',
        icon: e.icon ? 'icons/r_' + e.icon + '.png' : '',
        line: 'ui/line.png',
        strike: 'ui/s' + (e.done ? strikeWidth(textWidth(name, NAME_SIZE)) : 8) + '.png',
      },
    }
  })
}

/** The scrolling block-style rows. entries: [{ name, sub, hot?, done? }]; onTap(entry, index). */
export function createRows(entries, onTap, top = TOP, height = 0) {
  const rows = prepare(entries)
  return hmUI.createWidget(hmUI.widget.SCROLL_LIST, {
    x: 10,
    y: top,
    w: W - 20,
    h: height || H - top - 8,
    item_space: 0,
    item_config: rows.map((r) => r.config),
    item_config_count: rows.length,
    data_array: rows.map((r) => r.data),
    data_count: rows.length,
    data_type_config: rows.map((r, i) => ({ start: i, end: i, type_id: i + 1 })),
    data_type_config_count: rows.length,
    item_click_func: (list, index) => {
      const entry = entries[index]
      if (entry) onTap(entry, index)
    },
  })
}

/**
 * cfg: {
 *   title, method (side-service request), cacheKey, empty (text when there are no rows),
 *   entries(data) -> [{ name, sub, hot?, done?, ...anything }],
 *   tap(entry, index)
 * }
 * Pages that change data bump the stored "rev" number; this page notices and redraws from the cache.
 */
export function defineListPage(cfg) {
  Page(
    safePage('list', {
      state: { data: null, entries: [], list: null, empty: null, status: null, dead: false, rev: 0, timer: null },

      build() {
        label({ x: 40, y: 22, w: W - 80, h: 40, text: cfg.title, size: 32 })
        this.state.status = label({ x: 40, y: 58, w: W - 80, h: 24, text: '', size: 18, color: C.muted })
        this.state.rev = load('rev', 0)
        this.show(load(cfg.cacheKey, null))
        fetchCached(this, cfg.method, cfg.cacheKey).then((res) => {
          if (this.state.dead) return
          setText(this.state.status, statusText(res.error, res.message) || '')
          this.show(res.data)
          // A page may bring something else up to date too (the Workouts page: a workout started on the phone).
          if (cfg.refresh) {
            cfg.refresh(this).then(() => {
              if (!this.state.dead) this.show(this.state.data)
            })
          }
        })
        // Back from an item's page after changing it: redraw from the updated cache.
        this.state.timer = setInterval(() => {
          const rev = load('rev', 0)
          if (this.state.dead || rev === this.state.rev) return
          this.state.rev = rev
          this.show(load(cfg.cacheKey, this.state.data))
        }, 400)
      },

      onDestroy() {
        this.state.dead = true
        if (this.state.timer) clearInterval(this.state.timer)
      },

      /** Draws `data` (the raw reply) as rows. */
      show(data) {
        this.state.data = data
        this.state.entries = data ? cfg.entries(data) : []
        this.draw()
      },

      draw() {
        const s = this.state
        if (s.list) {
          destroy([s.list])
          s.list = null
        }
        if (s.empty) {
          destroy([s.empty])
          s.empty = null
        }
        if (s.entries.length === 0) {
          s.empty = label({ x: 30, y: 140, w: W - 60, h: 120, text: cfg.empty, size: 30, color: C.muted, lines: 3 })
          return
        }
        s.list = createRows(s.entries, (entry, index) => cfg.tap(entry, index), TOP)
      },
    }),
  )
}
