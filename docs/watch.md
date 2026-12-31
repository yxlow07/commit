# Commit on the watch (Amazfit Bip 6, Zepp OS)

A small Zepp OS app in `watch/`: today's agenda, lists and workouts. Tick todos and list items, run a
routine set by set with rest timers and vibration, and the finished workout lands in History.

## How it connects

The watch can't sign in with Google, and the Commit app can't be reached directly. So:

1. The phone app makes a **watch code** (Settings, Watch, Link watch). Supabase keeps only its hash.
2. You paste it into the watch app's settings in the **Zepp** phone app.
3. The Zepp app's side service (`watch/app-side`) calls Supabase functions with that code
   (`supabase/migrations/0009_watch.sql`). Each function only reaches the code owner's rows.
4. The Commit phone app picks the changes up through the normal sync (the database webhooks already ping it).

Unlinking in Commit (Settings, Watch, Unlink watch) deletes the code, and the watch stops at once.
A new code replaces the old one. Nothing about the watch is stored on the phone except the code's hash on the server.

## Set up

1. Run `supabase/migrations/0009_watch.sql` and `0010_watch_ui.sql` in the Supabase SQL editor (after 0001 to 0008).
2. Install Commit on the phone, open Settings, Watch, **Link watch**, then **Copy code**.
3. Build and install the watch app (below), open **Zepp** on the phone, find **Commit** under the watch's
   apps, open its settings and paste the code.
4. Open Commit on the watch.

## Build and install on your own watch

```
cd watch
npm install
npx zeus preview -t "Amazfit Bip 6"      # shows a QR code (-t skips the device menu)
```

In the Zepp app: Profile, your watch, Developer Mode (tap the Zepp icon on the About screen 7 times to
reveal it), then scan the QR code. `npx zeus build` makes a `.zab` package in `watch/dist` without installing.

## Tests

`npm test` in `watch/` runs the date, recurrence and workout-engine tests. They repeat the cases of the web
app (`domain.test.ts`) and the phone (`WorkoutEngineTest.kt`), so all three agree.

## Limits (first version)

- A workout started on the watch is separate from one started on the phone. Don't run both at once.
- A finished workout is kept on the watch if the phone is out of reach, and sent the next time Commit opens.
- No collections, no editing, no "choose next exercise" or "one more set" buttons yet (the engine has them).
