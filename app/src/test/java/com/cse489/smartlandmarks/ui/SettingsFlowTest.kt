package com.cse489.smartlandmarks.ui

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cse489.smartlandmarks.AppContainer
import com.cse489.smartlandmarks.ui.theme.SmartLandmarksTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.rules.RuleChain
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * API-key flows. Kept out of AppUiTest because Robolectric's NATIVE graphics mode (used there for
 * screenshots) never reports Compose idle once a dialog containing a text field is opened from a
 * loaded screen; in the default graphics mode the very same UI idles normally.
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class SettingsFlowTest {

    val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(RegisterTestActivityRule()).around(compose)

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val server = MockWebServer()
    private lateinit var api: StatefulFakeApi
    private lateinit var container: AppContainer

    private fun startApp(key: String) {
        api = StatefulFakeApi(validKey = "TEST-KEY")
        server.dispatcher = api
        server.start()
        container = AppContainer(context, baseUrl = server.url("/").toString(), defaultApiKey = key, onlineState = MutableStateFlow(true))
        compose.setContent { SmartLandmarksTheme { SmartLandmarksApp(container) } }
    }

    @After
    fun tearDown() {
        runCatching { container.database.close() }
        server.shutdown()
    }

    private fun waitForText(text: String, substring: Boolean = false) =
        compose.waitUntil(15_000) { compose.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun firstLaunch_withoutKey_asksForTheKey_thenLoadsWithTheSavedKey() {
        startApp(key = "")
        waitForText("Student ID")
        assertTrue("no request is sent without a key", api.calls.isEmpty())
        compose.onNodeWithText("Student ID").performClick()
        compose.onNodeWithText("Student ID").performTextReplacement("TEST-KEY")
        compose.onNodeWithText("Save").performClick()
        waitForText("9 landmarks")
        assertEquals("TEST-KEY", container.settings.currentKey())
        assertTrue(api.calls.all { it.query.contains("key=TEST-KEY") })
    }

    @Test
    fun invalidKey_showsErrorDialog_whoseButtonOpensSettings() {
        startApp(key = "WRONG-KEY")
        waitForText("Invalid API key")
        waitForText("invalid or expired", substring = true)
        waitForText("The server rejected the API key", substring = true) // persistent banner
        assertTrue("no landmarks are invented when the key is rejected", runBlocking { container.landmarkRepository.activeLandmarks.first().isEmpty() })
        compose.onNodeWithText("Open settings").performClick()
        waitForText("Student ID")
        assertTrue(container.messenger.settingsVisible.value)
    }

    @Test
    fun settingsIcon_opensKeyDialog() {
        startApp(key = "TEST-KEY")
        waitForText("9 landmarks")
        compose.onNodeWithContentDescription("API key settings").performSemanticsAction(SemanticsActions.OnClick)
        waitForText("Student ID")
        waitForText("TEST-KEY")
    }
}
