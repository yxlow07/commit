"use client";

import { useEffect, useRef, useState } from "react";
import { createPortal } from "react-dom";
import type { Map as MapLibreMap } from "maplibre-gl";
import "maplibre-gl/dist/maplibre-gl.css";
import { MIN_QUERY, nearestPlace, pinned, readableAddress, suggestPlaces, type Place } from "@/lib/domain/places";
import { Button, Dialog, Field, TextField } from "./ui";

/** As on the phone (PlaceMap.kt). */
const PLACE_ZOOM = 15;
const AREA_ZOOM = 12;
const WORLD_ZOOM = 1;
/** Further out than this, the pin could be anywhere in a city. */
const MIN_PIN_ZOOM = 9;

const ATTRIBUTION = "OpenFreeMap © OpenMapTiles Data from OpenStreetMap";

/** Whether the page is drawn dark, read from its background, so the map matches any theme. */
function pageIsDark(): boolean {
  const m = getComputedStyle(document.body).backgroundColor.match(/\d+(\.\d+)?/g);
  if (!m) return false;
  const [r, g, b] = m.map(Number);
  return 0.299 * r + 0.587 * g + 0.114 * b < 128;
}

/**
 * A MapLibre map over OpenFreeMap's tiles (OpenStreetMap data, no key), light or dark with the
 * page. MapLibre loads only when a map is first shown, so other pages don't carry it.
 */
function useMap(
  container: React.RefObject<HTMLDivElement | null>,
  start: { lat: number; lng: number; zoom: number },
  interactive: boolean,
  onReady?: (map: MapLibreMap) => void,
) {
  const ready = useRef(onReady);
  useEffect(() => { ready.current = onReady; });
  const { lat, lng, zoom } = start;
  useEffect(() => {
    let map: MapLibreMap | null = null;
    let gone = false;
    import("maplibre-gl").then(({ Map }) => {
      if (gone || !container.current) return;
      map = new Map({
        container: container.current,
        style: `https://tiles.openfreemap.org/styles/${pageIsDark() ? "fiord" : "liberty"}`,
        center: [lng, lat],
        zoom,
        interactive,
        attributionControl: false,
        dragRotate: false,
        pitchWithRotate: false,
      });
      map.touchZoomRotate?.disableRotation();
      ready.current?.(map);
    });
    return () => { gone = true; map?.remove(); };
  }, [container, lat, lng, zoom, interactive]);
}

/** The pin over the map's centre: its point sits exactly on the centre. */
function CentrePin() {
  return (
    <svg aria-hidden viewBox="0 0 24 34" width="28" height="40" className="pointer-events-none absolute left-1/2 top-1/2 -translate-x-1/2 -translate-y-full drop-shadow">
      <path d="M12 33s11-12.2 11-20.5C23 5.6 18.1 1 12 1S1 5.6 1 12.5C1 20.8 12 33 12 33z" fill="var(--ink)" stroke="var(--surface)" strokeWidth="1.5" />
      <circle cx="12" cy="12.5" r="4" fill="var(--surface)" />
    </svg>
  );
}

/** A still map of a saved spot, for the entry dialog; clicking it opens the picker. */
export function PlacePreview({ lat, lng, onClick }: { lat: number; lng: number; onClick: () => void }) {
  const ref = useRef<HTMLDivElement>(null);
  useMap(ref, { lat, lng, zoom: PLACE_ZOOM }, false);
  return (
    <div className="flex flex-col gap-1">
      <div className="relative h-37 w-full overflow-hidden rounded-xl bg-fill">
        {/* size-full, not inset-0: MapLibre makes its container position: relative. */}
        <div ref={ref} className="size-full" />
        <CentrePin />
        <button type="button" onClick={onClick} aria-label="Map of this place. Move the pin" className="absolute inset-0 cursor-pointer" />
      </div>
      <p className="text-micro text-muted">{ATTRIBUTION}</p>
    </div>
  );
}

