package dev.yxuan.commit.domain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import java.net.URLEncoder
import java.util.Locale

/** A location on a list entry: picked from the suggestions (with address and position) or just typed. */
data class Place(val name: String, val address: String? = null, val lat: Double? = null, val lng: Double? = null)

object Places {
    /**
     * Starts the address of a spot chosen by hand on the map. It's invisible (U+2063, "invisible
     * separator"), so the address reads normally while [mapsUrl] can still tell the two apart.
     */
    private const val PINNED = "\u2063"

    /**
     * A spot chosen by hand on the map. [near] is the address of the closest thing the map knows of;
     * without one the coordinates stand in.
     */
    fun pinned(name: String, lat: Double, lng: Double, near: String?): Place {
        val address = near?.takeIf { it.isNotBlank() } ?: String.format(Locale.US, "%.5f, %.5f", lat, lng)
        return Place(name, PINNED + address, lat, lng)
    }

    /** The address as it should be read. */
    fun readableAddress(place: Place): String? = place.address?.removePrefix(PINNED)?.takeIf { it.isNotBlank() }

    /** Name and address in one line, as the location box shows them, without saying the name twice. */
    fun fullAddress(place: Place): String {
        val address = readableAddress(place) ?: return place.name
        return if (address == place.name || address.startsWith(place.name + ", ")) address else "${place.name}, $address"
    }

    /**
     * Google Maps' documented search link: opens the Maps app (or the website) with no key. Searching
     * by name and address lands on the place itself rather than a bare pin; a spot pinned by hand
     * goes by its coordinates, since its name needn't match anything there.
     */
    fun mapsUrl(place: Place): String {
        val pin = place.lat != null && place.lng != null && place.address?.startsWith(PINNED) == true
        val query = if (pin) "${place.lat},${place.lng}"
        else listOfNotNull(place.name, place.address).filter { it.isNotBlank() }.joinToString(", ")
        return "https://www.google.com/maps/search/?api=1&query=" + URLEncoder.encode(query, "UTF-8")
    }

    /** Reads Photon's GeoJSON answer. Entries without a usable name are dropped, repeats merged. */
    fun parsePhoton(body: String): List<Place> {
        val features = (Json.parseToJsonElement(body) as? JsonObject)?.get("features") as? JsonArray ?: return emptyList()
        return features.mapNotNull { f ->
            val feature = f as? JsonObject ?: return@mapNotNull null
            val p = feature["properties"] as? JsonObject ?: return@mapNotNull null
            fun text(key: String) = (p[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
            val street = listOfNotNull(text("housenumber"), text("street")).joinToString(" ").takeIf { text("street") != null }
            val name = text("name") ?: street ?: return@mapNotNull null
            val address = listOfNotNull(street, text("district"), text("city"), text("state"), text("country"))
                .filter { it != name }
                .distinct()
                .joinToString(", ")
                .ifEmpty { null }
            val point = (feature["geometry"] as? JsonObject)?.get("coordinates") as? JsonArray
            // GeoJSON order is longitude, latitude.
            val lng = (point?.getOrNull(0) as? JsonPrimitive)?.doubleOrNull
            val lat = (point?.getOrNull(1) as? JsonPrimitive)?.doubleOrNull
            Place(name, address, lat, lng)
        }.distinctBy { it.name to it.address }
    }
}
