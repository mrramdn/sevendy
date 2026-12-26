package io.github.mrramdn.sevendy.campus

import android.Manifest.permission.ACCESS_BACKGROUND_LOCATION
import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import io.github.mrramdn.sevendy.data.Campus
import java.time.Duration
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/** A receiver may not take longer than ten seconds in all. */
private const val PATIENCE_MS = 7_000L

/** In the background Android gives a new position only every half hour, so a younger one is the best there is. */
private val RECENT_FOR_DISTANCE = Duration.ofMinutes(30)

/**
 * Where the phone is, roughly. The app only asks for the approximate location, because a kilometre more or less does
 * not matter for the question whether it is time to leave. Nothing of it is saved or sent.
 */
object Whereabouts {

    fun isAllowed(context: Context): Boolean = isGranted(context, ACCESS_COARSE_LOCATION)

    /** Reminders look while the app is closed. Since Android 10 that is a permission of its own. */
    fun isAllowedInBackground(context: Context): Boolean = isAllowed(context) &&
        (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || isGranted(context, ACCESS_BACKGROUND_LOCATION))

    /** False when location is switched off for every app on the phone. */
    fun isLocationOn(context: Context): Boolean =
        LocationManagerCompat.isLocationEnabled(context.getSystemService(LocationManager::class.java))

    private fun isGranted(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    /** In a straight line. Null when the phone does not know where it is, or may not tell. */
    suspend fun kilometresTo(context: Context, campus: Campus): Double? {
        val here = find(context, RECENT_FOR_DISTANCE) ?: return null
        val metres = FloatArray(1)
        Location.distanceBetween(here.latitude, here.longitude, campus.latitude, campus.longitude, metres)
        return metres[0] / 1000.0
    }

    /**
     * A position that the phone knows already will do when it is younger than [recent]. That is not only quicker: after
     * a recent one Android lets an app with the approximate permission wait ten minutes or more for the next.
     */
    @SuppressLint("MissingPermission") // isAllowed is that check, but lint does not look into it.
    suspend fun find(context: Context, recent: Duration): Location? {
        if (!isAllowed(context)) return null
        val locations = context.getSystemService(LocationManager::class.java)
        val provider = providerIn(locations) ?: return null
        val known = locations.getLastKnownLocation(provider)
        if (known != null && known.age() < recent) return known
        return withTimeoutOrNull(PATIENCE_MS) {
            suspendCancellableCoroutine { waiting ->
                val stop = CancellationSignal()
                waiting.invokeOnCancellation { stop.cancel() }
                val executor = ContextCompat.getMainExecutor(context)
                LocationManagerCompat.getCurrentLocation(locations, provider, stop, executor) { waiting.resume(it) }
            }
        }
    }

    /** Not by the clock on the wall, because the user can change that one. */
    private fun Location.age(): Duration = Duration.ofNanos(SystemClock.elapsedRealtimeNanos() - elapsedRealtimeNanos)

    /** The one that finds a rough place quickly, also indoors. Null when the user switched location off. */
    private fun providerIn(locations: LocationManager): String? {
        val providers = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
        }
        return providers.find { LocationManagerCompat.hasProvider(locations, it) && locations.isProviderEnabled(it) }
    }
}
