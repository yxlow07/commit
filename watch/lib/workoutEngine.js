// The workout state machine, ported from the phone's domain/WorkoutEngine.kt. Pure: no clock, no Zepp
// imports. Every transition takes `now` (epoch ms), and resolve() replays any timers that have already
// ended, so a screen-off or a late redraw always lands on the right step.
//
// Flow per set: READY (edit reps/weight, "Done set") -> REST -> "Next set" -> next set.
// A rest that runs out stays in REST (overtime) until the user taps Next set.
// Timed exercises: READY ("Start") -> WORK (timer) -> REST -> Next set -> WORK.
// After an exercise's last set the rest is the routine's longer rest between exercises, then the next
// exercise that still has sets left; once every exercise is finished the workout is COMPLETE.
//
// State: { sessionId, routineId, exerciseIndex, setNo, phase, phaseStartedAt, phaseEndsAt, reps, weight }
// Exercise: { id, name, sets, reps, weight, restSeconds, durationSeconds (null when not timed), sortOrder }
// A logged set: { exerciseId, setNo, reps, weight, doneAt, skipped }

export const PREPARE = 'prepare'
export const READY = 'ready'
export const WORK = 'work'
export const REST = 'rest'
export const COMPLETE = 'complete'

export const WEIGHT_STEP_KG = 2.5
export const ADD_REST_SECONDS = 30

/** Rounds half to even, like kotlin.math.round, so weights match the phone exactly. */
function roundHalfEven(x) {
  const r = Math.round(x)
  return Math.abs(x % 1) === 0.5 && r % 2 !== 0 ? r - 1 : r
}

const step = (state, logged = []) => ({ state, logged })

export class WorkoutEngine {
  /**
   * @param exercises exercises in routine order
   * @param restBetweenExercisesS the routine's longer rest between exercises
   * @param done sets already dealt with per exercise id (logged or skipped), e.g. { bench: 2 }
   */
  constructor(exercises, restBetweenExercisesS, done = {}) {
    this.exercises = exercises
    this.restBetweenExercisesS = restBetweenExercisesS
    this.doneCounts = { ...done }
  }

  doneOf(index) {
    const ex = this.exercises[index]
    return ex ? this.doneCounts[ex.id] || 0 : 0
  }

  remaining(index) {
    const ex = this.exercises[index]
    return ex ? ex.sets - this.doneOf(index) : 0
  }

  /** The next exercise after `current` (wrapping round) that still has sets left, or null when all are done. */
  nextIndex(current) {
    const n = this.exercises.length
    for (let i = 1; i <= n; i++) {
      const idx = (current + i) % n
      if (this.remaining(idx) > 0) return idx
    }
    return null
  }

  start(sessionId, routineId, now) {
    const base = {
      sessionId, routineId, exerciseIndex: 0, setNo: 1, phase: READY, phaseStartedAt: now,
      phaseEndsAt: null, reps: 0, weight: 0,
    }
    // First set waits for the user even when timed, so a plank doesn't start on "Start workout".
    return this.enterSet(base, 0, 1, now, false, false)
  }

  /** What tapping Start on a routine begins: the "Get ready" screen, holding the first set as start() sets it up. */
  prepare(sessionId, routineId, now) {
    const s = this.start(sessionId, routineId, now)
    return s.phase === COMPLETE ? s : { ...s, phase: PREPARE }
  }

  /** "Start workout" on the Get ready screen: the first set is ready, and its timer starts now. */
  begin(state, now) {
    return state.phase === PREPARE ? { ...state, phase: READY, phaseStartedAt: now, phaseEndsAt: null } : state
  }

  exercise(state) {
    return this.exercises[state.exerciseIndex] || null
  }

  /** Replays every timer that has ended by `now`. */
  resolve(state, now) {
    let s = state
    const logged = []
    for (;;) {
      const endsAt = s.phaseEndsAt
      if (endsAt == null || endsAt > now) break
      if (s.phase === WORK) {
        logged.push(this.log(s, endsAt))
        s = this.afterSet(s, endsAt)
      } else {
        break // an ended rest waits for "Next set" (overtime); it never moves on by itself
      }
    }
    return step(s, logged)
  }

  /** Main button: "Done set" logs the set with the edited values; on a timed exercise it is "Start". */
  primary(state, now) {
    if (state.phase !== READY) return step(state)
    const ex = this.exercise(state)
    if (!ex) return step(this.complete(state, now))
    const duration = ex.durationSeconds
    if (duration != null && duration > 0) {
      return step({ ...state, phase: WORK, phaseStartedAt: now, phaseEndsAt: now + duration * 1000 })
    }
    const logged = this.log(state, now) // first: the count it adds decides what comes next
    return step(this.afterSet(state, now), [logged])
  }

  /** Switch to another exercise: allowed between sets (READY) and during a rest, for one with sets left. */
  choose(state, index, now) {
    if (state.phase !== READY && state.phase !== REST) return step(state)
    if (this.remaining(index) <= 0) return step(state)
    if (index === state.exerciseIndex && state.phase === READY) return step(state)
    return step(this.enterSet(state, index, this.doneOf(index) + 1, now, false, false))
  }

  /** "One more set": after an exercise's planned sets, adds another of the same exercise, keeping reps and weight. */
  extraSet(state, now) {
    if (state.phase !== REST && state.phase !== COMPLETE) return step(state)
    const i = state.exerciseIndex
    if (!this.exercises[i] || this.remaining(i) > 0) return step(state)
    return step(this.enterSet(state, i, this.doneOf(i) + 1, now, false, true))
  }

