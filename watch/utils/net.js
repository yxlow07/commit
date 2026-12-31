// Talking to the phone's side service. Every reply is { result } or { error, message } (see app-side).
import { load, save } from './store.js'

const TIMEOUT = 20000

/** Plain-language line for an error code from the side service, or null when all is well. */
export function statusText(error, message) {
  if (!error) return null
  if (error === 'NOT_LINKED') return 'Not linked. Open the Zepp app, Commit settings.'
  if (error === 'INVALID') return 'Unlinked. Make a new code in Commit.'
  if (error === 'NETWORK') return 'No connection. Showing saved.'
  return message || 'Something went wrong.'
}

/** One request to the side service; never rejects. Resolves { result } or { error, message }. */
export function ask(page, method, params) {
  return page
    .request({ method, params: params || {} }, { timeout: TIMEOUT })
    .then((reply) => (reply && (reply.error || reply.result !== undefined) ? reply : { error: 'SERVER', message: 'Empty reply' }))
    .catch(() => ({ error: 'NETWORK', message: 'No connection' }))
}

/** Fetches fresh data and caches it; on any error falls back to the cached copy. */
export function fetchCached(page, method, cacheKey) {
  return ask(page, method).then((reply) => {
    if (reply.error) return { data: load(cacheKey, null), error: reply.error, message: reply.message }
    save(cacheKey, reply.result)
    return { data: reply.result }
  })
}

/** Sends finished workouts that are waiting on the watch; resolves how many are still waiting. */
export function flushPending(page) {
  const waiting = load('pending', [])
  if (waiting.length === 0) return Promise.resolve(0)
  let chain = Promise.resolve()
  waiting.forEach((session) => {
    chain = chain.then(() =>
      ask(page, 'SAVE_SESSION', session).then((reply) => {
        // Saved (true) or nothing to save (false): either way it is done. Errors keep it for next time.
        if (!reply.error) save('pending', load('pending', []).filter((s) => s.sessionId !== session.sessionId))
      }),
    )
  })
  return chain.then(() => load('pending', []).length)
}
