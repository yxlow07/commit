// Same cases as the phone's WorkoutEngineTest.kt, so the watch and the phone agree on every step.
import test from 'node:test'
import assert from 'node:assert/strict'
import {
  COMPLETE, PREPARE, READY, REST, WORK, WorkoutEngine, volume,
} from './workoutEngine.js'

const exercise = (id, sets, { reps = 8, weight = 60, rest = 60, duration = null, order = 0 } = {}) => ({
  id, name: id, sets, reps, weight, restSeconds: rest, durationSeconds: duration, sortOrder: order,
})

const bench = exercise('bench', 2, { reps: 8, weight: 60, rest: 60 })
const plank = exercise('plank', 2, { rest: 30, duration: 40, order: 1 })
const squat = exercise('squat', 1, { rest: 45, order: 2 })
const t0 = 1_000_000
const s = (seconds) => t0 + seconds * 1000
const logged = (exerciseId, setNo, reps, weight, doneAt, skipped = false) => ({ exerciseId, setNo, reps, weight, doneAt, skipped })

// The engine keeps a count of sets done, so each test builds its own.
const engine = () => new WorkoutEngine([bench, plank], 120)
const three = () => new WorkoutEngine([bench, plank, squat], 120)

test('start prefills the first exercise targets', () => {
  const st = engine().start('session', 'r', t0)
  assert.equal(st.phase, READY)
  assert.equal(st.exerciseIndex, 0)
  assert.equal(st.setNo, 1)
  assert.equal(st.reps, 8)
  assert.equal(st.weight, 60)
  assert.equal(st.phaseEndsAt, null)
})

test('prepare waits for begin, then starts the first set', () => {
  const e = engine()
  const st = e.prepare('session', 'r', t0)
  assert.equal(st.phase, PREPARE)
  assert.equal(st.reps, 8) // the first set is already set up
  // Nothing but "Start workout" does anything on the Get ready screen.
  assert.deepEqual(e.primary(st, s(5)).state, st)
  assert.deepEqual(e.skipSet(st, s(5)).state, st)
  assert.deepEqual(e.endExercise(st, s(5)).state, st)
  assert.deepEqual(e.choose(st, 1, s(5)).state, st)
  assert.deepEqual(e.resolve(st, s(500)).state, st)
  const begun = e.begin(st, s(30))
  assert.equal(begun.phase, READY)
  assert.equal(begun.phaseStartedAt, s(30)) // the set's clock starts now, not when Start was tapped
  assert.equal(begun.phaseEndsAt, null)
  assert.deepEqual(e.begin(begun, s(40)), begun) // beginning twice changes nothing
})

test('done set logs edited values and starts rest', () => {
  const e = engine()
  let st = e.start('session', 'r', t0)
  st = e.adjustReps(st, -2)
  st = e.adjustWeight(st, 2.5)
  const r = e.primary(st, s(10))
  assert.deepEqual(r.logged, [logged('bench', 1, 6, 62.5, s(10))])
  assert.equal(r.state.phase, REST)
  assert.equal(r.state.phaseEndsAt, s(70))
})

test('an ended rest waits for next set, then carries edits', () => {
  const e = engine()
  let st = e.start('session', 'r', t0)
  st = e.adjustWeight(st, 5)
  st = e.primary(st, s(10)).state
  // The rest ran out long ago: still resting (overtime) until the user taps Next set.
  const waiting = e.resolve(st, s(500)).state
  assert.deepEqual(waiting, st)
  const next = e.skip(waiting, s(500)).state
  assert.equal(next.phase, READY)
  assert.equal(next.setNo, 2)
  assert.equal(next.weight, 65)
  assert.equal(next.phaseStartedAt, s(500)) // the new set's timer starts when Next set is tapped
})

