// The Agenda screen's rows. Todos you tick on the watch stay in the list, at the bottom, until the day
// is over: the server only sends open todos, so the watch remembers today's ticks itself.
import { formatDue, openItems } from './recurrence.js'

const MAX_ROWS = 60

const sameDay = (a, b) => new Date(a).toDateString() === new Date(b).toDateString()

/** Keeps only the ticks made today. */
export function pruneDone(done, now) {
  return (done || []).filter((d) => sameDay(d.at, now))
}

/** Open todos in widget order, then today's ticked ones (done: true) at the bottom. */
export function agendaEntries(todos, done, now) {
  const ticked = pruneDone(done, now)
  const hidden = {}
  ticked.forEach((d) => {
    hidden[d.id] = true
  })
  const open = openItems(todos || [], now)
    .filter((item) => !hidden[item.todo.id])
    .slice(0, MAX_ROWS)
    .map((item) => {
      const due = formatDue(item.dueAt, item.hasTime, now)
      return {
        kind: 'todo', id: item.todo.id, name: item.todo.title, sub: due.text, group: item.todo.commitment || '',
        hot: due.status === 'overdue', done: false,
      }
    })
  return open.concat(
    ticked.map((d) => ({ kind: 'todo', id: d.id, name: d.name, sub: d.sub, group: d.group, hot: false, done: true })),
  )
}

/** The list of today's ticks after ticking `entry`. */
export function addDone(done, entry, now) {
  return pruneDone(done, now)
    .filter((d) => d.id !== entry.id)
    .concat([{ id: entry.id, name: entry.name, sub: entry.sub, group: entry.group, at: now }])
}

/** The list of today's ticks after un-ticking todo `id`. */
export function removeDone(done, id, now) {
  return pruneDone(done, now).filter((d) => d.id !== id)
}
