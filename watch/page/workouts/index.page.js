// Routines as rows: icon on the left, name and exercise count in the middle, an arrow on the right.
import { push } from '@zos/router'
import { defineListPage } from '../../utils/listpage.js'
import { load, save } from '../../utils/store.js'
import { syncActive } from '../../utils/live.js'

// Keys the watch has an image for (the phone's RoutineIcons.kt uses the same ones).
const ICONS = ['dumbbell', 'push', 'pull', 'legs', 'core', 'upper', 'run', 'bike', 'swim', 'stretch', 'boxing', 'heart', 'bolt', 'mountain', 'flame', 'timer', 'star']
const iconOf = (r) => (ICONS.indexOf(r.icon) >= 0 ? r.icon : 'dumbbell')

defineListPage({
  title: 'Workouts',
  method: 'ROUTINES',
  cacheKey: 'routines',
  empty: 'No routines yet. Make one in Commit on your phone.',
  // A workout started on the phone shows up here as "In progress".
  refresh: (page) => syncActive(page),
  entries(routines) {
    const active = load('wk', null)
    return routines.map((r) => {
      const n = (r.exercises || []).length
      const sub = active && active.routineId === r.id ? 'In progress' : n === 1 ? '1 exercise' : n + ' exercises'
      return { name: r.name, sub, icon: iconOf(r), id: r.id }
    })
  },
  tap(entry) {
    // A workout already under way goes straight back to its timers; a new one starts at the preview.
    const saved = load('wk', null)
    const underway = saved && saved.routineId === entry.id && saved.st && saved.st.phase !== 'complete'
    save('nav', { routineId: entry.id })
    push({ url: underway ? 'page/workout/index.page' : 'page/preview/index.page' })
  },
})
