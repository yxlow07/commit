import test from 'node:test'
import assert from 'node:assert/strict'
import { fromServer, reconcile, toServerSets } from './live.js'

const row = (o = {}) => ({
  id: 's1', session_id: 's1', routine_id: 'r1', exercise_index: 1, set_no: 2, phase: 'rest', phase_started_at: 5000,
  phase_ends_at: 65000, reps: 8, weight: 42.5, updated_at: 9000, deleted: 0, ...o,
})

test('the server row becomes the engine state', () => {
  const w = fromServer({ state: row(), started_at: 1000, sets: [{ id: 'x', exercise_id: 'e1', set_no: 1, reps: 8, weight: 40, done_at: 3000, skipped: 0 }] })
  assert.deepEqual(w.st, {
    sessionId: 's1', routineId: 'r1', exerciseIndex: 1, setNo: 2, phase: 'rest', phaseStartedAt: 5000, phaseEndsAt: 65000, reps: 8, weight: 42.5,
  })
  assert.equal(w.startedAt, 1000)
  assert.equal(w.rev, 9000)
  assert.equal(w.dirty, false)
  assert.deepEqual(w.logged, [{ exerciseId: 'e1', setNo: 1, reps: 8, weight: 40, doneAt: 3000, skipped: false }])
})

test('numbers sent as strings, a missing end time and skipped sets are handled', () => {
  const w = fromServer({ state: row({ exercise_index: '0', phase_ends_at: null, updated_at: '10' }), sets: [{ exercise_id: 'e', set_no: '3', reps: '0', weight: '0', done_at: '7', skipped: 1 }] })
  assert.equal(w.st.exerciseIndex, 0)
  assert.equal(w.st.phaseEndsAt, null)
  assert.equal(w.rev, 10)
  assert.equal(w.startedAt, 5000, 'falls back to the phase start')
  assert.deepEqual(w.logged[0], { exerciseId: 'e', setNo: 3, reps: 0, weight: 0, doneAt: 7, skipped: true })
})

test('nothing running', () => {
  assert.equal(fromServer(null), null)
  assert.equal(fromServer({ state: null, sets: [] }), null)
})

test('sets go to the server in its own shape', () => {
  assert.deepEqual(toServerSets([{ exerciseId: 'e1', setNo: 2, reps: 5, weight: 60, doneAt: 9, skipped: false }]), [
    { exercise_id: 'e1', set_no: 2, reps: 5, weight: 60, done_at: 9, skipped: false },
  ])
  assert.deepEqual(toServerSets(null), [])
})

const local = (o = {}) => ({ sessionId: 's1', rev: 100, dirty: false, ...o })
const remote = (o = {}) => ({ sessionId: 's1', rev: 100, ...o })

test('reconcile: nothing anywhere', () => {
  assert.equal(reconcile(null, null), 'none')
})

test('reconcile: the phone started a workout the watch does not know', () => {
  assert.equal(reconcile(null, remote()), 'adopt')
})

test('reconcile: the phone moved on, the watch had nothing unsent', () => {
  assert.equal(reconcile(local(), remote({ rev: 200 })), 'adopt')
  assert.equal(reconcile(local(), remote({ rev: 100 })), 'none')
  assert.equal(reconcile(local(), remote({ rev: 50 })), 'none')
})

test('reconcile: the watch has an unsent change: it wins, it was the latest action', () => {
  assert.equal(reconcile(local({ dirty: true }), remote({ rev: 200 })), 'push')
  assert.equal(reconcile(local({ dirty: true }), null), 'push')
  assert.equal(reconcile(local({ dirty: true, rev: 0 }), null), 'push')
})

test('reconcile: it ended elsewhere', () => {
  assert.equal(reconcile(local(), null), 'drop')
})

test('reconcile: a never-sent workout is not dropped just because the server has nothing', () => {
  assert.equal(reconcile(local({ rev: 0 }), null), 'push')
})

test('reconcile: a different workout on the server replaces a clean saved one', () => {
  assert.equal(reconcile(local(), remote({ sessionId: 's2', rev: 1 })), 'adopt')
})
