// A BasePage that shows the error on the watch's screen when build() throws, instead of leaving a black
// screen. There is no log viewer on the watch, so this is how a crash gets seen.
import * as hmUI from '@zos/ui'
import { BasePage } from '@zeppos/zml/base-page'

function showError(where, e) {
  try {
    const text = where + ': ' + (e && e.message ? e.message : String(e))
    hmUI.createWidget(hmUI.widget.TEXT, {
      x: 30,
      y: 40,
      w: 330,
      h: 370,
      text,
      text_size: 22,
      color: 0xff6b5e,
      align_h: hmUI.align.LEFT,
      align_v: hmUI.align.TOP,
      text_style: hmUI.text_style.WRAP,
    })
  } catch (inner) {
    // Nothing more can be shown.
  }
}

export function safePage(name, def) {
  const build = def.build
  return BasePage({
    ...def,
    build(...args) {
      try {
        return build.apply(this, args)
      } catch (e) {
        showError(name, e)
      }
    },
  })
}