test('last set uses rest between exercises, then the timed exercise runs hands-free', () => {
  const e = engine()
  let st = e.start('session', 'r', t0)
  st = e.skip(e.resolve(e.primary(st, s(0)).state, s(60)).state, s(60)).state // set 1 + rest + Next set
  const afterLast = e.primary(st, s(100))
  assert.equal(afterLast.state.phase, REST)
  assert.equal(afterLast.state.phaseEndsAt, s(220)) // 120 s between exercises

  assert.equal(e.resolve(afterLast.state, s(300)).state.phase, REST)
  const work = e.skip(afterLast.state, s(220)).state
  assert.equal(work.phase, WORK)
  assert.equal(work.exerciseIndex, 1)
  assert.equal(work.phaseEndsAt, s(260))

  const rest = e.resolve(work, s(1_000))
  assert.equal(rest.state.phase, REST)
  assert.deepEqual(rest.logged, [logged('plank', 1, 0, 0, s(260))])
  const set2 = e.skip(rest.state, s(1_000)).state
  const done = e.resolve(set2, s(10_000))
  assert.equal(done.state.phase, COMPLETE)
  assert.deepEqual(done.logged, [logged('plank', 2, 0, 0, s(1_040))])
})

test('a late resolve replays every ended timer', () => {
  const timedOnly = new WorkoutEngine([{ ...plank, sortOrder: 0 }], 0)
  const st = timedOnly.start('session', 'r', t0)
  assert.equal(st.phase, READY) // first timed set waits for "Start"
  const running = timedOnly.primary(st, s(0)).state
  assert.equal(running.phase, WORK)
  const mid = timedOnly.resolve(running, s(50)) // 40 s work done, 10 s into 30 s rest
  assert.equal(mid.state.phase, REST)
  assert.equal(mid.logged.length, 1)
  assert.equal(mid.state.phaseEndsAt, s(70))
})

test('skip and add rest', () => {
  const e = engine()
  let st = e.start('session', 'r', t0)
  st = e.primary(st, s(0)).state
  st = e.addRest(st, 30)
  assert.equal(st.phaseEndsAt, s(90))
  const skipped = e.skip(st, s(5)).state
  assert.equal(skipped.phase, READY)
  assert.equal(skipped.setNo, 2)
  assert.deepEqual(e.adjustReps(st, 1), st) // steppers only change the set being prepared
})

test('weight never goes negative and reps never below zero', () => {
  const e = engine()
  let st = { ...e.start('session', 'r', t0), weight: 2.5, reps: 1 }
  st = e.adjustWeight(st, -2.5)
  st = e.adjustWeight(st, -2.5)
  st = e.adjustReps(st, -1)
  st = e.adjustReps(st, -1)
  assert.equal(st.weight, 0)
  assert.equal(st.reps, 0)
})

test('single set, single exercise completes immediately', () => {
  const one = new WorkoutEngine([exercise('curl', 1)], 90)
  const r = one.primary(one.start('session', 'r', t0), s(30))
  assert.equal(r.state.phase, COMPLETE)
  assert.equal(r.logged.length, 1)
  assert.equal(volume(r.logged), 8 * 60)
})

test('choose jumps to another exercise, ready', () => {
  const e = three()
  const st = e.start('session', 'r', t0)
  const jumped = e.choose(st, 2, s(5)).state
  assert.equal(jumped.exerciseIndex, 2)
  assert.equal(jumped.setNo, 1)
  assert.equal(jumped.phase, READY)
  const plankChosen = e.choose(st, 1, s(5)).state // timed exercises wait for Start when chosen, too
  assert.equal(plankChosen.phase, READY)
  assert.equal(plankChosen.phaseEndsAt, null)
})

test('choose during rest keeps the progress of the exercise left', () => {
  const e = three()
  let st = e.start('session', 'r', t0)
  st = e.primary(st, s(10)).state // bench set 1 logged, resting
  assert.equal(st.phase, REST)
  st = e.choose(st, 2, s(20)).state // squat instead
  assert.equal(st.exerciseIndex, 2)
  const afterSquat = e.primary(st, s(30))
  assert.equal(afterSquat.logged[0].exerciseId, 'squat')
  // Squat is finished, so after the rest the workout returns to bench at set 2, not plank.
  const next = e.skip(afterSquat.state, s(40)).state
  assert.equal(next.exerciseIndex, 0)
  assert.equal(next.setNo, 2)
})

test('cannot choose a finished exercise or switch mid-hold', () => {
  const e = three()
  let st = e.start('session', 'r', t0)
  st = e.choose(st, 2, s(1)).state
  st = e.primary(st, s(2)).state // squat done (1 set)
  assert.deepEqual(e.choose(st, 2, s(3)).state, st)
  const work = { ...st, phase: WORK, phaseEndsAt: s(60) }
  assert.deepEqual(e.choose(work, 0, s(4)).state, work)
})

