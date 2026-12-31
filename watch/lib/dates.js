// Local-calendar helpers, ported from web/lib/domain/dates.ts. A "day" is the epoch ms of its local
// midnight. Day arithmetic goes through Date so it stays correct across daylight-saving changes.

export const DAY_MS = 86_400_000

/** Local midnight of the day containing `ms`. */
export function startOfDay(ms) {
  const d = new Date(ms)
  d.setHours(0, 0, 0, 0)
  return d.getTime()
}

/** Local midnight `n` calendar days after `day`. */
export function addDays(day, n) {
  const d = new Date(day)
  d.setDate(d.getDate() + n)
  d.setHours(0, 0, 0, 0)
  return d.getTime()
}

/** Whole calendar days from `a` to `b` (both any time; compared by local date). */
export function daysBetween(a, b) {
  return Math.round((startOfDay(b) - startOfDay(a)) / DAY_MS)
}

/** Local epoch ms of year, month (1-12), day and an optional time. */
export function localDate(year, month, day, hour = 0, minute = 0) {
  return new Date(year, month - 1, day, hour, minute, 0, 0).getTime()
}

export function pad(n) {
  return n < 10 ? '0' + n : String(n)
}
