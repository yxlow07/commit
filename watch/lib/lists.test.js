import test from 'node:test'
import assert from 'node:assert/strict'
import { listEntries, listSummary, setItemDone } from './lists.js'

const item = (id, title, sort_order, done_at = null, description = '') => ({ id, title, sort_order, done_at, description })

test('open entries first in the phone order, then done ones newest first', () => {
  const list = { items: [item('d1', 'Old', 0, 100), item('b', 'B', 2), item('a', 'A', 1), item('d2', 'New', 3, 500)] }
  assert.deepEqual(
    listEntries(list).map((e) => [e.id, e.done]),
    [['a', false], ['b', false], ['d2', true], ['d1', true]],
  )
})

test('rows show the description on one line, open or done', () => {
  const list = { items: [item('a', 'A', 0, null, 'line one\n  line two'), item('d', 'D', 1, 9, 'was this')] }
  const [open, done] = listEntries(list)
  assert.equal(open.sub, 'line one line two')
  assert.equal(done.sub, 'was this')
  assert.equal(done.done, true)
})

test('only the 20 most recent done entries show', () => {
  const items = Array.from({ length: 30 }, (_, i) => item('d' + i, 'D' + i, i, 1000 + i))
  const rows = listEntries({ items })
  assert.equal(rows.length, 20)
  assert.equal(rows[0].id, 'd29')
})

test('summary line', () => {
  assert.equal(listSummary({ items: [] }), 'Empty')
  assert.equal(listSummary({ items: [item('a', 'A', 0), item('b', 'B', 1)] }), '2 left')
  assert.equal(listSummary({ items: [item('a', 'A', 0), item('b', 'B', 1, 5)] }), '1 left · 1 done')
  assert.equal(listSummary({ items: [item('b', 'B', 1, 5)] }), 'All done')
})

test('ticking and unticking updates the cached copy', () => {
  const lists = [{ id: 'L', items: [item('a', 'A', 0)] }]
  assert.equal(setItemDone(lists, 'L', 'a', true, 777), true)
  assert.equal(lists[0].items[0].done_at, 777)
  assert.equal(setItemDone(lists, 'L', 'a', false, 888), true)
  assert.equal(lists[0].items[0].done_at, null)
  assert.equal(setItemDone(lists, 'L', 'missing', true, 1), false)
  assert.equal(setItemDone(lists, 'X', 'a', true, 1), false)
})
