// Look and feel shared by every screen: near-black, large light numerals, quiet buttons. Sized for the
// Bip 6's 390 x 450 square screen; content stays inside the rounded corners.
import * as hmUI from '@zos/ui'
import { getDeviceInfo } from '@zos/device'

// The Bip 6 is 390 x 450. Ask the watch, but never let that call stop a screen from drawing: a throw
// here runs when the file loads and leaves the whole app black.
let size = {}
try {
  size = getDeviceInfo() || {}
} catch (e) {
  size = {}
}
export const W = size.width || 390
export const H = size.height || 450

/** Every button on every screen is this tall with this text, so they all look the same size. */
export const BTN_H = 64
export const BTN_TEXT = 28

export const C = {
  ink: 0xffffff,
  muted: 0x9a9aa3,
  fill: 0x232326,
  fillPress: 0x3a3a40,
  primary: 0xffffff,
  primaryPress: 0xcfcfd4,
  onPrimary: 0x000000,
  danger: 0xff6b5e,
}

/** A text label. `align` is 'left' (default) or 'center' (used for the big timers). */
export function label({ x, y, w, h, text, size = 26, color = C.ink, align = 'left', lines = 1 }) {
  return hmUI.createWidget(hmUI.widget.TEXT, {
    x,
    y,
    w,
    h,
    text,
    text_size: size,
    color,
    align_h: align === 'center' ? hmUI.align.CENTER_H : hmUI.align.LEFT,
    align_v: hmUI.align.CENTER_V,
    text_style: lines > 1 ? hmUI.text_style.WRAP : hmUI.text_style.ELLIPSIS,
  })
}

/** A rounded button. kind: 'primary' (white), 'secondary' (grey), 'quiet' (grey, muted text) or 'danger' (red). */
export function button({ x, y, w, h = BTN_H, text, onClick, kind = 'secondary', size = BTN_TEXT }) {
  const primary = kind === 'primary'
  const danger = kind === 'danger'
  return hmUI.createWidget(hmUI.widget.BUTTON, {
    x,
    y,
    w,
    h,
    text,
    text_size: size,
    radius: Math.min(h / 2, 28),
    color: primary ? C.onPrimary : danger ? 0xffffff : kind === 'quiet' ? C.muted : C.ink,
    normal_color: primary ? C.primary : danger ? 0xc93c32 : C.fill,
    press_color: primary ? C.primaryPress : danger ? 0x9e2f27 : C.fillPress,
    click_func: onClick,
  })
}

export function setText(widget, text) {
  if (widget) widget.setProperty(hmUI.prop.TEXT, text)
}

export function destroy(widgets) {
  widgets.forEach((w) => {
    try {
      hmUI.deleteWidget(w)
    } catch (e) {
      // Already gone.
    }
  })
  widgets.length = 0
}

export function toast(text) {
  try {
    hmUI.showToast({ text })
  } catch (e) {
    // Toasts are a nicety.
  }
}

/**
 * `text` shortened with an ellipsis to fit one line of `width` pixels at `size`. Zepp list rows scroll
 * long text sideways by themselves, which looks odd, so rows are shortened here instead.
 */
export function fit(text, size, width) {
  const t = text == null ? '' : String(text)
  if (!t) return t
  try {
    const r = hmUI.getTextLayout(t, { text_size: size, text_width: width, wrapped: 1, rows_max: 1 })
    if (r && typeof r.text === 'string' && r.result !== -1) return r.text
  } catch (e) {
    // Fall back to a rough count of characters.
  }
  const max = Math.max(2, Math.floor(width / (size * 0.55)))
  return t.length > max ? t.slice(0, max - 1) + '...' : t
}

/**
 * Height in px that `text` takes at `size` when wrapped to `width`, at most `maxLines` lines. Used to stack
 * text blocks one under the other without gaps when the text is short.
 */
export function textHeight(text, size, width, maxLines) {
  const line = Math.round(size * 1.3)
  try {
    const r = hmUI.getTextLayout(String(text), { text_size: size, text_width: width, wrapped: 1 })
    if (r && r.height > 0) return Math.min(maxLines * line, Math.ceil(r.height) + 4)
  } catch (e) {
    // Estimate below.
  }
  const perLine = Math.max(1, Math.floor(width / (size * 0.52)))
  return Math.min(maxLines, Math.max(1, Math.ceil(String(text).length / perLine))) * line
}
