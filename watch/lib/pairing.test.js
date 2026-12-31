import test from 'node:test'
import assert from 'node:assert/strict'
import { parsePairing } from './pairing.js'

test('one item per line', () => {
  assert.deepEqual(parsePairing('https://x.supabase.co\nkey123\ncode456'), {
    url: 'https://x.supabase.co',
    key: 'key123',
    token: 'code456',
  })
})

test('older codes joined with pipes still work', () => {
  assert.deepEqual(parsePairing('https://x.supabase.co/|key123|code456'), {
    url: 'https://x.supabase.co',
    key: 'key123',
    token: 'code456',
  })
})

test('stray spaces and wrapped lines are ignored', () => {
  assert.equal(parsePairing('  https://x.supabase.co \r\n key123 \n\n code456  \n').token, 'code456')
})

test('anything but three items is not a code', () => {
  assert.equal(parsePairing(''), null)
  assert.equal(parsePairing(null), null)
  assert.equal(parsePairing('https://x.supabase.co\nkey123'), null)
  assert.equal(parsePairing('a\nb\nc\nd'), null)
})
