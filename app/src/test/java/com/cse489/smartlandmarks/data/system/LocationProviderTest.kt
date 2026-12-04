package com.cse489.smartlandmarks.data.system

import android.Manifest
import android.app.Application
import android.location.Location
import android.location.LocationManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class LocationProviderTest {

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val manager = app.getSystemService(LocationManager::class.java)

    @Test
    fun withoutPermission_reportsPermissionDenied() = runBlocking {
        assertEquals(LocationFix.PermissionDenied, LocationProvider(app).currentLocation(timeoutMs = 200))
    }

    @Test
    fun locationTurnedOff_isReported() = runBlocking {
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        shadowOf(manager).setLocationEnabled(false)
        assertEquals(LocationFix.LocationDisabled, LocationProvider(app).currentLocation(timeoutMs = 200))
    }

    /** The emulator case: Play services never answers, yet the device has a GPS fix. Must not hang. */
    @Test
    fun whenFusedProviderGivesNothing_fallsBackToThePlatformsLastFix_withinTheTimeBox() = runBlocking {
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        shadowOf(manager).setLocationEnabled(true)
        shadowOf(manager).setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        shadowOf(manager).simulateLocation(
            Location(LocationManager.GPS_PROVIDER).apply {
                latitude = 23.7189
                longitude = 90.3882
                time = System.currentTimeMillis()
            },
        )
        val started = System.currentTimeMillis()
        val fix = LocationProvider(app).currentLocation(timeoutMs = 300)
        assertEquals(LocationFix.Success(23.7189, 90.3882), fix)
        assert(System.currentTimeMillis() - started < 10_000) { "location lookup must be time-boxed" }
    }
}
