CSE 489: Mobile Application Development
Lab Exam - Smart Geo-Tagged Landmarks (v5)
Android app "Smart Landmarks" (Kotlin, Jetpack Compose)

Student: Arafat Haque Biswas (ID 24241325)


==========================================================================
1. PROJECT OVERVIEW
==========================================================================

Smart Landmarks is an Android app that works with the faculty REST API
(https://labs.anontech.info/cse489/exm3/api.php) to browse, visit, add,
delete and restore geo-tagged landmarks in Bangladesh. Each landmark has
a title, a location (latitude/longitude), an image and an activity-based
score computed by the server.

The app has four bottom-navigation tabs:
  Map        - OpenStreetMap centred on Bangladesh, one marker per landmark,
               coloured by score (red = low, amber = middle, green = high).
  Landmarks  - list with image, title and score; sort by score and filter
               by minimum score.
  Activity   - visit history: landmark name, visit time, distance.
  Add/View   - add a landmark (title, GPS-filled coordinates, photo) and
               view/restore landmarks deleted from the app.

Visiting a landmark is asynchronous on the server. The app sends the
visit, gets a job_id, and polls the job in the background with
WorkManager until the distance is ready. Everything keeps working
offline: data is cached and visits are queued, then synced automatically
when the internet comes back.


==========================================================================
2. FEATURES IMPLEMENTED  (numbers follow the exam's requirement list)
==========================================================================

R1  Landmarks display
    - Fetches get_landmarks and shows title, image and score.
    - Lenient parsing: numbers may arrive as ints, floats or strings,
      fields may be null/missing; bad rows are skipped, never crash.
    - Everything shown comes from the API response. If the server leaves
      out a score or visit count, the app shows "—"; it never fills in a
      made-up value.

R2  Map view
    - osmdroid (OpenStreetMap), no Google Maps key needed.
    - Centred on Bangladesh (23.685 N, 90.356 E, zoom 7) with a
      "centre on Bangladesh" button.
    - One marker per landmark; marker colour follows the score from red
      (lowest) through amber to green (highest), with a legend. Colours go
      by the rank of the real scores, so one extreme score (the server
      gives a visit made from far away a huge negative score) cannot make
      all other markers look the same.
    - Tapping a marker opens a details sheet (image, score, visits,
      average distance, coordinates, Visit and Delete buttons).
    - Some landmarks have exactly the same coordinates, so their markers
      lie on top of each other. Tapping such a spot lists all of them
      (title and score) and any one can be opened. The coordinates are
      never moved.

R3  Visit feature
    - Gets the current GPS position (Fused Location Provider; asks for
      location permission first).
    - Sends visit_landmark (JSON body) and stores the returned job_id.
    - Polls get_job_status in the background (WorkManager, never the UI
      thread) until the job is done or failed. It never expects the
      distance in the visit_landmark response.
    - Shows the distance, exactly as returned in metres, when the job
      completes (Snackbar + Activity tab) and an error dialog with "Retry"
      if it fails.

R4  Landmarks list
    - Each item shows image, title, score (coloured badge) and visit info.
    - Sort by score (highest/lowest first); minimum-score filter whose
      slider steps through the real scores; "X of Y"; pull-to-refresh.
    - The chosen minimum score stays after a refresh, even if that score
      changes or disappears; only the user changes or clears it.

R5  Activity screen
    - Recent visits newest first, each with landmark name, visit date/time
      and distance; status chips Queued / Processing / Done / Failed;
      Retry for failed visits; "Clear finished".

R6  Add landmark
    - Title, latitude, longitude (auto-filled from GPS when the tab opens,
      plus a "Use my current location" button) and an image from the
      Photo Picker or the camera.
    - Input validation (title required, lat -90..90, lon -180..180,
      image required).
    - Photos are rotated by EXIF, resized and re-encoded as JPEG under the
      server's 2 MB limit (this also strips the photo's own GPS metadata).
    - Sent as multipart/form-data (NOT raw JSON), as the server reads the
      image from PHP's $_FILES. Each field is a plain form part: the
      server's firewall rejects parts that carry a
      "Content-Transfer-Encoding" header (Retrofit adds one by default).

R7  Soft delete handling
    - Delete asks for confirmation, calls delete_landmark and hides the
      landmark from the map and list at once; Snackbar "Undo" restores it.
    - Deleted landmarks are listed under Add/View -> Recently deleted with
      a Restore button (restore_landmark).
    - If a landmark disappears on the server while its details are open,
      the sheet closes with a notice instead of crashing.

R8  Offline support
    - Landmarks cached in Room and shown offline; images cached on disk;
      map tiles cached by osmdroid.
    - Visits made offline are queued and synced automatically when the
      connection returns, even after the app is closed or the phone
      restarts.
    - Offline banner shows the number of queued visits.

R9  Error handling
    - Success messages: Snackbar. Errors: dialogs.
    - Invalid/expired key (HTTP 403) -> dialog, plus a red banner on every
      tab ("The server rejected the API key") with a "Change key" button.
      No data is shown in that case. Network errors, server errors (5xx),
      not-found (404) and malformed responses are all handled.

R10 Background job queue
    - One WorkManager worker (VisitSyncWorker) does both jobs: it drains
      the offline visit queue and polls pending jobs. It requires network
      (NetworkType.CONNECTED), retries with exponential backoff, and is
      persisted by WorkManager so it survives app restarts.

Extra
    - In-app API key setting (the key is never hard-coded in source).
    - Light and dark theme.


==========================================================================
3. API USAGE
==========================================================================

Base URL : https://labs.anontech.info/cse489/exm3/api.php
Auth     : every request carries ?key=<student key>, added automatically
           by an OkHttp interceptor (ApiKeyInterceptor).

  Action            Method  Body encoding            Used for
  ----------------  ------  -----------------------  ---------------------
  get_landmarks     GET     -                        list / map / cache
  visit_landmark    POST    application/json         start a visit job
                            {landmark_id,user_lat,user_lon}
  get_job_status    GET     ?job_id=<id>             poll until done
  create_landmark   POST    multipart/form-data      add landmark
                            title, lat, lon, image
  delete_landmark   POST    x-www-form-urlencoded    soft delete (id)
  restore_landmark  POST    x-www-form-urlencoded    undo delete (id)

Visit flow:
  visit_landmark -> {"job_id":42,"status":"pending"}
  get_job_status -> "pending" (poll again every 2 s)
                 -> "done" + distance (metres)   -> visit marked DONE
                 -> "failed" + error              -> visit marked FAILED

Responses are parsed leniently (see ApiParsers.kt). Every result becomes
an ApiResult (Success / Failure(ApiError)), where ApiError is one of
InvalidKey (403), NotFound (404 landmark_not_found / job_not_found),
BadRequest (400/4xx), Server (5xx), Network (no connection) or Unexpected
(not JSON). An {"error": ...} body is treated as an error even with
HTTP 200.

Images: the API returns relative paths (uploads/xxx.jpg). They are
resolved against the base URL and loaded with Coil using a separate HTTP
client, so the key is never sent to image URLs.

Implemented in: app/src/main/java/com/cse489/smartlandmarks/data/remote/


==========================================================================
4. OFFLINE STRATEGY
==========================================================================

Room is the single source of truth: the network writes into Room and the
UI only observes Room (Kotlin Flow).

- Landmarks: each successful get_landmarks replaces the cached active
  list in one transaction. When the network fails, the cache simply stays
  on screen and an offline banner is shown.
- Images: Coil disk cache (150 MB), ignoring server cache headers, so
  images seen once also appear offline. Map tiles: osmdroid tile cache.
- Visits: every visit is first saved in Room as QUEUED, whether online or
  offline, then handed to WorkManager:

      QUEUED --visit_landmark--> PENDING(job_id) --get_job_status--> DONE
         |                          |                           (distance)
         +--400/403/404--> FAILED <-+-- "failed" / job_not_found

  The worker only runs when the device is online, so offline visits wait
  automatically and are sent as soon as connectivity returns. No
  connection or 5xx keeps the visit in its state and returns
  Result.retry() (exponential backoff). Server errors give up after 8
  attempts. The user can Retry a failed visit.
- After a restart, WorkManager re-runs pending work. The app also
  re-schedules the sync on start-up and whenever connectivity returns,
  then refreshes the landmark cache.
- Duplicate visits: the app sends each visit once. A second tap is
  ignored while a visit is being saved, only one sync run works at a
  time, and a visit that already has a job_id is only polled, never sent
  again. One rare case remains. visit_landmark takes only landmark_id,
  user_lat and user_lon, with no request id, so the server cannot tell a
  repeated request from a new one. If the server accepts a visit but the
  reply never arrives (the connection drops at that moment), the visit
  is still QUEUED and is sent again later, and the server may record it
  twice. The app cannot prevent this without a change to the API.
- Creating, deleting and restoring landmarks need a connection; offline
  the app explains this in a dialog instead of failing silently.


==========================================================================
5. ARCHITECTURE USED
==========================================================================

MVVM + Repository, single-activity Jetpack Compose UI, manual dependency
injection (AppContainer).

  UI (Compose screens)  ->  ViewModels (StateFlow)  ->  Repositories
                                                          |        |
                                          Room (cache, queue)    Retrofit API
                                                          ^
                              WorkManager VisitSyncWorker-+

Packages (app/src/main/java/com/cse489/smartlandmarks/):
  domain/           models, score colour scale, sort/filter, formatting
  data/remote/      Retrofit API, key interceptor, lenient parsers,
                    ApiResult/ApiError
  data/local/       Room entities, DAOs, database
  data/repository/  LandmarkRepository, VisitRepository
  data/sync/        VisitSyncWorker, scheduler, worker factory
  data/system/      connectivity, GPS location, image compression
  data/settings/    API key storage
  ui/               app shell (bottom nav, dialogs, snackbars) + one
                    package per tab: map/, list/, activity/, add/

Main libraries: Jetpack Compose (Material 3), Navigation Compose, Room,
WorkManager, Retrofit + OkHttp, kotlinx-serialization, osmdroid, Coil,
Play Services Location.

Security notes: no API key in source code (local.properties is
git-ignored, or the key is entered in the app); HTTPS only in every
build, and the app can only reach the official server; the key is
redacted from logs; backups disabled; no camera/storage permissions
needed (system camera + Photo Picker).


==========================================================================
6. CHALLENGES FACED
==========================================================================

- Asynchronous visits: the distance is not in the visit response. This
  needed a persisted job queue and polling with WorkManager rather than a
  loop or timer, plus care not to send the same visit twice when a run
  is interrupted (section 4 describes the one case the API itself cannot
  prevent).
- One mechanism for two jobs: the same worker drains the offline queue
  and polls jobs, using "append" scheduling so a run in progress is never
  cancelled mid-request.
- Dynamic data: the live server returns ints where floats are documented
  (score 0, avg_distance 0), and create_landmark returns the id as a
  string. All parsing had to be tolerant.
- Uploads: the server reads $_FILES, so create_landmark must be
  multipart/form-data. Images also had to be reliably under 2 MB.
  Coordinates are always written with "." even on devices whose language
  uses a decimal comma.
- Marker colours: the scoring formula differs per student key, so the
  colour scale adapts to the actual range of scores.
- Restore needs to know deleted landmarks, but get_landmarks hides them,
  so the app remembers what it deleted.
- The API key: at first the official server answered every request
  made with my student ID with HTTP 403 "invalid_or_expired_key".
  Read-only checks showed the request format was correct; the faculty
  then fixed the key on the server.
- Uploads blocked by a firewall: the server's nginx returned an HTML
  403 for the app's multipart upload. Requests that could not create
  anything showed the cause (a Content-Transfer-Encoding header that
  Retrofit adds to each part); the parts are now plain form fields.
- Real scores can be extreme (a visit from 218 km away scored
  -27,268), so marker colours and the score filter work by rank.
- Testing without a working key and with little disk space: the logic
  was tested with automated tests that simulate server answers inside
  the tests, and device behaviour (GPS, permission prompt, map tiles,
  camera, offline sync after a force-stop) on an emulator. These found
  real bugs: for example, every photo selection failed at first,
  messages were hidden behind the details sheet, and a location lookup
  could hang. That emulator run used a temporary local copy of the API,
  kept outside the project and deleted afterwards, so it does not count
  as a real-API test; the real-API checks are listed in section 8.


==========================================================================
7. BUILD AND RUN
==========================================================================

Requirements: a recent Android Studio (the project uses Android Gradle
Plugin 9.1 and Gradle 9.3), Android SDK 36, and a device or emulator
running Android 8.0 (API 26) or newer with Google Play services.

JDK: Gradle itself runs on JDK 25 (set in
gradle/gradle-daemon-jvm.properties). If JDK 25 is not installed, Gradle
downloads it automatically on the first build (internet needed). The app
code is compiled for Java 17.

SDK location: Android Studio writes sdk.dir into local.properties when
the project is opened; on the command line, set ANDROID_HOME instead.

API key (the student ID, as the exam says) - either:
  a) add a line to local.properties (never committed):
         CSE489_API_KEY=<student ID>
  b) or enter it in the app (dialog on first launch, or the gear icon).