type Spot = { lat: number; lng: number; zoom: number };
const same = (a: number, b: number) => Math.abs(a - b) < 0.00002;

/**
 * Choose a spot on the map: drag the map under the pin, or click to bring a spot under it.
 * [initial] is what the location box holds; its name is kept, and filled from the map only when
 * empty. With no position yet the map opens on the typed name, else near [nearby], else the world.
 */
export function PlacePicker({ open, initial, nearby, onClose, onPick }: {
  open: boolean; initial: Place | null; nearby: Place | null; onClose: () => void; onPick: (p: Place) => void;
}) {
  // Rendered into <body>: it opens from inside the entry's form, and forms can't nest. The wrapper
  // keeps its keys (Enter, Ctrl+Enter) from reaching that form's handlers through React.
  if (typeof document === "undefined") return null;
  return createPortal(
    <div onKeyDown={(e) => e.stopPropagation()}>
      <Dialog open={open} onClose={onClose} title="Pick on map" wide>
        {open && <Picker initial={initial} nearby={nearby} onClose={onClose} onPick={onPick} />}
      </Dialog>
    </div>,
    document.body,
  );
}

type Locating = "looking" | "refused" | "notFound" | "unsupported";
const LOCATING: Record<Locating, string> = {
  looking: "Finding you…",
  refused: "This browser isn't allowed to share your location.",
  notFound: "Couldn't find where you are. Try again in a moment.",
  unsupported: "This browser can't share your location.",
};

