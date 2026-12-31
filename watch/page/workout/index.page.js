// A workout on the watch: Get ready, then set by set with rest timers, then saved to History.
// The engine (lib/workoutEngine.js) is the phone's state machine; this page only draws it and
// forwards taps. State is saved after every step, so leaving the screen or a restart resumes it.
import * as hmUI from '@zos/ui'
import { safePage } from '../../utils/safe.js'
import { back } from '@zos/router'
import { setWakeUpRelaunch } from '@zos/display'
import { setScrollMode, SCROLL_MODE_SWIPER_HORIZONTAL } from '@zos/page'
import { C, W, H, BTN_H, label, button, setText, destroy, toast, fit } from '../../utils/ui.js'
import { buzz } from '../../utils/buzz.js'
import { flushPending } from '../../utils/net.js'
import { pushActive, endActive, syncActive } from '../../utils/live.js'
import { load, save, remove } from '../../utils/store.js'
import {
  ADD_REST_SECONDS, COMPLETE, PREPARE, READY, REST, WEIGHT_STEP_KG, WORK, WorkoutEngine, volume,
} from '../../lib/workoutEngine.js'

const X = 40
const FULL = W - 2 * X // 310
const PAGES = 3 // swipe left and right: 0 the set, 1 adjust or plan, 2 skip and end
const GAP = 14
const POLL_MS = 5000 // how often the watch checks whether the phone changed the workout
const BAR = 58 // the system bar (app name, clock) along the top of every page
const FOOT = 34 // the page dots along the bottom
const MID = Math.round((H - BTN_H) / 2) // a lone button in the middle of its page
const lineH = (n, size) => n * Math.round(size * 1.45) + 6 // generous: a box shorter than its text clips the first and last lines

const two = (n) => (n < 10 ? '0' + n : String(n))
const clock = (ms) => {
  const s = Math.max(0, Math.floor(ms / 1000))
  return Math.floor(s / 60) + ':' + two(s % 60)
}
const kg = (w) => String(Math.round(w * 100) / 100)
const isTimed = (ex) => ex && ex.durationSeconds != null && ex.durationSeconds > 0

/** Turns on swipe paging. Returns false if the watch refuses, and the pages are then stacked vertically instead. */
function enablePaging() {
  try {
    return setScrollMode({ mode: SCROLL_MODE_SWIPER_HORIZONTAL, options: { width: W, count: PAGES } }) !== false
  } catch (e) {
    return false
  }
}

function addIndicator() {
  try {
    hmUI.createWidget(hmUI.widget.PAGE_INDICATOR, {
      x: 0, y: H - 30, w: W, h: 14, align_h: hmUI.align.CENTER_H, h_space: 10,
      use_color: true, select_color: C.ink, unselect_color: 0x55555c, element_height: 10, element_radius: 5,
    })
  } catch (e) {
    // The dots are a nicety.
  }
}

/**
 * The screen is left to sleep as usual. What this changes is what happens when it wakes: a flip of the wrist,
 * a tap on the screen or a press of a button reopens the app on this page instead of the watch face, and the
 * saved state brings the clock back. `reopenOnWake(false)` puts the normal behaviour back.
 */
function reopenOnWake(on) {
  try {
    setWakeUpRelaunch({ relaunch: on })
  } catch (e) {
    // Not supported on this firmware: the workout is saved, so opening the app again resumes it.
  }
}

function toExercises(routine) {
  return routine.exercises
    .slice()
    .sort((a, b) => a.sort_order - b.sort_order)
    .map((e) => ({
      id: e.id, name: e.name, sets: e.sets, reps: e.reps, weight: e.weight,
      restSeconds: e.rest_seconds, durationSeconds: e.duration_seconds, sortOrder: e.sort_order,
    }))
}

/** How many sets of each exercise were dealt with (logged or skipped), for a resumed session. */
function countsOf(logged) {
  const counts = {}
  logged.forEach((l) => {
    counts[l.exerciseId] = (counts[l.exerciseId] || 0) + 1
  })
  return counts
}

