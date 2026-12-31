process.env.TZ = 'Europe/London'

import test from 'node:test'
import assert from 'node:assert/strict'
import { localDate } from './dates.js'
import { addDone, agendaEntries, removeDone } from './agenda.js'

const at = (y, m, d, h = 0, min = 0) => localDate(y, m, d, h, min)
const now = at(2026, 11, 21, 12)
const todo = (id, title, due) => ({
  id, title, commitment: 'Home', due_at: due, has_time: 0, last_done_at: null, done_at: null, recurrence: null,
})

test('open todos in due order, each with its group and due text', () => {
  const todos = [todo('b', 'Bins', at(2026, 11, 23)), todo('a', 'Rent', at(2026, 11, 19))]
  const rows = agendaEntries(todos, [], now)
  assert.deepEqual(rows.map((r) => r.id), ['a', 'b'])
  assert.equal(rows[0].sub, 'Overdue · 2d')
  assert.equal(rows[0].hot, true)
  assert.equal(rows[0].group, 'Home')
  assert.equal(rows[0].done, false)
})

test("a todo ticked today moves to the bottom, marked done, and isn't listed twice", () => {
  const todos = [todo('a', 'Rent', at(2026, 11, 19)), todo('b', 'Bins', at(2026, 11, 23))]
  const rows = agendaEntries(todos, addDone([], agendaEntries(todos, [], now)[0], now), now)
  assert.deepEqual(rows.map((r) => [r.id, r.done]), [['b', false], ['a', true]])
  assert.equal(rows[1].name, 'Rent')
  assert.equal(rows[1].sub, 'Overdue · 2d')
})

test('a todo the server no longer sends still shows as done today', () => {
  const done = addDone([], { id: 'gone', name: 'Call mum', sub: 'Today', group: 'Family' }, now)
  const rows = agendaEntries([], done, now)
  assert.deepEqual(rows.map((r) => [r.id, r.done]), [['gone', true]])
})

test("yesterday's ticks are dropped", () => {
  const done = addDone([], { id: 'old', name: 'Old', sub: '', group: '' }, at(2026, 11, 20, 18))
  assert.deepEqual(agendaEntries([], done, now), [])
})

test('un-ticking removes it from the done list', () => {
  const done = addDone([], { id: 'a', name: 'A', sub: '', group: '' }, now)
  assert.deepEqual(removeDone(done, 'a', now), [])
  assert.equal(removeDone(done, 'other', now).length, 1)
})
