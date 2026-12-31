// One agenda todo or list entry: its name, due date (or description), group, and one big button to mark
// it done (or open again). Afterwards it goes back to the list, where the item has moved to the bottom.
import { back } from '@zos/router'
import { safePage } from '../../utils/safe.js'
import * as hmUI from '@zos/ui'
import { C, W, H, label, toast, fit, textHeight } from '../../utils/ui.js'
import { ask, statusText } from '../../utils/net.js'
import { load, save } from '../../utils/store.js'
import { addDone, removeDone } from '../../lib/agenda.js'
import { setItemDone } from '../../lib/lists.js'

const X = 30
const FULL = W - 2 * X

Page(
  safePage('detail', {
    state: { busy: false },

    build() {
      const e = load('detail', null)
      if (!e) {
        label({ x: X, y: 160, w: FULL, h: 60, text: 'Nothing to show.', size: 28, color: C.muted })
        return
      }
      this.entry = e
      // Stacked by their real heights, so a short name doesn't leave a gap before the due date and group, and
      // centred between the system bar along the top and the tick button at the bottom.
      const parts = [{ text: e.name, size: 34, lines: 3, color: C.ink, gap: 14 }]
      if (e.sub) parts.push({ text: e.sub, size: 26, lines: 2, color: e.hot ? C.danger : C.ink, gap: 10 })
      if (e.group) parts.push({ text: fit(e.group, 24, FULL), size: 24, lines: 1, color: C.muted, gap: 0 })
      parts.forEach((p) => {
        p.h = textHeight(p.text, p.size, FULL, p.lines)
      })
      const total = parts.reduce((sum, p, i) => sum + p.h + (i < parts.length - 1 ? p.gap : 0), 0)
      const TOP = 58 // below the system bar
      const BOTTOM = H - 88 - 22 - 16 // above the tick button
      let y = Math.max(TOP, Math.round(TOP + (BOTTOM - TOP - total) / 2))
      parts.forEach((p) => {
        label({ x: X, y, w: FULL, h: p.h, text: p.text, size: p.size, lines: p.lines, color: p.color })
        y += p.h + p.gap
      })
      // One big tick (or a back arrow when it is already done), centred at the bottom of the screen.
      const pic = e.done ? 'ui/untick' : 'ui/tick'
      this.button = hmUI.createWidget(hmUI.widget.BUTTON, {
        x: (W - 310) / 2, y: H - 88 - 22, w: 310, h: 88, text: '',
        normal_src: pic + '.png', press_src: pic + '_p.png',
        click_func: () => this.toggle(),
      })
    },

    toggle() {
      const e = this.entry
      if (this.state.busy || !e) return
      this.state.busy = true
      const done = !e.done
      const request =
        e.kind === 'todo'
          ? { method: 'TICK_TODO', params: { id: e.id, done } }
          : { method: 'TICK_ITEM', params: { id: e.id, done } }
      ask(this, request.method, request.params).then((reply) => {
        if (reply.error || reply.result === false) {
          this.state.busy = false
          toast(reply.error ? statusText(reply.error, reply.message) : 'Already changed on your phone')
          return
        }
        const now = Date.now()
        if (e.kind === 'todo') {
          save('doneToday', done ? addDone(load('doneToday', []), e, now) : removeDone(load('doneToday', []), e.id, now))
        } else {
          const lists = load('lists', null)
          if (lists && setItemDone(lists, e.listId, e.id, done, now)) save('lists', lists)
        }
        // Tells the list underneath to redraw, then goes back to it.
        save('rev', load('rev', 0) + 1)
        back()
      })
    },
  }),
)
