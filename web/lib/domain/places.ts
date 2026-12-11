/**
 * Places on list entries, as on the phone (domain/Places.kt): suggestions come from Photon
 * (photon.komoot.io, OpenStreetMap search, no key) and open in Google Maps.
 */

/** A location on a list entry: picked from the suggestions (with address and position) or just typed. */
export interface Place {
  name: string;
  address: string | null;
  lat: number | null;
  lng: number | null;
}

/**
 * Starts the address of a spot the phone's map pin chose by hand. It's invisible (U+2063), so the
 * address reads normally while mapsUrl can still tell the two apart. Keep it when saving.
 */
const PINNED = "⁣";

/** The address as it should be read. */
export function readableAddress(place: Place): string | null {
  const a = place.address?.startsWith(PINNED) ? place.address.slice(PINNED.length) : place.address;
  return a && a.trim() ? a : null;
}

/** Name and address in one line, without saying the name twice. */
export function fullAddress(place: Place): string {
  const address = readableAddress(place);
  if (!address) return place.name;
  return address === place.name || address.startsWith(`${place.name}, `) ? address : `${place.name}, ${address}`;
}

/**
 * Google Maps' documented search link (no key). Name and address land on the place itself; a spot
 * pinned by hand goes by its coordinates, since its name needn't match anything there.
 */
export function mapsUrl(place: Place): string {
  const pin = place.lat != null && place.lng != null && !!place.address?.startsWith(PINNED);
  const query = pin ? `${place.lat},${place.lng}` : [place.name, place.address].filter((x): x is string => !!x && x.trim() !== "").join(", ");
  return `https://www.google.com/maps/search/?api=1&query=${encodeURIComponent(query)}`;
}

/** Shorter queries match half the world; don't ask. */
export const MIN_QUERY = 3;

type Json = Record<string, unknown>;

/** Reads Photon's GeoJSON answer. Entries without a usable name are dropped, repeats merged. */
export function parsePhoton(body: unknown): Place[] {
  const features = (body as Json | null)?.features;
  if (!Array.isArray(features)) return [];
  const seen = new Set<string>();
  const out: Place[] = [];
  for (const f of features as Json[]) {
    const p = f?.properties as Json | undefined;
    if (!p) continue;
    const text = (key: string) => (typeof p[key] === "string" && (p[key] as string).trim() ? (p[key] as string) : null);
    const street = text("street") ? [text("housenumber"), text("street")].filter(Boolean).join(" ") : null;
    const name = text("name") ?? street;
    if (!name) continue;
    const parts = [street, text("district"), text("city"), text("state"), text("country")].filter((x): x is string => !!x && x !== name);
    const address = [...new Set(parts)].join(", ") || null;
    const point = (f.geometry as Json | undefined)?.coordinates;
    // GeoJSON order is longitude, latitude.
    const lng = Array.isArray(point) && typeof point[0] === "number" ? point[0] : null;
    const lat = Array.isArray(point) && typeof point[1] === "number" ? point[1] : null;
    const key = `${name}\n${address}`;
    if (seen.has(key)) continue;
    seen.add(key);
    out.push({ name, address, lat, lng });
  }
  return out;
}

/** Suggestions for what's typed. Only the text in the location box is sent. */
export async function suggestPlaces(query: string, signal?: AbortSignal): Promise<Place[]> {
  const res = await fetch(`https://photon.komoot.io/api/?limit=10&lang=en&q=${encodeURIComponent(query.trim())}`, { signal });
  if (!res.ok) throw new Error(`Search failed (${res.status})`);
  return parsePhoton(await res.json());
}

/**
 * A spot chosen by hand on the map. [near] is the address of the closest thing the map knows of;
 * without one the coordinates stand in.
 */
export function pinned(name: string, lat: number, lng: number, near: string | null): Place {
  const address = near && near.trim() ? near : `${lat.toFixed(5)}, ${lng.toFixed(5)}`;
  return { name, address: PINNED + address, lat, lng };
}

/** The closest named thing to a spot, if the map knows one. */
export async function nearestPlace(lat: number, lng: number, signal?: AbortSignal): Promise<Place | null> {
  const res = await fetch(`https://photon.komoot.io/reverse?lang=en&lat=${lat}&lon=${lng}`, { signal });
  if (!res.ok) throw new Error(`Search failed (${res.status})`);
  return parsePhoton(await res.json())[0] ?? null;
}
