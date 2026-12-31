// Same cases as web/lib/domain/domain.test.ts (formatDue and recurrence), in the same time zone
// (Europe/London), so the watch, the website and the phone agree.
process.env.TZ = 'Europe/London'

import test from 'node:test'
import assert from 'node:assert/strict'
import { localDate } from './dates.js'
import {
  effectiveDue, formatDue, isDone, isRecurring, nextDueDay, nextMatchingDay, openItems,
} from './recurrence.js'

const at = (y, m, d, h = 0, min = 0) => localDate(y, m, d, h, min)

test('formatDue: no due date', () => {
  assert.deepEqual(formatDue(null, false, at(2026, 11, 21, 12)), { text: '', status: 'none' })
})

test('formatDue: today with and without time', () => {
  const now = at(2026, 11, 21, 12)
  assert.deepEqual(formatDue(at(2026, 11, 21), false, now), { text: 'Today', status: 'today' })
  assert.deepEqual(formatDue(at(2026, 11, 21, 14), true, now), { text: 'Today 14:00', status: 'today' })
})

test('formatDue: timed earlier today is overdue; past days count', () => {
  const now = at(2026, 11, 21, 12)
  assert.deepEqual(formatDue(at(2026, 11, 21, 9, 30), true, now), { text: 'Overdue · 09:30', status: 'overdue' })
  assert.deepEqual(formatDue(at(2026, 11, 19), false, now), { text: 'Overdue · 2d', status: 'overdue' })
  assert.deepEqual(formatDue(at(2026, 11, 20, 23), true, now), { text: 'Overdue · 1d', status: 'overdue' })
})

test('formatDue: upcoming', () => {
  const now = at(2026, 11, 21, 12) // Saturday
  assert.equal(formatDue(at(2026, 11, 22), false, now).text, 'Tomorrow')
  assert.equal(formatDue(at(2026, 11, 22, 9), true, now).text, 'Tomorrow 09:00')
  assert.equal(formatDue(at(2026, 11, 26), false, now).text, 'Thu')
  assert.equal(formatDue(at(2026, 12, 5), false, now).text, '5 Dec')
  assert.equal(formatDue(at(2027, 1, 10, 8, 15), true, now).text, '10 Jan 2027 08:15')
})

function chore(interval, opts = {}) {
  return {
    id: 't', title: 'Laundry', due_at: null, has_time: 0, done_at: null, recur_interval_days: interval,
    recur_days: null, last_done_at: null, ...opts,
  }
}

test('chore done late in the day resets at start of due day', () => {
  const todo = chore(4, { last_done_at: at(2026, 11, 23, 20, 30) })
  assert.equal(nextDueDay(todo, at(2026, 11, 23)), at(2026, 11, 27))
  assert.equal(isDone(todo, at(2026, 11, 26, 23, 59)), true)
  assert.equal(isDone(todo, at(2026, 11, 27, 0, 1)), false)
})

test('never-done chore is open and due on its first date or today', () => {
  const now = at(2026, 11, 21, 12)
  assert.equal(isDone(chore(3), now), false)
  assert.deepEqual(effectiveDue(chore(3), now), { dueAt: at(2026, 11, 21), hasTime: false })
  const first = at(2026, 11, 25, 9)
  assert.deepEqual(effectiveDue(chore(3, { due_at: first }), now), { dueAt: first, hasTime: false })
})

test('overdue chore keeps its missed due date', () => {
  const todo = chore(1, { last_done_at: at(2026, 11, 23, 8) })
  const now = at(2026, 11, 26, 12)
  assert.equal(isDone(todo, now), false)
  assert.equal(effectiveDue(todo, now).dueAt, at(2026, 11, 24))
})

test('interval crosses month end and DST', () => {
  assert.equal(nextDueDay(chore(7, { last_done_at: at(2026, 10, 22, 23, 30) }), 0), at(2026, 10, 29))
  assert.equal(nextDueDay(chore(10, { last_done_at: at(2026, 11, 25, 10) }), 0), at(2026, 12, 5))
})

test('one-off todos use done_at', () => {
  const now = at(2026, 11, 21, 12)
  assert.equal(isDone(chore(null), now), false)
  assert.equal(isDone(chore(null, { done_at: at(2026, 11, 20) }), now), true)
  assert.equal(isRecurring(chore(0)), false)
})

test('open items hide done chores and sort by effective due', () => {
  const now = at(2026, 11, 21, 12)
  const todos = [
    chore(null, { id: 'undated', title: 'C' }),
    chore(null, { id: 'tomorrow', title: 'D', due_at: at(2026, 11, 22) }),
    chore(4, { id: 'done', title: 'A', last_done_at: at(2026, 11, 20) }),
    chore(2, { id: 'due', title: 'B', last_done_at: at(2026, 11, 19) }),
  ]
  assert.deepEqual(openItems(todos, now).map((i) => i.todo.id), ['due', 'tomorrow', 'undated'])
})

test('calendar recurrence: next matching day, carried forward when missed', () => {
  const mwf = 21 // Mon (1) + Wed (4) + Fri (16)
  const mon = at(2026, 11, 23)
  assert.equal(nextMatchingDay(mwf, mon), mon)
  assert.equal(nextMatchingDay(mwf, at(2026, 11, 24)), at(2026, 11, 25)) // Tue -> Wed

  const todo = chore(null, { recur_days: mwf, last_done_at: at(2026, 11, 23, 21) })
  assert.equal(nextDueDay(todo, at(2026, 11, 23)), at(2026, 11, 25))
  assert.equal(isDone(todo, at(2026, 11, 24, 18)), true)
  assert.equal(isDone(todo, at(2026, 11, 25, 1)), false)

  const thu = at(2026, 11, 26, 10)
  assert.equal(isDone(todo, thu), false)
  assert.equal(effectiveDue(todo, thu).dueAt, at(2026, 11, 25))
})

test('never-done calendar chore: first matching day on or after its due date', () => {
  const mwf = 21
  const tue = chore(null, { recur_days: mwf, due_at: at(2026, 11, 24, 18), has_time: 1 })
  assert.deepEqual(effectiveDue(tue, at(2026, 11, 24, 9)), { dueAt: at(2026, 11, 25), hasTime: false })
  const mon = chore(null, { recur_days: mwf, due_at: at(2026, 11, 23, 18), has_time: 1 })
  assert.deepEqual(effectiveDue(mon, at(2026, 11, 23, 9)), { dueAt: at(2026, 11, 23, 18), hasTime: true })
  assert.equal(nextDueDay(mon, at(2026, 11, 26, 10)), at(2026, 11, 23))
  assert.equal(isDone(mon, at(2026, 11, 26, 10)), false)
  assert.equal(nextDueDay(chore(null, { recur_days: mwf }), at(2026, 11, 24, 10)), at(2026, 11, 25))
})
