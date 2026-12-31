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

1. Run `supabase/migrations/0009_watch.sql`, `0010_watch_ui.sql` and `0011_live_workout.sql` in the Supabase SQL editor
   (after 0001 to 0008). No new database webhook is needed for 0011.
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

## Live workout

A workout is shared by the phone and the watch. The running workout is the `active_workout` table (migration
0011, one row per workout, id = session id, soft-deleted when it ends). The phone syncs it like the other tables;
the watch reads and writes it through `watch_active_get`, `watch_active_put` and `watch_active_end`, and logs sets
as it goes (`workout_sets`, ids `session:exercise:set_no`).

- Every action (a set done, skipped, a rest added, reps or weight changed) sends the new state. Whichever device
  acted last wins; there is no lock.
- The watch checks for changes every 5 seconds while a workout is open, and when the Workouts screen opens: a
  workout started on the phone shows there as "In progress", and a workout ended on the phone closes on the watch.
- The phone picks up the watch's changes with its normal sync. The watch writes the session row too, which wakes
  the phone through the existing `workout_sessions` webhook.
- Offline, a workout carries on on each device and the watch resends its latest state when it can. A workout
  finished while the phone is out of reach is kept on the watch and saved the next time Commit opens.
- The watch's code is `watch/lib/live.js` (pure, tested) and `watch/utils/live.js`; the phone's is
  `WorkoutRepository` and the `active_workout` row in `SyncEngine`.

## Limits

- Both devices need the internet while they share a workout; the delay is a few seconds.
- No collections, no editing, no "choose next exercise" or "one more set" buttons on the watch yet (the engine has them).
