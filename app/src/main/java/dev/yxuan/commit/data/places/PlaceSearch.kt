package dev.yxuan.commit.data.places

import dev.yxuan.commit.BuildConfig
import dev.yxuan.commit.domain.Place
import dev.yxuan.commit.domain.Places
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Location suggestions as you type, from Photon (photon.komoot.io): search-as-you-type over
 * OpenStreetMap, free under fair use and needing no key. Only the text in the location box, or the
 * spot under the map's pin, is sent.
 */
object PlaceSearch {
    /** Shorter queries match half the world; don't ask. */
    const val MIN_QUERY = 3
    private const val RESULTS = 10

    suspend fun suggest(query: String): List<Place> =
        get("api/?limit=$RESULTS&lang=en&q=" + URLEncoder.encode(query.trim(), "UTF-8"))

    /** The closest named thing to a spot, if the map knows one. */
    suspend fun nearest(lat: Double, lng: Double): Place? = get("reverse?lang=en&lat=$lat&lon=$lng").firstOrNull()

    private suspend fun get(path: String): List<Place> = withContext(Dispatchers.IO) {
        val url = URL("https://photon.komoot.io/$path")
        val connection = url.openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 8_000
            connection.readTimeout = 8_000
            connection.setRequestProperty("User-Agent", "Commit-Android/${BuildConfig.VERSION_NAME}")
            if (connection.responseCode != 200) error("Search failed (${connection.responseCode})")
            Places.parsePhoton(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    }
}
