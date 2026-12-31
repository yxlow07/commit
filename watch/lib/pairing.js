// The pairing code from Commit on the phone: the Supabase URL, the anon key and the watch code, one per
// line. Older codes joined them with "|"; both work, and stray spaces are ignored.

/** The three items of a pairing code, or null when it isn't exactly three. */
export function parsePairing(raw) {
  const parts = String(raw || '').split(/[\s|]+/).filter(Boolean)
  if (parts.length !== 3) return null
  return { url: parts[0].replace(/\/+$/, ''), key: parts[1], token: parts[2] }
}
