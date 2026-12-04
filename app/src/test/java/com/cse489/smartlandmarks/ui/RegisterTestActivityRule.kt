package com.cse489.smartlandmarks.ui

import android.app.Application
import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.test.core.app.ApplicationProvider
import org.junit.rules.ExternalResource
import org.robolectric.Shadows

/**
 * Registers an empty ComponentActivity host for Compose UI tests inside Robolectric only, so the
 * app does not need the `ui-test-manifest` artifact (which would add a test activity to builds).
 */
class RegisterTestActivityRule : ExternalResource() {
    override fun before() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Shadows.shadowOf(app.packageManager)
            .addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
    }
}
