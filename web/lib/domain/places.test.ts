import { describe, expect, it } from "vitest";
import { fullAddress, mapsUrl, parsePhoton, pinned as pin, readableAddress } from "./places";

const pinned = { name: "Picnic spot", address: "⁣Hyde Park, London", lat: 51.5, lng: -0.16 };
const picked = { name: "British Museum", address: "Great Russell Street, London, United Kingdom", lat: 51.52, lng: -0.127 };

describe("places (port of Places.kt)", () => {
  it("reads a pinned address without its marker", () => {
    expect(readableAddress(pinned)).toBe("Hyde Park, London");
    expect(readableAddress({ name: "x", address: "⁣", lat: null, lng: null })).toBeNull();
    expect(fullAddress(pinned)).toBe("Picnic spot, Hyde Park, London");
  });

  it("doesn't say the name twice", () => {
    expect(fullAddress({ name: "London", address: "London, England", lat: null, lng: null })).toBe("London, England");
    expect(fullAddress({ name: "Cafe", address: null, lat: null, lng: null })).toBe("Cafe");
  });

  it("links a pinned spot by coordinates and a picked one by name", () => {
    expect(mapsUrl(pinned)).toBe("https://www.google.com/maps/search/?api=1&query=51.5%2C-0.16");
    expect(mapsUrl(picked)).toBe(`https://www.google.com/maps/search/?api=1&query=${encodeURIComponent("British Museum, Great Russell Street, London, United Kingdom")}`);
    expect(mapsUrl({ name: "Bakery", address: null, lat: null, lng: null })).toContain("query=Bakery");
  });

  it("parses Photon, dropping nameless and repeated entries", () => {
    const body = {
      features: [
        { geometry: { coordinates: [-0.127, 51.52] }, properties: { name: "British Museum", street: "Great Russell Street", city: "London", country: "United Kingdom" } },
        { geometry: { coordinates: [-0.127, 51.52] }, properties: { name: "British Museum", street: "Great Russell Street", city: "London", country: "United Kingdom" } },
        { geometry: { coordinates: [2.35, 48.85] }, properties: { housenumber: "12", street: "Rue de Rivoli", city: "Paris", country: "France" } },
        { properties: { country: "Nowhere" } },
      ],
    };
    expect(parsePhoton(body)).toEqual([
      picked,
      { name: "12 Rue de Rivoli", address: "Paris, France", lat: 48.85, lng: 2.35 },
    ]);
    expect(parsePhoton({})).toEqual([]);
  });

  it("pins a spot by hand with the hidden marker", () => {
    const p = pin("Bench", 1.234567, 103.5, "Some Park, Singapore");
    expect(p.address).toBe("\u2063Some Park, Singapore");
    expect(readableAddress(p)).toBe("Some Park, Singapore");
    expect(mapsUrl(p)).toContain("query=1.234567%2C103.5");
    expect(readableAddress(pin("Spot", 1.5, 2.25, null))).toBe("1.50000, 2.25000");
  });
});
