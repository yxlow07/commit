// The live workout shared with the phone, from the watch's side: asks the phone's side service (which asks
// Supabase), and keeps the saved workout ("wk", see lib/live.js) in line with the server. Nothing here throws:
// when the phone is out of reach the workout just carries on locally and is sent at the next chance.
import { ask } from './net.js'
import { load, save, remove } from './store.js'
import { fromServer, reconcile, toServerSets } from '../lib/live.js'

/**
 * Sends the saved workout `wk` to the server. Resolves true when the server has it. If nothing changed on the
 * watch while the upload was on its way, the saved copy is marked as in step with the server.
 */
export function pushActive(page, wk) {
  if (!wk) return Promise.resolve(false)
  return ask(page, 'ACTIVE_PUT', { state: wk.st, sets: toServerSets(wk.logged), startedAt: wk.startedAt }).then((reply) => {
    if (reply.error) return false
    const cur = load('wk', null)
    if (cur && cur.sessionId === wk.sessionId) {
      save('wk', Object.assign({}, cur, { rev: Number(reply.result), dirty: cur.v === wk.v ? false : cur.dirty }))
    }
    return true
  })
}

/** Tells the server the workout is over (or discarded if no set was done). Resolves true if it did. */
export function endActive(page, sessionId, endedAt) {
  return ask(page, 'ACTIVE_END', { sessionId, endedAt }).then((reply) => !reply.error)
}

/**
 * Compares the saved workout with the server's and acts: takes the phone's newer copy, forgets a workout that ended
 * elsewhere, or sends the watch's own change. Resolves { action, offline }; `action` is 'adopt', 'drop' or 'none'
 * ('push' is carried out here and reported as 'none').
 */
export function syncActive(page) {
  return ask(page, 'ACTIVE_GET').then((reply) => {
    if (reply.error) return { action: 'none', offline: true }
    const remote = fromServer(reply.result)
    const local = load('wk', null)
    const action = reconcile(local, remote)
    if (action === 'adopt') {
      save('wk', remote)
      return { action, offline: false }
    }
    if (action === 'drop') {
      remove('wk')
      return { action, offline: false }
    }
    if (action === 'push') return pushActive(page, local).then(() => ({ action: 'none', offline: false }))
    return { action: 'none', offline: false }
  })
}
