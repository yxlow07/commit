// What you see before a workout starts: the routine and every exercise with its plan, and one big play
// button to confirm. Nothing starts until you press it.
import * as hmUI from '@zos/ui'
import { replace } from '@zos/router'
import { safePage } from '../../utils/safe.js'
import { C, W, H, label, toast, fit } from '../../utils/ui.js'
import { load, save } from '../../utils/store.js'
import { createRows } from '../../utils/listpage.js'

const BTN_W = 310
const BTN_H = 88
const BTN_Y = H - BTN_H - 22
const LIST_TOP = 134

const num = (n) => (Number.isInteger(Number(n)) ? String(Number(n)) : Number(n).toFixed(1))

/** "3 x 8 · 40 kg" or "3 x 45 s". */
function planOf(e) {
  if (e.duration_seconds > 0) return e.sets + ' x ' + e.duration_seconds + ' s'
  return e.sets + ' x ' + e.reps + (e.weight > 0 ? ' · ' + num(e.weight) + ' kg' : '')
}

Page(
  safePage('preview', {
    build() {
      const nav = load('nav', {}) || {}
      const routine = (load('routines', []) || []).find((r) => r.id === nav.routineId)
      if (!routine || !routine.exercises || routine.exercises.length === 0) {
        label({ x: 30, y: 160, w: W - 60, h: 60, text: 'Routine not found.', size: 28, color: C.muted })
        return
      }
      const exercises = routine.exercises.slice().sort((a, b) => a.sort_order - b.sort_order)
      const saved = load('wk', null)
      const resuming = !!(saved && saved.routineId === routine.id && saved.st && saved.st.phase !== 'complete')
      const n = exercises.length

      label({ x: 40, y: 60, w: W - 80, h: 40, text: fit(routine.name, 32, W - 80), size: 32 })
      label({
        x: 40, y: 98, w: W - 80, h: 26, size: 20, color: C.muted,
        text: resuming ? 'Workout in progress' : n === 1 ? '1 exercise' : n + ' exercises',
      })
      createRows(
        exercises.map((e) => ({ name: e.name, sub: planOf(e), noArrow: true })),
        () => {},
        LIST_TOP,
        BTN_Y - 10 - LIST_TOP,
      )
      hmUI.createWidget(hmUI.widget.BUTTON, {
        x: (W - BTN_W) / 2, y: BTN_Y, w: BTN_W, h: BTN_H, text: '',
        normal_src: 'ui/start.png', press_src: 'ui/start_p.png',
        click_func: () => {
          save('nav', { routineId: routine.id, confirmed: true })
          replace({ url: 'page/workout/index.page' })
        },
      })
    },
  }),
)
