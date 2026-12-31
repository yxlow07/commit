// Small JSON wrapper over the watch's LocalStorage (needs the device:os.local_storage permission).
import { LocalStorage } from '@zos/storage'

const storage = new LocalStorage()

export function load(key, fallback) {
  try {
    const raw = storage.getItem(key)
    return raw ? JSON.parse(raw) : fallback
  } catch (e) {
    return fallback
  }
}

export function save(key, value) {
  try {
    storage.setItem(key, JSON.stringify(value))
  } catch (e) {
    // Out of space or storage unavailable: the app keeps working from memory.
  }
}

export function remove(key) {
  try {
    storage.removeItem(key)
  } catch (e) {
    // Nothing to remove.
  }
}
