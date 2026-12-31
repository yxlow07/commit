// What the Lists screens show. The server sends each list's open entries first, then the most recently
// ticked ones (done_at set); this keeps that order after the watch changes an entry locally.

const MAX_DONE = 20

const oneLine = (text) => (text ? String(text).replace(/\s+/g, ' ').trim() : '')

function byOrder(a, b) {
  if (a.sort_order !== b.sort_order) return (a.sort_order || 0) - (b.sort_order || 0)
  return String(a.title).localeCompare(String(b.title))
}

/** Rows for one list: open entries in the phone's order, then done ones, newest first. */
export function listEntries(list) {
  const items = (list && list.items) || []
  const open = items.filter((i) => i.done_at == null).sort(byOrder)
  const done = items
    .filter((i) => i.done_at != null)
    .sort((a, b) => b.done_at - a.done_at)
    .slice(0, MAX_DONE)
  return open
    .map((i) => ({ kind: 'item', id: i.id, name: i.title, sub: oneLine(i.description), done: false }))
    .concat(done.map((i) => ({ kind: 'item', id: i.id, name: i.title, sub: oneLine(i.description), done: true })))
}

/** The line under a list's name on the Lists screen. */
export function listSummary(list) {
  const items = (list && list.items) || []
  if (items.length === 0) return 'Empty'
  const left = items.filter((i) => i.done_at == null).length
  const done = items.length - left
  if (left === 0) return 'All done'
  return done === 0 ? left + ' left' : left + ' left · ' + done + ' done'
}

/** Marks an entry done or open in the cached lists, as the server just did. Returns true if it was found. */
export function setItemDone(lists, listId, itemId, done, now) {
  const list = (lists || []).find((l) => l.id === listId)
  const item = list && list.items.find((i) => i.id === itemId)
  if (!item) return false
  item.done_at = done ? now : null
  return true
}
