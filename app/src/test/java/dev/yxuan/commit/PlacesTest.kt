package dev.yxuan.commit

import dev.yxuan.commit.domain.Place
import dev.yxuan.commit.domain.Places
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlacesTest {
    private fun feature(props: String, lng: Double = 101.7, lat: Double = 3.15) =
        """{"type":"Feature","properties":{$props},"geometry":{"type":"Point","coordinates":[$lng,$lat]}}"""

    private fun body(vararg features: String) = """{"type":"FeatureCollection","features":[${features.joinToString(",")}]}"""

    @Test
    fun pinnedPlacesOpenAtTheirCoordinates() {
        val pin = Places.pinned("Our bench", 3.1579, 101.7116, "Lorong Kuda, Kuala Lumpur")
        assertEquals("Lorong Kuda, Kuala Lumpur", Places.readableAddress(pin))
        assertEquals("https://www.google.com/maps/search/?api=1&query=3.1579%2C101.7116", Places.mapsUrl(pin))
        val bare = Places.pinned("Spot", -33.5, -70.25, null)
        assertEquals("-33.50000, -70.25000", Places.readableAddress(bare))
        assertEquals("https://www.google.com/maps/search/?api=1&query=-33.5%2C-70.25", Places.mapsUrl(bare))
    }

    @Test
    fun fullAddressSaysTheNameOnce() {
        assertEquals("Towers, Jalan Ampang, Kuala Lumpur", Places.fullAddress(Place("Towers", "Jalan Ampang, Kuala Lumpur")))
        assertEquals("Jalan Ampang, Kuala Lumpur", Places.fullAddress(Place("Jalan Ampang", "Jalan Ampang, Kuala Lumpur")))
        assertEquals("Typed by hand", Places.fullAddress(Place("Typed by hand")))
        assertEquals("Our bench, Lorong Kuda", Places.fullAddress(Places.pinned("Our bench", 3.0, 101.0, "Lorong Kuda")))
    }

    @Test
    fun readsNameAddressAndPosition() {
        val places = Places.parsePhoton(body(feature(""""name":"Menara Petronas","street":"Persiaran Petronas","city":"Kuala Lumpur","country":"Malaysia"""")))
        assertEquals(Place("Menara Petronas", "Persiaran Petronas, Kuala Lumpur, Malaysia", 3.15, 101.7), places.single())
    }

    @Test
    fun usesTheStreetWhenThereIsNoName() {
        val place = Places.parsePhoton(body(feature(""""housenumber":"12","street":"Jalan Ampang","city":"Kuala Lumpur""""))).single()
        assertEquals("12 Jalan Ampang", place.name)
        assertEquals("Kuala Lumpur", place.address)
    }

    @Test
    fun dropsNamelessEntriesAndRepeats() {
        val same = feature(""""name":"Kyoto","country":"Japan"""")
        val places = Places.parsePhoton(body(same, same, feature(""""country":"Japan"""")))
        assertEquals(1, places.size)
    }

    @Test
    fun emptyAnswerIsEmpty() {
        assertEquals(emptyList<Place>(), Places.parsePhoton(body()))
        assertNull(Places.parsePhoton("{}").firstOrNull())
    }

    @Test
    fun mapsLinkSearchesNameAndAddress() {
        assertEquals(
            "https://www.google.com/maps/search/?api=1&query=Fish+%26+Co%2C+Kuala+Lumpur",
            Places.mapsUrl(Place("Fish & Co", "Kuala Lumpur", 3.1, 101.7)),
        )
        assertEquals("https://www.google.com/maps/search/?api=1&query=my+gran%27s", Places.mapsUrl(Place("my gran's")))
    }
}
