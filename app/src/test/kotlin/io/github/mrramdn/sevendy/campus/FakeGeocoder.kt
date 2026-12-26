package io.github.mrramdn.sevendy.campus

import android.location.Address
import android.location.Geocoder
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

/** Gives what a test puts in [found], also to the next test. The one of Robolectric only does that for one object. */
@Implements(Geocoder::class)
class FakeGeocoder {

    @Implementation
    fun getFromLocationName(words: String, most: Int, listener: Geocoder.GeocodeListener) = answer(listener)

    @Implementation
    fun getFromLocation(latitude: Double, longitude: Double, most: Int, listener: Geocoder.GeocodeListener) =
        answer(listener)

    private fun answer(listener: Geocoder.GeocodeListener) {
        val addresses = found
        if (addresses == null) listener.onError("offline") else listener.onGeocode(addresses)
    }

    companion object {
        var isThere = true

        /** Null for a phone without internet. */
        var found: List<Address>? = emptyList()

        @Implementation
        @JvmStatic
        fun isPresent(): Boolean = isThere
    }
}
