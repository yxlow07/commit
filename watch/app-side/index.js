// Side service: runs inside the Zepp phone app and is the watch's only way to the internet. It turns
// the watch's small requests into calls to the Supabase functions of migration 0009, using the pairing
// code saved by the settings page. Errors go back inside the reply ({ error }) so the watch can tell
// "not linked" from "no connection" without guessing what a rejected promise looks like.

import { BaseSideService, settingsLib } from '@zeppos/zml/base-side'
import { parsePairing } from '../lib/pairing.js'

function readPairing() {
  return parsePairing(settingsLib.getItem('pairing'))
}

class WatchError extends Error {
  constructor(code, message) {
    super(message || code)
    this.code = code
  }
}

async function rpc(name, args) {
  const cfg = readPairing()
  if (!cfg) throw new WatchError('NOT_LINKED', 'Not linked yet')
  let response
  try {
    response = await fetch({
      url: cfg.url + '/rest/v1/rpc/' + name,
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        apikey: cfg.key,
        Authorization: 'Bearer ' + cfg.key,
      },
      body: JSON.stringify(Object.assign({ p_token: cfg.token }, args || {})),
    })
  } catch (e) {
    throw new WatchError('NETWORK', 'No connection')
  }
  let body = response.body
  if (typeof body === 'string') {
    try {
      body = JSON.parse(body)
    } catch (e) {
      throw new WatchError('SERVER', 'Unexpected reply')
    }
  }
  // PostgREST errors are { code, message, ... }; our functions return arrays or booleans.
  if (body && typeof body === 'object' && !Array.isArray(body) && body.message) {
    if (/invalid watch code/i.test(body.message)) throw new WatchError('INVALID', 'The watch code was unlinked')
    throw new WatchError('SERVER', body.message)
  }
  return body
}

const HANDLERS = {
  TODOS: () => rpc('watch_todos'),
  LISTS: () => rpc('watch_lists'),
  ROUTINES: () => rpc('watch_routines'),
  // The workout shared with the phone (migration 0011).
  ACTIVE_GET: () => rpc('watch_active_get'),
  ACTIVE_PUT: (p) => rpc('watch_active_put', { p_state: p.state, p_sets: p.sets, p_started_at: p.startedAt }),
  ACTIVE_END: (p) => rpc('watch_active_end', { p_session_id: p.sessionId, p_ended_at: p.endedAt }),
  TICK_TODO: (p) => rpc('watch_tick_todo', { p_todo_id: p.id, p_done: p.done }),
  TICK_ITEM: (p) => rpc('watch_tick_item', { p_item_id: p.id, p_done: p.done }),
  SAVE_SESSION: (p) =>
    rpc('watch_save_session', {
      p_session_id: p.sessionId,
      p_routine_id: p.routineId,
      p_started_at: p.startedAt,
      p_ended_at: p.endedAt,
      p_sets: p.sets,
    }),
}

AppSideService(
  BaseSideService({
    onInit() {},
    onRequest(req, res) {
      const handler = HANDLERS[req.method]
      if (!handler) {
        res(null, { error: 'SERVER', message: 'Unknown request' })
        return
      }
      handler(req.params || {})
        .then((result) => res(null, { result }))
        .catch((e) => res(null, { error: e.code || 'SERVER', message: e.message }))
    },
    onRun() {},
    onDestroy() {},
  }),
)