function Picker({ initial, nearby, onClose, onPick }: { initial: Place | null; nearby: Place | null; onClose: () => void; onPick: (p: Place) => void }) {
  const saved = initial?.lat != null && initial.lng != null ? initial : null;
  const [start] = useState<Spot>(() =>
    saved ? { lat: saved.lat!, lng: saved.lng!, zoom: PLACE_ZOOM }
      : nearby?.lat != null && nearby.lng != null ? { lat: nearby.lat, lng: nearby.lng, zoom: AREA_ZOOM }
        : { lat: 20, lng: 0, zoom: WORLD_ZOOM });
  const ref = useRef<HTMLDivElement>(null);
  const [map, setMap] = useState<MapLibreMap | null>(null);
  const [spot, setSpot] = useState<Spot>(start);
  const [near, setNear] = useState<{ spot: Spot; place: Place } | null>(null);
  const [name, setName] = useState(initial?.name ?? "");
  const [named, setNamed] = useState(!!initial?.name.trim());
  const [locating, setLocating] = useState<Locating | null>(null);
  const watch = useRef(0);

  useMap(ref, start, true, (m) => {
    m.on("moveend", () => { const c = m.getCenter(); setSpot({ lat: c.lat, lng: c.lng, zoom: m.getZoom() }); });
    // Moving the map by hand wins over a position still on its way.
    m.on("dragstart", () => { watch.current++; setLocating(null); });
    m.on("click", (e) => {
      watch.current++;
      setLocating(null);
      const z = m.getZoom();
      // From far out, a click also comes closer.
      m.easeTo({ center: e.lngLat, zoom: Math.max(z, z < MIN_PIN_ZOOM ? z + 3 : PLACE_ZOOM - 1) });
    });
    setMap(m);
  });

  const untouched = !saved && same(spot.lat, start.lat) && same(spot.lng, start.lng);
  const usable = map != null && spot.zoom >= MIN_PIN_ZOOM && !untouched;
  const unmoved = !!saved && same(spot.lat, saved.lat!) && same(spot.lng, saved.lng!);
  const nearHere = near && near.spot === spot ? near.place : null;

  // A name typed without picking a suggestion: look there first.
  useEffect(() => {
    if (!map || saved) return;
    const typed = initial?.name.trim() ?? "";
    if (typed.length < MIN_QUERY) return;
    const abort = new AbortController();
    suggestPlaces(typed, abort.signal).then((found) => {
      const hit = found.find((p) => p.lat != null && p.lng != null);
      const c = map.getCenter();
      // Only if the map hasn't been moved while we were asking.
      if (hit && same(c.lat, start.lat) && same(c.lng, start.lng)) map.jumpTo({ center: [hit.lng!, hit.lat!], zoom: PLACE_ZOOM });
    }).catch(() => {});
    return () => abort.abort();
  }, [map, saved, initial, start]);

  // What's under the pin, asked only once it rests.
  useEffect(() => {
    if (spot.zoom < MIN_PIN_ZOOM || unmoved || untouched) return;
    const abort = new AbortController();
    const t = setTimeout(() => {
      nearestPlace(spot.lat, spot.lng, abort.signal).then((found) => {
        if (!found) return;
        setNear({ spot, place: found });
        if (!named) setName(found.name);
      }).catch(() => {});
    }, 600);
    return () => { clearTimeout(t); abort.abort(); };
  }, [spot, unmoved, untouched, named]);

  function centreOnMe() {
    if (!map || locating === "looking") return;
    if (!("geolocation" in navigator)) { setLocating("unsupported"); return; }
    const mine = ++watch.current;
    setLocating("looking");
    navigator.geolocation.getCurrentPosition(
      (pos) => {
        if (watch.current !== mine) return;
        setLocating(null);
        map.easeTo({ center: [pos.coords.longitude, pos.coords.latitude], zoom: Math.max(PLACE_ZOOM, map.getZoom()) });
      },
      (err) => { if (watch.current === mine) setLocating(err.code === err.PERMISSION_DENIED ? "refused" : "notFound"); },
      { enableHighAccuracy: true, timeout: 15_000, maximumAge: 60_000 },
    );
  }

  const hint = locating ? LOCATING[locating]
    : spot.zoom < MIN_PIN_ZOOM ? "Zoom in, or click the map, to place the pin."
      : untouched ? "Drag or click the map to place the pin."
        : unmoved ? (saved && readableAddress(saved)) ?? "Drag or click the map to move the pin."
          : nearHere ? `Near ${[nearHere.name, nearHere.address].filter(Boolean).join(", ")}`
            : "Drag or click the map to move the pin.";

  return (
    <form className="flex flex-col gap-4" onSubmit={(e) => {
      e.preventDefault();
      // React carries events up through the portal: don't let this submit the entry's form too.
      e.stopPropagation();
      if (!usable || !name.trim()) return;
      // Not moved: keep the saved address and position, take only the name.
      onPick(unmoved && saved ? { ...saved, name: name.trim() }
        : pinned(name.trim(), spot.lat, spot.lng, nearHere ? nearHere.address ?? nearHere.name : null));
    }}>
      <div className="flex flex-col gap-1">
        <div className="relative h-[min(60vh,480px)] w-full overflow-hidden rounded-xl bg-fill">
          <div ref={ref} className="size-full" />
          <CentrePin />
          <button type="button" onClick={centreOnMe} aria-label="Centre on my location" title="Centre on my location"
            className="absolute bottom-3 right-3 flex size-12 cursor-pointer items-center justify-center rounded-xl bg-surface text-ink shadow hover:bg-hover">
            <svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" aria-hidden>
              <circle cx="12" cy="12" r="7" /><circle cx="12" cy="12" r="2.5" fill="currentColor" /><path d="M12 2v3M12 19v3M2 12h3M19 12h3" />
            </svg>
          </button>
        </div>
        <p className="text-micro text-muted">{ATTRIBUTION}</p>
      </div>
      <Field label="Name" htmlFor="pin-name">
        <TextField id="pin-name" value={name} placeholder="Name this place" onChange={(e) => { setName(e.target.value); setNamed(!!e.target.value.trim()); }} />
      </Field>
      <p className="min-h-[2lh] text-meta text-muted" aria-live="polite">{hint}</p>
      <div className="flex justify-end gap-2">
        <Button variant="quiet" onClick={onClose}>Cancel</Button>
        <Button variant="primary" type="submit" disabled={!usable || !name.trim()}>Use this place</Button>
      </div>
    </form>
  );
}
