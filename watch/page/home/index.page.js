import { safePage } from '../../utils/safe.js'
import { setWakeUpRelaunch } from '@zos/display'
import { push, replace } from '@zos/router'
import { C, W, label, setText, destroy } from '../../utils/ui.js'
import { flushPending } from '../../utils/net.js'
import { load, save } from '../../utils/store.js'
import { createRows } from '../../utils/listpage.js'
import { agendaEntries } from '../../lib/agenda.js'

/** The workout that was under way when the app last closed, or null. */
function workoutUnderway() {
  const saved = load('wk', null)
  return saved && saved.routineId && saved.st && saved.st.phase !== 'complete' ? saved : null
}

/**
 * True once, right after the app starts: a notification or the system can close the app mid-workout, and it
 * starts again at this home page. Going back into the workout then (not on every visit to the home page, or
 * you could never leave a workout) puts you where you were.
 */
function firstOpen() {
  try {
    const g = getApp()._options.globalData
    const fresh = g.fresh !== false
    g.fresh = false
    return fresh
  } catch (e) {
    return false
  }
}

const count = (n, one, many) => (n === 1 ? '1 ' + one : n + ' ' + many)

Page(
  safePage('home', {
    state: { note: null, list: null, dead: false },

    build() {
      const underway = firstOpen() ? workoutUnderway() : null
      if (underway) {
        save('nav', { routineId: underway.routineId })
        replace({ url: 'page/workout/index.page' })
        return
      }
      try {
        setWakeUpRelaunch({ relaunch: false }) // only a workout in progress should reopen the app
      } catch (e) {
        // Not supported: nothing to clear.
      }
      label({ x: 40, y: 22, w: W - 80, h: 44, text: 'Commit', size: 36 })
      this.state.note = label({ x: 40, y: 60, w: W - 80, h: 24, text: this.pendingLine(), size: 18, color: C.muted })
      this.draw()
      // Finished workouts that couldn't be sent (phone out of reach) go now.
      flushPending(this).then(() => {
        if (!this.state.dead) setText(this.state.note, this.pendingLine())
      })
    },

    onDestroy() {
      this.state.dead = true
    },

    // The same block rows as the lists. The line under each name comes from what the watch saved last time.
    draw() {
      const now = Date.now()
      const todos = load('todos', null)
      const lists = load('lists', null)
      const routines = load('routines', null)
      const open = todos ? agendaEntries(todos, [], now).length : null
      const rows = [
        { name: 'Agenda', sub: open == null ? 'Todos and chores' : count(open, 'thing to do', 'things to do'), url: 'page/agenda/index.page' },
        { name: 'Lists', sub: lists ? count(lists.length, 'list', 'lists') : 'Your lists', url: 'page/lists/index.page' },
        { name: 'Workouts', sub: routines ? count(routines.length, 'routine', 'routines') : 'Your routines', url: 'page/workouts/index.page' },
      ]
      if (this.state.list) destroy([this.state.list])
      this.state.list = createRows(rows, (row) => push({ url: row.url }), 90)
    },

    pendingLine() {
      const n = load('pending', []).length
      return n === 0 ? '' : n === 1 ? '1 workout waiting to upload' : n + ' workouts waiting to upload'
    },
  }),
)
