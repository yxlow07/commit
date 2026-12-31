// The live workout shared with the phone. Pure code: mapping between what the server stores and what the
// watch's engine uses, and the one rule for deciding which copy wins.
//
// The saved workout on the watch ("wk") looks like
//   { routineId, sessionId, startedAt, st, logged, rev, dirty, v }
// where `st` is the engine state, `logged` the sets so far, `rev` the server's stamp (`updated_at`) of the copy
// the watch last sent or received, `dirty` true while the watch has a change the server hasn't got yet,
// and `v` a counter that goes up with every local change (so a slow upload can tell it is out of date).

/** Sets the way the server stores them. */
export function toServerSets(logged) {
  return (logged || []).map((l) => ({
    exercise_id: l.exerciseId, set_no: l.setNo, reps: l.reps, weight: l.weight, done_at: l.doneAt, skipped: !!l.skipped,
  }))
}

const num = (x) => (x == null ? null : Number(x))

/** The reply of watch_active_get as a saved-workout shape, or null when nothing is running. */
export function fromServer(reply) {
  if (!reply || !reply.state) return null
  const s = reply.state
  return {
    routineId: s.routine_id,
    sessionId: s.session_id,
    startedAt: reply.started_at == null ? num(s.phase_started_at) : num(reply.started_at),
    st: {
      sessionId: s.session_id, routineId: s.routine_id, exerciseIndex: num(s.exercise_index), setNo: num(s.set_no),
      phase: s.phase, phaseStartedAt: num(s.phase_started_at), phaseEndsAt: num(s.phase_ends_at),
      reps: num(s.reps), weight: num(s.weight),
    },
    logged: (reply.sets || []).map((x) => ({
      exerciseId: x.exercise_id, setNo: num(x.set_no), reps: num(x.reps), weight: num(x.weight), doneAt: num(x.done_at),
      skipped: x.skipped === 1 || x.skipped === true,
    })),
    rev: num(s.updated_at),
    dirty: false,
    v: 0,
  }
}

/**
 * What to do, given the watch's saved workout `local` (or null) and the server's `remote` (fromServer, or null
 * for "nothing running"):
 *   none   already agree
 *   adopt  the server's copy is newer: take it
 *   push   the watch has a change the server hasn't: send it (the latest action wins)
 *   drop   it ended somewhere else: forget the saved one
 */
export function reconcile(local, remote) {
  if (!remote) {
    if (!local) return 'none'
    return local.rev > 0 && !local.dirty ? 'drop' : 'push'
  }
  if (!local) return 'adopt'
  if (local.dirty) return 'push'
  if (local.sessionId !== remote.sessionId) return 'adopt'
  return remote.rev > local.rev ? 'adopt' : 'none'
}
