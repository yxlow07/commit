package dev.yxuan.commit.data.places

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.CancellationSignal
import android.provider.Settings
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** Where the phone is, asked once, only when the user taps for it. Uses Android's own location service. */
object CurrentLocation {
    val PERMISSIONS = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
    private const val WAIT_MS = 15_000L

    /** Precise or approximate: either will do for centring a map. */
    fun isAllowed(context: Context) = PERMISSIONS.any { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    fun isOn(context: Context) = context.getSystemService(LocationManager::class.java).isLocationEnabled

    fun openAppSettings(context: Context) {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
        }
    }

    /**
     * Latitude and longitude, or null if no fix came in time. Every source is asked at once and the
     * first answer wins: indoors one of them can stay silent for the whole wait. Call only when
     * [isAllowed].
     */
    suspend fun get(context: Context): Pair<Double, Double>? {
        val manager = context.getSystemService(LocationManager::class.java)
        val providers = listOf(LocationManager.FUSED_PROVIDER, LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .filter { it in manager.allProviders && manager.isProviderEnabled(it) }
        val fix = withTimeoutOrNull(WAIT_MS) {
            channelFlow { providers.forEach { provider -> launch { send(ask(context, manager, provider)) } } }
                .firstOrNull { it != null }
        }
        return fix?.let { it.latitude to it.longitude }
    }

    @SuppressLint("MissingPermission")
    private suspend fun ask(context: Context, manager: LocationManager, provider: String): Location? =
        suspendCancellableCoroutine { continuation ->
            val signal = CancellationSignal()
            continuation.invokeOnCancellation { signal.cancel() }
            // Approximate permission can't ask some providers at all; treat that as no fix.
            runCatching {
                manager.getCurrentLocation(provider, signal, context.mainExecutor) { continuation.resume(it) }
            }.onFailure { continuation.resume(null) }
        }
}