test('completes only when every exercise is done', () => {
  const engine2 = new WorkoutEngine([bench, squat], 0, { bench: 2 })
  // Bench was finished earlier in the session; doing the squat ends the workout.
  const st = { ...engine2.start('session', 'r', t0), exerciseIndex: 1, setNo: 1, reps: 8 }
  assert.equal(engine2.primary(st, s(5)).state.phase, COMPLETE)
  // With bench not done, finishing squat (the last in order) wraps back to bench instead.
  const engine3 = new WorkoutEngine([bench, squat], 0)
  const st3 = engine3.choose(engine3.start('session', 'r', t0), 1, s(1)).state
  const after = engine3.primary(st3, s(5)).state
  assert.equal(after.phase, READY)
  assert.equal(after.exerciseIndex, 0)
})

test('one more set after the last set keeps values, then rests between exercises', () => {
  const e = engine()
  let st = e.start('session', 'r', t0)
  st = e.adjustWeight(st, 5)
  st = e.primary(st, s(10)).state // bench 1
  st = e.skip(st, s(20)).state
  st = e.primary(st, s(30)).state // bench 2: last planned set
  assert.equal(st.phase, REST)
  assert.equal(st.phaseEndsAt, s(150)) // the between-exercises rest
  const extra = e.extraSet(st, s(40)).state
  assert.equal(extra.phase, READY)
  assert.equal(extra.exerciseIndex, 0)
  assert.equal(extra.setNo, 3)
  assert.equal(extra.weight, 65)
  const r = e.primary(extra, s(50))
  assert.deepEqual(r.logged, [logged('bench', 3, 8, 65, s(50))])
  assert.equal(r.state.phase, REST)
  assert.equal(r.state.phaseEndsAt, s(170))
  assert.equal(e.extraSet(r.state, s(55)).state.setNo, 4)
})

test('no extra set while planned sets are left or mid-set', () => {
  const e = engine()
  const st = e.start('session', 'r', t0)
  assert.deepEqual(e.extraSet(st, s(1)).state, st) // READY
  const resting = e.primary(st, s(10)).state // bench 1 of 2
  assert.deepEqual(e.extraSet(resting, s(11)).state, resting)
})

test('one more set after the workout is done', () => {
  const one = new WorkoutEngine([bench], 0, { bench: 1 })
  const st = { ...one.start('session', 'r', t0), setNo: 2 }
  const done = one.primary(st, s(5)).state
  assert.equal(done.phase, COMPLETE)
  const extra = one.extraSet(done, s(10)).state
  assert.equal(extra.phase, READY)
  assert.equal(extra.setNo, 3)
  assert.equal(one.primary(extra, s(20)).state.phase, COMPLETE)
})

test('skip set records a skipped set and goes straight to the next set', () => {
  const e = engine()
  let st = e.start('session', 'r', t0)
  st = e.adjustWeight(st, 5)
  const r = e.skipSet(st, s(10))
  assert.deepEqual(r.logged, [logged('bench', 1, 0, 0, s(10), true)])
  assert.equal(r.state.phase, READY) // no rest after a skip
  assert.equal(r.state.exerciseIndex, 0)
  assert.equal(r.state.setNo, 2)
  assert.equal(r.state.weight, 65) // edits carry
  // Skipping bench's last set moves to the plank, ready (not auto-started).
  const next = e.skipSet(r.state, s(20)).state
  assert.equal(next.phase, READY)
  assert.equal(next.exerciseIndex, 1)
  assert.equal(next.setNo, 1)
})

test('end exercise skips the sets left and starts the next exercise', () => {
  const e = engine()
  let st = e.start('session', 'r', t0)
  st = e.primary(st, s(10)).state // bench 1 of 2, now resting
  const r = e.endExercise(st, s(20))
  assert.deepEqual(r.logged, [logged('bench', 2, 0, 0, s(20), true)])
  assert.equal(r.state.phase, READY)
  assert.equal(r.state.exerciseIndex, 1)
  assert.equal(r.state.phaseEndsAt, null)
  // Ending the last exercise finishes the workout.
  const end = e.endExercise(r.state, s(30))
  assert.equal(end.logged.length, 2)
  assert.equal(end.state.phase, COMPLETE)
})

test('volume counts only sets actually done', () => {
  assert.equal(volume([logged('b', 1, 8, 60, 0), logged('b', 2, 0, 0, 0, true)]), 480)
})
