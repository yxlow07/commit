// Vibration for "rest is over" and "timed set is done". Never throws: a missing motor is not an error.
import { Vibrator, VIBRATOR_SCENE_DURATION } from '@zos/sensor'

let vibrator = null

export function buzz() {
  try {
    if (!vibrator) vibrator = new Vibrator()
    vibrator.stop()
    vibrator.setMode(VIBRATOR_SCENE_DURATION)
    vibrator.start()
  } catch (e) {
    // No vibration available.
  }
}
