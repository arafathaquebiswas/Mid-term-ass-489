package com.cse489.smartlandmarks.data.system

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.cancellation.CancellationException

sealed interface LocationFix {
    data class Success(val lat: Double, val lon: Double) : LocationFix
    data object PermissionDenied : LocationFix
    data object LocationDisabled : LocationFix
    data object Unavailable : LocationFix
}

/** Where the app gets the device position from (an interface so tests can supply a fake). */
interface LocationSource {
    fun hasPermission(): Boolean
    suspend fun currentLocation(timeoutMs: Long = 10_000): LocationFix
}

/** Current GPS position via the Fused Location Provider, falling back to the last known fix. */
class LocationProvider(context: Context) : LocationSource {

    private val appContext = context.applicationContext
    private val client by lazy { LocationServices.getFusedLocationProviderClient(appContext) }

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(appContext, permission) == PackageManager.PERMISSION_GRANTED

    override fun hasPermission(): Boolean =
        granted(Manifest.permission.ACCESS_FINE_LOCATION) || granted(Manifest.permission.ACCESS_COARSE_LOCATION)

    @SuppressLint("MissingPermission") // checked by hasPermission()
    override suspend fun currentLocation(timeoutMs: Long): LocationFix {
        if (!hasPermission()) return LocationFix.PermissionDenied
        val manager = appContext.getSystemService(LocationManager::class.java)
        if (manager != null && !LocationManagerCompat.isLocationEnabled(manager)) return LocationFix.LocationDisabled

        val priority = if (granted(Manifest.permission.ACCESS_FINE_LOCATION)) {
            Priority.PRIORITY_HIGH_ACCURACY
        } else {
            Priority.PRIORITY_BALANCED_POWER_ACCURACY
        }
        // Every step is time-boxed: Play services can leave a request unanswered (seen on an
        // emulator right after airplane mode), and the UI must never spin forever.
        val fused: Location? = try {
            val cancellation = CancellationTokenSource()
            val current = try {
                withTimeoutOrNull(timeoutMs) { client.getCurrentLocation(priority, cancellation.token).await() }
            } finally {
                cancellation.cancel()
            }
            current ?: withTimeoutOrNull(LAST_LOCATION_TIMEOUT_MS) { client.lastLocation.await() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        val location = fused ?: platformLastKnown(manager)
        return location?.let { LocationFix.Success(it.latitude, it.longitude) } ?: LocationFix.Unavailable
    }

    /** Most recent fix any enabled platform provider (GPS / network) already has. */
    @SuppressLint("MissingPermission") // only called after hasPermission()
    private fun platformLastKnown(manager: LocationManager?): Location? = manager?.let { lm ->
        runCatching { lm.getProviders(true).mapNotNull { lm.getLastKnownLocation(it) }.maxByOrNull { it.time } }.getOrNull()
    }

    private companion object {
        const val LAST_LOCATION_TIMEOUT_MS = 3_000L
    }
}
