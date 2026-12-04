package com.cse489.smartlandmarks.ui

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.cse489.smartlandmarks.AppContainer
import com.cse489.smartlandmarks.data.sync.VisitSyncWorker
import com.cse489.smartlandmarks.data.system.LocationFix
import com.cse489.smartlandmarks.data.system.LocationSource
import com.cse489.smartlandmarks.domain.VisitStatus
import com.cse489.smartlandmarks.ui.add.AddLandmarkViewModel
import com.cse489.smartlandmarks.ui.add.AddViewScreen
import com.cse489.smartlandmarks.ui.theme.SmartLandmarksTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.rules.RuleChain
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.io.FileInputStream
import java.util.concurrent.TimeUnit
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView

/**
 * Drives the real app UI (all four tabs) against a stateful fake API and the real test WorkManager.
 * Screenshots are written to app/build/ui-screens for visual review.
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AppUiTest {

    val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(RegisterTestActivityRule()).around(compose)

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var server: MockWebServer
    private lateinit var api: StatefulFakeApi
    private lateinit var container: AppContainer
    private val online = MutableStateFlow(true)

    private object FakeGps : LocationSource {
        override fun hasPermission() = true
        override suspend fun currentLocation(timeoutMs: Long) = LocationFix.Success(23.7, 90.4)
    }

    @Before
    fun setUp() {
        org.osmdroid.config.Configuration.getInstance().apply {
            userAgentValue = "com.cse489.smartlandmarks.test"
            osmdroidBasePath = File(context.cacheDir, "osmdroid")
            osmdroidTileCache = File(context.cacheDir, "osmdroid/tiles")
        }
        api = StatefulFakeApi(validKey = "TEST-KEY")
        server = MockWebServer().apply { dispatcher = api; start() }
    }

    private fun startApp(key: String = "TEST-KEY", showApp: Boolean = true) {
        container = AppContainer(
            context,
            baseUrl = server.url("/").toString(),
            defaultApiKey = key,
            locationSource = FakeGps,
            onlineState = online,
        )
        val factory = object : WorkerFactory() {
            override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters): ListenableWorker =
                VisitSyncWorker(appContext, workerParameters, container.database.visitDao(), container.remote, container.landmarkRepository, pollIntervalMs = 100)
        }
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder().setExecutor(SynchronousExecutor()).setWorkerFactory(factory).build(),
        )
        if (showApp) compose.setContent { SmartLandmarksTheme { SmartLandmarksApp(container) } }
    }

    @After
    fun tearDown() {
        runCatching { container.database.close() }
        server.shutdown()
    }

    // ---- helpers -------------------------------------------------------------------------

    private fun waitForText(text: String, substring: Boolean = false, timeoutMs: Long = 15_000) {
        compose.waitUntil(timeoutMs) { compose.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty() }
    }

    /** Waits while pumping Robolectric's paused main looper, so Dispatchers.Main continuations run. */
    private fun pumpUntil(timeoutMs: Long = 15_000, condition: () -> Boolean) {
        compose.waitUntil(timeoutMs) {
            ShadowLooper.idleMainLooper()
            condition()
        }
    }

    private fun gone(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty()

    private fun top(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().first().boundsInRoot.top

    private fun tab(label: String) = compose.onAllNodesWithText(label).fetchSemanticsNodes().let {
        compose.onAllNodesWithText(label)[it.lastIndex].performClick()
        compose.waitForIdle()
    }

    /**
     * Draws every window (activity, bottom sheet, dialogs) into its own PNG. Robolectric's native
     * graphics renders real pixels; Compose's captureToImage() is avoided because it waits for a
     * frame that never comes under Robolectric's paused looper.
     */
    @Suppress("UNCHECKED_CAST")
    private fun snap(name: String) {
        compose.waitForIdle()
        val dir = File("build/ui-screens").apply { mkdirs() }
        val global = Class.forName("android.view.WindowManagerGlobal")
        val instance = global.getMethod("getInstance").invoke(null)
        val views = global.getDeclaredField("mViews").apply { isAccessible = true }.get(instance) as List<View>
        views.filter { it.width > 0 && it.height > 0 }.forEachIndexed { i, view ->
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            val suffix = if (i == 0) "" else "_layer$i"
            File(dir, "$name$suffix.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    /** WorkManager holds the sync job until the network constraint is met; this is "the network is up". */
    private fun meetSyncConstraints() {
        val wm = WorkManager.getInstance(context)
        try {
            pumpUntil(10_000) {
                wm.getWorkInfosForUniqueWork(VisitSyncWorker.UNIQUE_WORK_NAME).get().any { it.state == WorkInfo.State.ENQUEUED }
            }
        } catch (e: Throwable) {
            throw AssertionError(
                "sync work never ENQUEUED; work=" +
                    wm.getWorkInfosForUniqueWork(VisitSyncWorker.UNIQUE_WORK_NAME).get().map { it.state } +
                    " visits=" + visitStatuses() + " dialog=" + container.messenger.dialog.value,
                e,
            )
        }
        wm.getWorkInfosForUniqueWork(VisitSyncWorker.UNIQUE_WORK_NAME).get()
            .filter { it.state == WorkInfo.State.ENQUEUED }
            .forEach { WorkManagerTestInitHelper.getTestDriver(context)!!.setAllConstraintsMet(it.id) }
    }

    private fun visitStatuses() = runBlocking { container.visitRepository.history.first().map { it.status } }

    // ---- tests ---------------------------------------------------------------------------

    @Test
    fun bottomNavigation_map_and_list_with_sort_and_minimum_score_filter() {
        startApp()
        waitForText("9 landmarks")
        listOf("Map", "Landmarks", "Activity", "Add/View").forEach { compose.onNodeWithText(it).assertExists() }
        compose.onNodeWithText("Score").assertExists()
        snap("01_map")

        tab("Landmarks")
        waitForText("9 of 9")
        assertTrue("High→Low puts Jaflong (128.37) above Ahsan Manzil (117.09)", top("Jaflong") < top("Ahsan Manzil"))
        snap("02_list_high_to_low")

        compose.onNodeWithText("Highest score first").performClick() // toggles to lowest first
        waitForText("Lowest score first")
        compose.waitForIdle()
        assertTrue("Low→High puts a 0-score landmark first", top("Ratargul Swamp Forest") < top("Saint Martin's Island"))

        compose.onNodeWithText("Min score").performClick() // reveals the slider
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
            .performSemanticsAction(SemanticsActions.SetProgress) { it(5f) } // 6th distinct score = 67.5
        waitForText("3 of 9")
        compose.onNodeWithText("Score ≥ 67.5").assertExists()
        assertTrue(gone("Kuakata Sea Beach")) // 53.33 < 60
        snap("03_list_low_to_high_min67")

        tab("Activity")
        waitForText("No visits yet")
    }

    @Test
    fun visit_sends_gps_polls_job_in_background_and_shows_distance() {
        startApp()
        tab("Landmarks")
        waitForText("Ahsan Manzil")
        compose.onNodeWithText("Ahsan Manzil").performClick()
        waitForText("Visit this landmark")
        snap("04_details_sheet")

        compose.onNodeWithText("Visit this landmark").performClick()
        meetSyncConstraints()
        pumpUntil { visitStatuses() == listOf(VisitStatus.DONE) }
        waitForText("812.35 m from Ahsan Manzil", substring = true)

        val visitCall = api.calls.first { it.action == "visit_landmark" }
        assertTrue(visitCall.contentType.startsWith("application/json"))
        assertTrue(visitCall.body, visitCall.body.contains("\"landmark_id\":6") && visitCall.body.contains("\"user_lat\":23.7"))
        assertTrue("polled get_job_status at least twice", api.calls.count { it.action == "get_job_status" } >= 2)

        compose.onAllNodes(isRoot()).fetchSemanticsNodes() // sheet may still be open; close via back
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        tab("Activity")
        waitForText("Distance: 812.35 m")
        waitForText("Visited ", substring = true)
        assertTrue(compose.onAllNodesWithText("Ahsan Manzil").fetchSemanticsNodes().isNotEmpty())
        snap("05_activity_done")
    }

    @Test
    fun offline_visit_is_queued_then_synced_when_connectivity_returns() {
        startApp()
        tab("Landmarks")
        waitForText("9 of 9")

        online.value = false // device goes offline; cached list stays visible
        waitForText("You're offline", substring = true)
        compose.onNodeWithText("9 of 9").assertExists()

        compose.onNodeWithText("Jaflong").performClick()
        waitForText("Visit this landmark")
        compose.onNodeWithText("Visit this landmark").performClick()
        waitForText("Visit saved", substring = true)
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        tab("Activity")
        waitForText("Queued")
        waitForText("1 visit waiting", substring = true)
        assertEquals(listOf(VisitStatus.QUEUED), visitStatuses())
        assertTrue("nothing was sent while offline", api.calls.none { it.action == "visit_landmark" })
        snap("06_offline_queued")

        online.value = true // connectivity returns → WorkManager constraint met → queue drained
        meetSyncConstraints()
        pumpUntil { visitStatuses() == listOf(VisitStatus.DONE) }
        waitForText("Distance: 812.35 m")
        snap("07_synced_after_reconnect")
    }

    @Test
    fun soft_delete_hides_landmark_and_restore_brings_it_back() {
        startApp()
        tab("Landmarks")
        waitForText("Kuakata Sea Beach")
        compose.onNodeWithText("Kuakata Sea Beach").performClick()
        waitForText("Delete landmark")
        compose.onNodeWithText("Delete landmark").performClick()
        waitForText("Delete landmark?")
        snap("08_delete_confirm")
        compose.onNodeWithText("Delete").performClick()

        waitForText("8 of 8")
        assertTrue(gone("Kuakata Sea Beach"))
        val delete = api.calls.first { it.action == "delete_landmark" }
        assertTrue(delete.contentType.startsWith("application/x-www-form-urlencoded"))
        assertEquals("id=9", delete.body)

        tab("Add/View")
        compose.onNodeWithText("Recently deleted (1)").assertExists()
        compose.onNodeWithText("Kuakata Sea Beach").assertExists()
        compose.onNodeWithText("Restore").performScrollTo()
        snap("09_recently_deleted")
        compose.onNodeWithText("Restore").performClick()
        waitForText("Recently deleted (0)")
        assertEquals("restore_landmark", api.calls.last { it.action.endsWith("_landmark") && it.action != "create_landmark" }.action)

        tab("Landmarks")
        waitForText("9 of 9")
    }

    @Test
    fun pull_to_refresh_fetches_landmarks_again() {
        startApp()
        tab("Landmarks")
        waitForText("9 of 9")
        val before = api.calls.count { it.action == "get_landmarks" }
        compose.onNodeWithText("Jaflong").performTouchInput { swipeDown(startY = top, endY = top + 800f, durationMillis = 400) }
        pumpUntil { api.calls.count { it.action == "get_landmarks" } > before }
        // Let the refresh finish writing to Room before tearDown closes the database.
        pumpUntil { compose.onAllNodesWithContentDescription("Refresh landmarks").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun details_sheet_closes_safely_when_the_landmark_disappears_from_the_server() {
        startApp()
        tab("Landmarks")
        waitForText("Sajek Valley")
        compose.onNodeWithText("Sajek Valley").performClick()
        waitForText("Visit this landmark")
        api.deactivate(5) // deleted elsewhere while the user is looking at it
        compose.onNodeWithContentDescription("Refresh landmarks").performSemanticsAction(SemanticsActions.OnClick)
        waitForText("That landmark is no longer available")
        assertTrue(gone("Visit this landmark"))
        waitForText("8 of 8")
    }

    @Test
    fun failed_visit_job_shows_error_dialog_and_retry_requeues_it() {
        startApp()
        api.failJobs = true
        tab("Landmarks")
        waitForText("Ahsan Manzil")
        compose.onNodeWithText("Ahsan Manzil").performClick()
        waitForText("Visit this landmark")
        compose.onNodeWithText("Visit this landmark").performClick()
        meetSyncConstraints()
        pumpUntil { visitStatuses() == listOf(VisitStatus.FAILED) }
        waitForText("Visit failed")
        waitForText("landmark not found", substring = true)
        snap("14_visit_failed_dialog")

        api.failJobs = false
        compose.onNodeWithText("Retry").performClick()
        pumpUntil { visitStatuses() == listOf(VisitStatus.QUEUED) }
        meetSyncConstraints()
        pumpUntil { visitStatuses() == listOf(VisitStatus.DONE) }
    }

    @Test
    fun tapping_a_map_marker_opens_the_details_sheet() {
        startApp()
        waitForText("9 landmarks")
        // Sundarbans sits alone in the west of the country, so its pin does not overlap others.
        tapMapPin(21.9497, 89.1833, "15_map_before_marker_tap")
        waitForText("Visit this landmark")
        waitForText("Sundarbans Mangrove Forest")
    }

    @Test
    fun landmarks_at_the_same_spot_open_a_chooser_on_the_map() {
        api.moveTo(4, 21.9497, 89.1833) // Jaflong gets exactly the Sundarbans coordinates
        startApp()
        waitForText("9 landmarks") // still one marker per landmark
        tapMapPin(21.9497, 89.1833, "16_map_same_spot")
        waitForText("2 landmarks here")
        assertTrue("highest score first", top("Jaflong") < top("Sundarbans Mangrove Forest"))
        snap("17_same_spot_chooser")
        compose.onNodeWithText("Jaflong").performClick()
        waitForText("Visit this landmark")
        assertTrue(gone("2 landmarks here"))
        waitForText("Jaflong")
    }

    @Test
    fun minimum_score_filter_stays_after_a_refresh_changes_the_scores() {
        startApp()
        tab("Landmarks")
        waitForText("9 of 9")
        compose.onNodeWithText("Min score").performClick()
        val slider = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(7f) } // highest score: Jaflong 128.37
        waitForText("1 of 9")
        compose.onNodeWithText("Score ≥ 128.37").assertExists()

        // Jaflong drops to 100 on the server. The chosen filter stays, so nothing matches any more.
        api.setScore(4, 100.0)
        compose.onNodeWithContentDescription("Refresh landmarks").performSemanticsAction(SemanticsActions.OnClick)
        waitForText("0 of 9")
        compose.onNodeWithText("Score ≥ 128.37").assertExists()
        compose.onNodeWithText("Nothing matches").assertExists()

        // 67.5 chosen, then that landmark drops to 60: the chip must not silently jump to the next score (100).
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(5f) } // 0, 12.44, 27.69, 48.46, 53.33, 67.5
        waitForText("3 of 9")
        compose.onNodeWithText("Score ≥ 67.5").assertExists()
        api.setScore(1, 60.0)
        compose.onNodeWithContentDescription("Refresh landmarks").performSemanticsAction(SemanticsActions.OnClick)
        waitForText("2 of 9") // Ahsan Manzil 117.09 and Jaflong 100
        compose.onNodeWithText("Score ≥ 67.5").assertExists()

        // The leftmost stop means "no filter", and so does Clear.
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(0f) }
        waitForText("9 of 9")
        compose.onNodeWithText("Min score").assertExists()
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(3f) }
        waitForText("Score ≥ 48.46")
        compose.onNodeWithText("Clear").performClick()
        waitForText("9 of 9")
        compose.onNodeWithText("Min score").assertExists()
    }

    /** Taps the head of the pin drawn at these coordinates. */
    private fun tapMapPin(lat: Double, lon: Double, snapName: String) {
        var map: MapView? = null
        compose.activityRule.scenario.onActivity { map = findMapView(it.window.decorView) }
        val mapView = map!!
        snap(snapName) // osmdroid only hit-tests markers that have been drawn
        val pin = mapView.projection.toPixels(GeoPoint(lat, lon), null)
        val x = pin.x.toFloat()
        val y = pin.y.toFloat() - 20 * context.resources.displayMetrics.density // inside the pin head
        val start = SystemClock.uptimeMillis()
        compose.runOnUiThread {
            mapView.dispatchTouchEvent(MotionEvent.obtain(start, start, MotionEvent.ACTION_DOWN, x, y, 0))
            mapView.dispatchTouchEvent(MotionEvent.obtain(start, start + 40, MotionEvent.ACTION_UP, x, y, 0))
        }
        ShadowLooper.idleMainLooper(600, TimeUnit.MILLISECONDS) // let the single-tap timeout elapse
    }

    private fun findMapView(view: View): MapView? = when (view) {
        is MapView -> view
        is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { findMapView(view.getChildAt(it)) }
        else -> null
    }

    @Test
    fun add_landmark_autofills_gps_validates_and_uploads_multipart() {
        startApp(showApp = false)
        val messenger = UiMessenger()
        val vm = AddLandmarkViewModel(context, container.landmarkRepository, FakeGps, messenger, online) { true }
        compose.setContent { SmartLandmarksTheme { AddViewScreen(vm, messenger, "https://example.invalid/", onRestore = {}) } }

        pumpUntil { vm.state.value.lat == "23.700000" && vm.state.value.lon == "90.400000" } // auto GPS
        compose.onNodeWithText("Add landmark").performScrollTo().performClick()
        waitForText("Enter a title")
        waitForText("Choose or take a photo")
        snap("12_add_validation")

        compose.onNode(hasText("Title")).performTextInput("Test Landmark")
        val photo = File(context.cacheDir, "picked.jpg").apply {
            val bitmap = Bitmap.createBitmap(3000, 2000, Bitmap.Config.ARGB_8888)
            Canvas(bitmap).drawColor(Color.rgb(200, 120, 40))
            outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 100, it) }
        }
        // The Photo Picker hands back a content:// Uri; Robolectric needs the stream registered.
        val picked = Uri.parse("content://media/picker/0/com.android.providers.media.photopicker/media/1000")
        Shadows.shadowOf(context.contentResolver).registerInputStreamSupplier(picked) { FileInputStream(photo) }
        vm.onImageSelected(picked) // what the Photo Picker / camera callback does
        try {
            pumpUntil { vm.state.value.imageFile != null }
        } catch (e: Throwable) {
            throw AssertionError("image not processed; state=${vm.state.value} dialog=${messenger.dialog.value}", e)
        }
        assertTrue(vm.state.value.imageFile!!.length() <= 2 * 1024 * 1024)
        snap("13_add_filled")

        compose.onNodeWithText("Add landmark").performScrollTo().performClick()
        pumpUntil { api.calls.any { it.action == "create_landmark" } }
        pumpUntil { vm.state.value.title.isEmpty() } // form reset after success

        val create = api.calls.first { it.action == "create_landmark" }
        assertTrue(create.contentType, create.contentType.startsWith("multipart/form-data"))
        listOf("name=\"title\"", "Test Landmark", "name=\"lat\"", "23.700000", "name=\"lon\"", "90.400000", "name=\"image\"; filename=")
            .forEach { assertTrue("missing $it", create.body.contains(it)) }
        pumpUntil { runBlocking { container.landmarkRepository.activeLandmarks.first().size } == 10 }
    }
}
