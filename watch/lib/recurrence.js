// Which todos are open today, ported from web/lib/domain/recurrence.ts and due.ts (themselves ports of
// the phone's Recurrence.kt and DueFormatter.kt), so the watch agrees with the app and the website.
// "Done" is calculated, never stored:
// - Interval mode: done on day D with interval N is due again at the start of day D + N.
// - Calendar mode: done on day D with weekday mask M is due again on the next matching day after D.
// A chore is "done" while today is before that day.

import { addDays, daysBetween, pad, startOfDay } from './dates.js'

export function isRecurring(todo) {
  return (todo.recur_interval_days || 0) > 0 || (todo.recur_days || 0) > 0
}

/** Earliest day on or after `fromDay` that matches the weekday `mask` (Mon = 1 ... Sun = 64). */
export function nextMatchingDay(mask, fromDay) {
  let cur = fromDay
  for (let i = 0; i <= 7; i++) {
    const dow = (new Date(cur).getDay() + 6) % 7 // Monday = 0 ... Sunday = 6
    if ((mask & (1 << dow)) !== 0) return cur
    cur = addDays(cur, 1)
  }
  return fromDay
}

/** Next due day (local midnight) of a recurring todo; the due day of a one-off todo. */
export function nextDueDay(todo, now) {
  if (!isRecurring(todo)) return todo.due_at == null ? null : startOfDay(todo.due_at)
  if ((todo.recur_days || 0) > 0) {
    if (todo.last_done_at == null) {
      return nextMatchingDay(todo.recur_days, todo.due_at == null ? startOfDay(now) : startOfDay(todo.due_at))
    }
    return nextMatchingDay(todo.recur_days, addDays(startOfDay(todo.last_done_at), 1))
  }
  if (todo.last_done_at == null) return todo.due_at == null ? startOfDay(now) : startOfDay(todo.due_at)
  return addDays(startOfDay(todo.last_done_at), todo.recur_interval_days)
}

export function isDone(todo, now) {
  if (!isRecurring(todo)) return todo.done_at != null
  if (todo.last_done_at == null) return false
  const next = nextDueDay(todo, now)
  return next != null && startOfDay(now) < next
}

/** Due instant and whether it has a time, for sorting and labels. */
export function effectiveDue(todo, now) {
  if (!isRecurring(todo)) return { dueAt: todo.due_at == null ? null : todo.due_at, hasTime: todo.has_time === 1 }
  const next = nextDueDay(todo, now)
  // Never done and due on its own due date: keep the due time ("Today 18:00").
  if (todo.last_done_at == null && todo.due_at != null && next === startOfDay(todo.due_at)) {
    return { dueAt: todo.due_at, hasTime: todo.has_time === 1 }
  }
  return { dueAt: next, hasTime: false }
}

export function todoItem(todo, now) {
  const { dueAt, hasTime } = effectiveDue(todo, now)
  return { todo, dueAt, hasTime, isDone: isDone(todo, now), isRecurring: isRecurring(todo) }
}

/** Widget order: by due date, undated last, then title. */
export function compareItems(a, b) {
  if ((a.dueAt == null) !== (b.dueAt == null)) return a.dueAt == null ? 1 : -1
  if (a.dueAt != null && b.dueAt != null && a.dueAt !== b.dueAt) return a.dueAt - b.dueAt
  const x = a.todo.title.toLowerCase()
  const y = b.todo.title.toLowerCase()
  return x < y ? -1 : x > y ? 1 : 0
}

/** Undone items in widget order. */
export function openItems(todos, now) {
  return todos.map((t) => todoItem(t, now)).filter((i) => !i.isDone).sort(compareItems)
}

const WEEKDAYS = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat']
const MONTHS = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec']

/**
 * "Today 14:00", "Overdue · 2d", "Tomorrow", "Thu", "5 Dec", "10 Jan 2027 08:15". The text always says
 * "Overdue" / "Today", so colour is never the only signal. No Intl: the watch's runtime may not have it.
 */
export function formatDue(dueAt, hasTime, now) {
  if (dueAt == null) return { text: '', status: 'none' }
  const due = new Date(dueAt)
  const time = hasTime ? pad(due.getHours()) + ':' + pad(due.getMinutes()) : null

  const overdue = hasTime ? dueAt < now : daysBetween(dueAt, now) > 0
  if (overdue) {
    const daysLate = daysBetween(dueAt, now)
    return { text: 'Overdue · ' + (daysLate === 0 ? time : daysLate + 'd'), status: 'overdue' }
  }

  const days = daysBetween(now, dueAt)
  let day
  if (days === 0) day = 'Today'
  else if (days === 1) day = 'Tomorrow'
  else if (days < 7) day = WEEKDAYS[due.getDay()]
  else if (due.getFullYear() === new Date(now).getFullYear()) day = due.getDate() + ' ' + MONTHS[due.getMonth()]
  else day = due.getDate() + ' ' + MONTHS[due.getMonth()] + ' ' + due.getFullYear()
  return { text: time ? day + ' ' + time : day, status: days === 0 ? 'today' : 'upcoming' }
}