Page(
  safePage('workout', {
    state: {
      routine: null, engine: null, exercises: [], session: null, // { id, startedAt }
      st: null, logged: [], ws: [], live: {}, dead: false, endArmed: false, alerted: '', result: '', paged: true,
      lastPoll: 0, polling: false, pushTimer: null, finishing: false,
    },

    build() {
      const nav = load('nav', {}) || {}
      const routine = (load('routines', []) || []).find((r) => r.id === nav.routineId)
      if (!routine || routine.exercises.length === 0) {
        toast('Routine not found')
        back()
        return
      }
      reopenOnWake(true) // waking the watch mid-workout comes straight back to this page
      this.state.routine = routine
      this.state.exercises = toExercises(routine)
      this.state.paged = enablePaging()
      if (this.state.paged) addIndicator()

      const saved = load('wk', null)
      const now = Date.now()
      if (saved && saved.routineId === routine.id && saved.st && saved.st.phase !== COMPLETE) {
        this.state.logged = saved.logged || []
        this.state.session = { id: saved.sessionId, startedAt: saved.startedAt }
        this.state.engine = this.makeEngine(countsOf(this.state.logged))
        this.state.st = saved.st
      } else {
        const id = 'w-' + now.toString(36) + Math.random().toString(36).slice(2, 8)
        this.state.session = { id, startedAt: now }
        this.state.engine = this.makeEngine({})
        this.state.st = this.state.engine.prepare(id, routine.id, now)
        // Confirmed on the preview page: no second "Get ready" step, the first set starts now.
        if (nav.confirmed) {
          save('nav', { routineId: routine.id })
          this.state.session.startedAt = now
          this.state.st = this.state.engine.begin(this.state.st, now)
        }
        this.persist()
      }
      this.render()
      this.tick()
    },

    onDestroy() {
      this.state.dead = true
      if (this.state.pushTimer) clearTimeout(this.state.pushTimer)
      reopenOnWake(false)
    },

    makeEngine(done) {
      return new WorkoutEngine(this.state.exercises, this.state.routine.rest_between_exercises_s, done)
    },

    /** Saves the workout (marked as not yet on the server) and sends it a moment later. */
    persist() {
      const { st, logged, session, routine } = this.state
      const prev = load('wk', null)
      const same = prev && prev.sessionId === session.id
      save('wk', {
        routineId: routine.id, sessionId: session.id, startedAt: session.startedAt, st, logged,
        rev: same ? prev.rev : 0, dirty: true, v: (same ? prev.v || 0 : 0) + 1,
      })
      this.pushSoon()
    },

    pushSoon() {
      if (this.state.pushTimer) clearTimeout(this.state.pushTimer)
      this.state.pushTimer = setTimeout(() => {
        this.state.pushTimer = null
        if (!this.state.dead && !this.state.finishing) pushActive(this, load('wk', null))
      }, 500)
    },

    /** Another device (or an earlier visit) moved the workout on: take the saved copy and redraw. */
    adoptSaved() {
      const wk = load('wk', null)
      const routine = wk && (load('routines', []) || []).find((r) => r.id === wk.routineId)
      if (!wk || !routine || !routine.exercises || routine.exercises.length === 0) {
        back()
        return
      }
      const s = this.state
      s.routine = routine
      s.exercises = toExercises(routine)
      s.logged = wk.logged || []
      s.session = { id: wk.sessionId, startedAt: wk.startedAt }
      s.engine = this.makeEngine(countsOf(s.logged))
      s.st = wk.st
      s.endArmed = false
      this.render()
    },

    /** Every few seconds: send what the watch has not sent, or take what the phone changed. */
    pollRemote() {
      const s = this.state
      s.polling = true
      s.lastPoll = Date.now()
      syncActive(this).then((r) => {
        s.polling = false
        if (s.dead || s.finishing) return
        if (r.action === 'drop') {
          toast('Workout ended on your phone')
          back()
        } else if (r.action === 'adopt') {
          const wk = load('wk', null)
          if (wk && wk.st.phase === COMPLETE) {
            remove('wk')
            toast('Workout finished on your phone')
            back()
          } else {
            this.adoptSaved()
          }
        }
      })
    },

    /** Applies an engine step: new state, any sets it logged, buzz if a timed set ended on its own. */
    apply(step, opts) {
      this.state.st = step.state
      step.logged.forEach((l) => this.state.logged.push(l))
      if (opts && opts.buzz && step.logged.length > 0) buzz()
      this.state.endArmed = false
      if (step.state.phase === COMPLETE) this.finish()
      else {
        this.persist()
        this.render()
      }
    },

    // ---------------------------------------------------------------- the clock

    tick() {
      if (this.state.dead) return
      const { engine, st } = this.state
      if (st && st.phase !== COMPLETE) {
        const now = Date.now()
        if (!this.state.polling && now - this.state.lastPoll >= POLL_MS) this.pollRemote()
        const r = engine.resolve(st, now) // replays timers that ended while the screen was off
        if (r.logged.length > 0) {
          this.apply(r, { buzz: true })
        } else {
          this.updateLive(now)
        }
      }
      setTimeout(() => this.tick(), 1000)
    },

    updateLive(now) {
      const { st, live } = this.state
      if (st.phase === READY) {
        const ex = this.state.engine.exercise(st)
        if (!isTimed(ex)) setText(live.big, clock(now - st.phaseStartedAt))
      } else if (st.phase === WORK) {
        setText(live.big, clock(st.phaseEndsAt - now))
      } else if (st.phase === REST) {
        const left = st.phaseEndsAt - now
        setText(live.big, left >= 0 ? clock(left) : '+' + clock(-left))
        const key = 'rest:' + st.phaseEndsAt
        if (left < 0 && this.state.alerted !== key) {
          this.state.alerted = key
          buzz()
        }
      }
    },

    setLine(ex) {
      return 'Set ' + this.state.st.setNo + ' of ' + ex.sets
    },

    // ---------------------------------------------------------------- screens

    render() {
      const s = this.state
      destroy(s.ws)
      s.live = {}
      const phase = s.st.phase
      if (phase === PREPARE) this.drawPrepare()
      else if (phase === READY) this.drawReady()
      else if (phase === WORK) this.drawWork()
      else if (phase === REST) this.drawRest()
    },

    add(widget) {
      this.state.ws.push(widget)
      return widget
    },

    /** Moves a widget's position onto page `page`: a screen to the right, or (no paging) a screen down. */
    at(page, o) {
      return this.state.paged ? Object.assign({}, o, { x: o.x + page * W }) : Object.assign({}, o, { y: o.y + page * H })
    },

    text(page, o) {
      return this.add(label(this.at(page, o)))
    },

    btn(page, o) {
      return this.add(button(this.at(page, Object.assign({ x: X, w: FULL }, o))))
    },

    /** Page 1 text: every exercise with its plan, the current one marked. */
    planText() {
      const { exercises, st } = this.state
      const lines = exercises.slice(0, 7).map((e, i) => {
        const plan = isTimed(e) ? e.sets + ' x ' + e.durationSeconds + ' s' : e.sets + ' x ' + e.reps
        return (st.phase !== PREPARE && i === st.exerciseIndex ? '> ' : '   ') + fit(e.name, 22, FULL - 120) + '   ' + plan
      })
      if (exercises.length > 7) lines.push('   +' + (exercises.length - 7) + ' more')
      return lines.join('\n')
    },

    /**
     * Lays a page's blocks out one under the other, centred as a group between the system bar and the page
     * dots. parts: [{ h, gap, draw(y) }]; `gap` is the space after the block.
     */
    stack(parts) {
      const total = parts.reduce((sum, p, i) => sum + p.h + (i < parts.length - 1 ? p.gap || 0 : 0), 0)
      let y = Math.max(BAR, Math.round(BAR + (H - BAR - FOOT - total) / 2))
      parts.forEach((p) => {
        p.draw(y)
        y += p.h + (p.gap || 0)
      })
    },

    /** The plan page (1): a heading and every exercise. `extra` is one more block under it (e.g. +30 s). */
    drawPlan(title, extra) {
      const text = this.planText()
      const h = lineH(text.split('\n').length, 22)
      const parts = [
        { h: 30, gap: 10, draw: (y) => this.text(1, { x: X, y, w: FULL, h: 30, text: title, size: 24, color: C.muted }) },
        { h, gap: extra ? 26 : 0, draw: (y) => this.text(1, { x: X, y, w: FULL, h, text, size: 22, lines: 8 }) },
      ]
      if (extra) parts.push(extra)
      this.stack(parts)
    },

    /** The first page of a set or rest: heading lines, the big timer, and the main button, as one centred group. */
    mainPage(top, ...rest) {
      this.stack(top.concat(rest))
    },

    drawPrepare() {
      const { routine, exercises } = this.state
      const first = exercises.length > 1 ? 'First up ' + exercises[0].name : exercises.length + ' exercise'
      this.stack([
        { h: 100, gap: 4, draw: (y) => this.text(0, { x: X, y, w: FULL, h: 100, text: 'Get ready', size: 64 }) },
        { h: 38, gap: 2, draw: (y) => this.text(0, { x: X, y, w: FULL, h: 38, text: fit(routine.name, 30, FULL), size: 30 }) },
        { h: 30, gap: 30, draw: (y) => this.text(0, { x: X, y, w: FULL, h: 30, text: fit(first, 22, FULL), size: 22, color: C.muted }) },
        { h: BTN_H, draw: (y) => this.btn(0, { y, text: 'Start workout', kind: 'primary', onClick: () => this.begin() }) },
      ])
      this.drawPlan('Exercises')
      this.btn(2, { y: MID, text: 'Cancel workout', kind: 'danger', onClick: () => this.cancel() })
    },

    /** Name and "Set 2 of 4": the two lines above the big timer. */
    setHeading(ex) {
      return [
        { h: 38, gap: 2, draw: (y) => this.text(0, { x: X, y, w: FULL, h: 38, text: fit(ex.name, 28, FULL), size: 28 }) },
        { h: 28, gap: 12, draw: (y) => this.text(0, { x: X, y, w: FULL, h: 28, text: this.setLine(ex), size: 20, color: C.muted }) },
      ]
    },

    bigTimer(text, color, onWidget) {
      return {
        h: 140,
        gap: 14,
        draw: (y) => {
          const w = this.text(0, { x: X, y, w: FULL, h: 140, text, size: 96, align: 'center', color: color || C.ink })
          if (onWidget) onWidget(w)
        },
      }
    },

    mainButton(text, onClick) {
      return { h: BTN_H, draw: (y) => this.btn(0, { y, text, kind: 'primary', onClick }) }
    },

    drawReady() {
      const { engine, st } = this.state
      const ex = engine.exercise(st)
      const live = this.state.live
      if (isTimed(ex)) {
        this.mainPage(this.setHeading(ex), this.bigTimer(ex.durationSeconds + ' s'), this.mainButton('Start', () => this.act('primary')))
        this.drawPlan('Plan')
      } else {
        this.mainPage(
          this.setHeading(ex),
          this.bigTimer(clock(Date.now() - st.phaseStartedAt), null, (w) => (live.big = w)),
          this.mainButton('Done set', () => this.act('primary')),
        )
        // Page 1: reps and weight, centred together.
        this.stack([
          { h: 28, gap: 6, draw: (y) => this.text(1, { x: X, y, w: FULL, h: 28, text: 'Reps', size: 22, color: C.muted }) },
          { h: BTN_H, gap: 28, draw: (y) => this.stepper(y, () => st.reps + ' reps', -1, 1, 'reps', live) },
          { h: 28, gap: 6, draw: (y) => this.text(1, { x: X, y, w: FULL, h: 28, text: 'Weight', size: 22, color: C.muted }) },
          { h: BTN_H, draw: (y) => this.stepper(y, () => kg(st.weight) + ' kg', -WEIGHT_STEP_KG, WEIGHT_STEP_KG, 'weight', live) },
        ])
      }
      // Page 2: the three buttons, centred as a group.
      this.stack([
        { h: BTN_H, gap: GAP, draw: (y) => this.btn(2, { y, text: 'Skip set', onClick: () => this.act('skipSet') }) },
        { h: BTN_H, gap: GAP, draw: (y) => this.btn(2, { y, text: 'End exercise', onClick: () => this.act('endExercise') }) },
        { h: BTN_H, draw: (y) => this.endButton(2, y) },
      ])
    },

    /** A "-  value  +" row (page 1) that edits the reps or weight of the set being prepared. */
    stepper(y, text, minus, plus, field, live) {
      const value = this.text(1, { x: X + BTN_H + 6, y, w: FULL - 2 * (BTN_H + 6), h: BTN_H, text: text(), size: 34, align: 'center' })
      live[field] = value
      const change = (delta) => {
        const { engine } = this.state
        this.state.st = field === 'reps' ? engine.adjustReps(this.state.st, delta) : engine.adjustWeight(this.state.st, delta)
        setText(value, field === 'reps' ? this.state.st.reps + ' reps' : kg(this.state.st.weight) + ' kg')
        this.persist()
      }
      this.btn(1, { x: X, y, w: BTN_H, text: '-', size: 36, onClick: () => change(minus) })
      this.btn(1, { x: X + FULL - BTN_H, y, w: BTN_H, text: '+', size: 36, onClick: () => change(plus) })
    },

    drawWork() {
      const { engine, st } = this.state
      const ex = engine.exercise(st)
      this.mainPage(
        this.setHeading(ex),
        this.bigTimer(clock(st.phaseEndsAt - Date.now()), null, (w) => (this.state.live.big = w)),
        this.mainButton('Finish early', () => this.act('skip')),
      )
      this.drawPlan('Plan')
      this.endButton(2, MID)
    },

    drawRest() {
      const { engine, st } = this.state
      const ex = engine.exercise(st)
      const lastSet = engine.remaining(st.exerciseIndex) <= 0
      const left = st.phaseEndsAt - Date.now()
      this.mainPage(
        [{ h: 34, gap: 4, draw: (y) => this.text(0, { x: X, y, w: FULL, h: 34, text: lastSet ? 'Rest before next exercise' : 'Rest', size: 24, color: C.muted }) }],
        {
          h: 140,
          gap: 10,
          draw: (y) => {
            this.state.live.big = this.text(0, {
              x: X, y, w: FULL, h: 140, size: 96, align: 'center', text: left >= 0 ? clock(left) : '+' + clock(-left), color: left >= 0 ? C.ink : C.danger,
            })
          },
        },
        { h: 30, gap: 24, draw: (y) => this.text(0, { x: X, y, w: FULL, h: 30, text: fit('Up next: ' + this.upNext(ex), 22, FULL), size: 22, color: C.muted }) },
        {
          // "+30 s" beside the main button, so both are on the first page.
          h: BTN_H,
          draw: (y) => {
            this.btn(0, { x: X, y, w: 96, text: '+' + ADD_REST_SECONDS + ' s', onClick: () => this.addRest() })
            this.btn(0, { x: X + 110, y, w: FULL - 110, text: lastSet ? 'Next exercise' : 'Next set', kind: 'primary', size: lastSet ? 24 : BTN_TEXT, onClick: () => this.act('skip') })
          },
        },
      )
      this.drawPlan('Plan')
      this.endButton(2, MID)
    },

    upNext(ex) {
      const { engine, st } = this.state
      if (engine.remaining(st.exerciseIndex) > 0) return ex.name + ', set ' + (engine.doneOf(st.exerciseIndex) + 1)
      const next = engine.nextIndex(st.exerciseIndex)
      return next == null ? 'Done' : this.state.exercises[next].name
    },

    /** "End workout" asks twice, so a stray tap doesn't throw away a session. */
    endButton(page, y) {
      const armed = this.state.endArmed
      const b = this.btn(page, {
        y,
        text: armed ? 'Tap again to end' : 'End workout',
        onClick: () => {
          if (this.state.endArmed) this.finish()
          else {
            this.state.endArmed = true
            setText(b, 'Tap again to end')
            setTimeout(() => {
              if (this.state.dead || !this.state.endArmed) return
              this.state.endArmed = false
              setText(b, 'End workout')
            }, 3000)
          }
        },
      })
    },

    // ---------------------------------------------------------------- actions

    begin() {
      const now = Date.now()
      this.state.session.startedAt = now // setup time doesn't count towards the workout
      this.state.st = this.state.engine.begin(this.state.st, now)
      this.persist()
      this.render()
    },

    cancel() {
      const wk = load('wk', null)
      if (wk && wk.rev > 0) endActive(this, wk.sessionId, Date.now()) // it had reached the server: end it there too
      remove('wk')
      back()
    },

    act(name) {
      const { engine, st } = this.state
      this.apply(engine[name](st, Date.now()))
    },

    addRest() {
      this.state.st = this.state.engine.addRest(this.state.st, ADD_REST_SECONDS)
      this.persist()
      this.render()
    },

    /** Ends the workout (all done, or "End workout"): queue it for History and show the summary. */
    finish() {
      const s = this.state
      const now = Date.now()
      remove('wk')
      reopenOnWake(false) // finished: waking the watch shows the watch face again
      s.finishing = true // no more polling or sending of the running workout
      if (s.pushTimer) clearTimeout(s.pushTimer)
      destroy(s.ws)
      s.live = {}
      s.st = Object.assign({}, s.st, { phase: COMPLETE, phaseStartedAt: now })
      const sets = s.logged.map((l) => ({
        exercise_id: l.exerciseId, set_no: l.setNo, reps: l.reps, weight: l.weight, done_at: l.doneAt, skipped: l.skipped,
      }))
      const done = s.logged.filter((l) => !l.skipped)
      if (sets.length === 0) {
        endActive(this, s.session.id, now) // discards it on the phone too
        back() // nothing was done: nothing to save
        return
      }

      const minutes = Math.max(1, Math.round((now - s.session.startedAt) / 60000))
      const vol = Math.round(volume(done))
      let status = null
      this.stack([
        { h: 80, gap: 8, draw: (y) => this.text(0, { x: X, y, w: FULL, h: 80, text: 'Done', size: 64 }) },
        {
          h: 60, gap: 6,
          draw: (y) => this.text(0, {
            x: X, y, w: FULL, h: 60, lines: 2, size: 24, color: C.muted,
            text: done.length + (done.length === 1 ? ' set' : ' sets') + ' · ' + minutes + ' min' + (vol > 0 ? ' · ' + vol + ' kg' : ''),
          }),
        },
        { h: 30, gap: 28, draw: (y) => (status = this.text(0, { x: X, y, w: FULL, h: 30, text: 'Saving to History', size: 22, color: C.muted })) },
        { h: BTN_H, draw: (y) => this.btn(0, { y, text: 'Close', kind: 'primary', onClick: () => back() }) },
      ])
      // Page 1: sets done per exercise. Page 2: Close again, so any page can finish.
      const perExercise = s.exercises
        .map((e) => [e.name, done.filter((l) => l.exerciseId === e.id).length])
        .filter(([, n]) => n > 0)
        .slice(0, 7)
        .map(([name, n]) => fit(name, 22, FULL - 90) + '   ' + n + (n === 1 ? ' set' : ' sets'))
      const listH = lineH(Math.max(1, perExercise.length), 22)
      this.stack([
        { h: 30, gap: 10, draw: (y) => this.text(1, { x: X, y, w: FULL, h: 30, text: 'Sets done', size: 24, color: C.muted }) },
        { h: listH, draw: (y) => this.text(1, { x: X, y, w: FULL, h: listH, text: perExercise.join('\n'), size: 22, lines: 8 }) },
      ])
      this.btn(2, { y: MID, text: 'Close', kind: 'primary', onClick: () => back() })
      // The workout was already on the server, set by set. Send the finished state and end it there. If the phone
      // is out of reach, keep the whole session on the watch instead; it goes up the next time Commit opens.
      const final = {
        routineId: s.routine.id, sessionId: s.session.id, startedAt: s.session.startedAt, st: s.st, logged: s.logged,
        rev: 0, dirty: true, v: 0,
      }
      pushActive(this, final)
        .then((ok) => (ok ? endActive(this, s.session.id, now) : false))
        .then((saved) => {
          if (saved) return true
          const waiting = load('pending', [])
          waiting.push({ sessionId: s.session.id, routineId: s.routine.id, startedAt: s.session.startedAt, endedAt: now, sets })
          save('pending', waiting)
          return flushPending(this).then((left) => left === 0)
        })
        .then((saved) => {
          if (!s.dead) setText(status, saved ? 'Saved to History' : 'Will upload when your phone is near')
        })
    },
  }),
)