Build:     ./gradlew :app:assembleDebug
Install:   ./gradlew :app:installDebug
Tests:     ./gradlew :app:testDebugUnitTest
Lint:      ./gradlew :app:lintDebug

Tests (64, JVM, no device needed): API encodings and error mapping
(MockWebServer), lenient parsing, Room DAOs, the sync worker (polling,
offline retry, backoff, failures), real WorkManager constraints, and
Compose UI flows for all four tabs (Robolectric) against a stateful fake
API. One test checks the configured key and is skipped when no key is
set in local.properties, so a fresh clone shows 63 passed, 1 skipped.


==========================================================================
8. VERIFICATION STATUS  (3-4 Dec 2026, real faculty server)
==========================================================================

The faculty fixed the API key on the server on 3 Dec (from about 11:55)
and confirmed that the key is the student ID 24241325. Every request uses
this key and only the official server. All six API actions and all ten
requirements were checked against the REAL official API:

  Verified with real data (Android emulator + official server):
  - Landmarks: real landmarks (9 on 3 Dec, 54 on 4 Dec) with titles,
    images, scores, coordinates on the map, in the list and in the
    details screen. A landmark sent without a title or coordinates is
    shown as "Untitled landmark #id" in the list and left off the map.
  - Sorting by score and filtering by minimum score.
  - GPS: location permission prompt, position used for visits and for
    the Add form.
  - Visit: visit_landmark -> job_id -> get_job_status polled in the
    background until done -> distance shown (jobs 4 and 5).
  - Offline: real landmarks shown from the cache with no internet; a
    visit made offline was sent by WorkManager automatically when the
    connection returned, then polled until done.
  - Server unreachable: when the server refused connections, the app did
    not crash and kept showing the cached real landmarks.
  - Add landmark (4 Dec): title, GPS position filled automatically and a
    camera photo were uploaded from the app (multipart/form-data). The
    server created landmark #93 "Test - CSE489 app upload" and serves its
    image; it appears in the list and on the map.
  - Delete and restore (4 Dec, test landmark #18 "Test - CSE489 check"):
    after Delete it disappeared from the map and the list and was listed
    under "Recently deleted"; after Restore it was back in both, with its
    visits and score unchanged.

  Found on the real server and fixed:
  - Adding a landmark from the app was blocked by the server's firewall
    (HTTP 403 HTML page). Cause found and fixed (see section 6); the
    fixed app upload works (landmark #93 above).

  Test data left on the server (created on purpose, with permission):
  landmarks #18 and #93, and two test visits from 3 Dec.

  Automated tests (4 Dec, 15:57, before the fixes below): 61 pass (they
  simulate server answers inside the tests; none of that code is in the
  app). Android Lint: 0 errors (1 cosmetic warning). Debug and release
  builds succeed. The built APKs contain only the official server
  address and no test or sample data. Not yet tried on a physical phone.

  Small fixes after the final check (4 Dec, evening):
  A last review (real server data saved earlier that day, plus
  simulated changes) found these problems, and they are now fixed:
  - The minimum-score filter could clear itself, or change its value,
    after a refresh when the chosen score changed or disappeared. The
    chosen value now stays until the user changes or clears it.
  - Several real landmarks have exactly the same coordinates, so their
    markers hid each other. Tapping that spot now lists all of them.
  - A score just below zero (such as -0.004) could be shown as "-0".
    It is now shown as "0".
  - An out-of-date code comment about a local test server was fixed.
  The rare duplicate-visit case that the API cannot prevent is explained
  in section 4.
  After the fixes: 64 automated tests pass. Three of them are new and
  fail on the old code. Android Lint shows 0 errors (1 cosmetic
  warning), and the debug and release builds succeed. The official
  server could not be reached from this network that evening, so these
  fixes were checked only with automated tests, not on the emulator or
  the real server.