  /** "Skip set": the waiting set is passed over without logging reps, and the next one starts at once, no rest. */
  skipSet(state, now) {
    if (state.phase !== READY) return step(state)
    if (!this.exercise(state)) return step(state)
    const skipped = this.skipped(state, state.setNo, now)
    return step(this.moveOn(state, now), [skipped])
  }

  /** "End exercise": its remaining sets are skipped, and the next exercise with sets left starts ready, or the workout is done. */
  endExercise(state, now) {
    if (state.phase !== READY && state.phase !== REST) return step(state)
    const ex = this.exercise(state)
    if (!ex) return step(state)
    const first = this.doneOf(state.exerciseIndex) + 1
    const skipped = []
    for (let n = first; n <= ex.sets; n++) skipped.push(this.skipped(state, n, now))
    const next = this.nextIndex(state.exerciseIndex)
    if (next == null) return step(this.complete(state, now), skipped)
    return step(this.enterSet(state, next, this.doneOf(next) + 1, now, false, false), skipped)
  }

  /** "Skip rest" / "Next set" (also in overtime), or end a timed work period early (the set still counts). */
  skip(state, now) {
    if (state.phase === REST) return step(this.afterRest(state, now))
    if (state.phase === WORK) {
      const logged = this.log(state, now)
      return step(this.afterSet(state, now), [logged])
    }
    return step(state)
  }

  /** "+30s" on the rest timer. */
  addRest(state, seconds) {
    return state.phase === REST && state.phaseEndsAt != null
      ? { ...state, phaseEndsAt: state.phaseEndsAt + seconds * 1000 }
      : state
  }

  adjustReps(state, delta) {
    return state.phase === READY ? { ...state, reps: Math.max(0, state.reps + delta) } : state
  }

  /** Weight steps of `delta` kg, never below zero, rounded to 0.25 kg to avoid float drift. */
  adjustWeight(state, delta) {
    return state.phase === READY
      ? { ...state, weight: Math.max(0, roundHalfEven((state.weight + delta) * 4) / 4) }
      : state
  }

  // --- transitions ---

  /** After a set is logged: rest (longer between exercises), or COMPLETE when nothing is left. */
  afterSet(s, at) {
    const ex = this.exercise(s)
    if (!ex) return this.complete(s, at)
    const lastSet = this.remaining(s.exerciseIndex) <= 0
    if (lastSet && this.nextIndex(s.exerciseIndex) == null) return this.complete(s, at)
    const rest = lastSet ? this.restBetweenExercisesS : ex.restSeconds
    if (rest <= 0) return this.afterRest(s, at)
    return { ...s, phase: REST, phaseStartedAt: at, phaseEndsAt: at + rest * 1000 }
  }

  /** Moves to the next set of this exercise, or the first unfinished set of the next exercise with sets left. */
  afterRest(s, at) {
    if (!this.exercise(s)) return this.complete(s, at)
    if (this.remaining(s.exerciseIndex) > 0) {
      return this.enterSet(s, s.exerciseIndex, this.doneOf(s.exerciseIndex) + 1, at, true, true)
    }
    const next = this.nextIndex(s.exerciseIndex)
    if (next == null) return this.complete(s, at)
    return this.enterSet(s, next, this.doneOf(next) + 1, at, true, false)
  }

  /** After a skipped set: straight to the next set of this exercise (ready), else the next exercise, else done. */
  moveOn(s, at) {
    if (this.remaining(s.exerciseIndex) > 0) {
      return this.enterSet(s, s.exerciseIndex, this.doneOf(s.exerciseIndex) + 1, at, false, true)
    }
    const next = this.nextIndex(s.exerciseIndex)
    if (next == null) return this.complete(s, at)
    return this.enterSet(s, next, this.doneOf(next) + 1, at, false, false)
  }

  /** Enters a set. Reps/weight start from the exercise's targets on a new exercise, and carry the user's edits within it. */
  enterSet(s, index, setNo, at, autoStartTimed, carry) {
    const ex = this.exercises[index]
    if (!ex) return this.complete(s, at)
    const duration = ex.durationSeconds
    const timed = duration != null && duration > 0
    const running = timed && autoStartTimed
    return {
      ...s,
      exerciseIndex: index,
      setNo,
      phase: running ? WORK : READY,
      phaseStartedAt: at,
      phaseEndsAt: running ? at + duration * 1000 : null,
      reps: carry ? s.reps : ex.reps,
      weight: carry ? s.weight : ex.weight,
    }
  }

  complete(s, at) {
    return { ...s, phase: COMPLETE, phaseStartedAt: at, phaseEndsAt: null }
  }

  /** Logs the current set and counts it, so the next step knows what is left. */
  log(s, at) {
    const ex = this.exercise(s)
    const timed = (ex.durationSeconds || 0) > 0
    this.doneCounts[ex.id] = (this.doneCounts[ex.id] || 0) + 1
    return { exerciseId: ex.id, setNo: s.setNo, reps: timed ? 0 : s.reps, weight: timed ? 0 : s.weight, doneAt: at, skipped: false }
  }

  /** Records set `setNo` of the current exercise as skipped and counts it as dealt with. */
  skipped(s, setNo, at) {
    const ex = this.exercise(s)
    this.doneCounts[ex.id] = (this.doneCounts[ex.id] || 0) + 1
    return { exerciseId: ex.id, setNo, reps: 0, weight: 0, doneAt: at, skipped: true }
  }
}

/** Training volume: sum of reps x weight over the sets actually done. */
export function volume(sets) {
  return sets.reduce((sum, s) => sum + (s.skipped ? 0 : s.reps * s.weight), 0)
}

export function isTimer(phase) {
  return phase === WORK || phase === REST
}
