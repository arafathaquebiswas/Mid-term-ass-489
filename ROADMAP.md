# ROADMAP — CSE 489 Lab Exam: Smart Geo-Tagged Landmarks (v5)

Living plan for building the Android app described in `CSE_489_Lab_Exam_v5.pdf`
against the API documented in `API_Reference.html`.
A task is ticked **only after it has been implemented and verified**; the
verification evidence is noted next to it.

Legend: `[ ]` pending · `[x]` done and verified · `[~]` in progress · `[!]` blocked (see Blockers log)

> **Status (4 Dec 2026, 16:00): every requirement is verified against the official server with key
> `24241325`** (faculty-confirmed). Today, from the app on the emulator: one real upload (landmark
> **#93** "Test - CSE489 app upload", image stored and served), **delete** of test landmark #18
> (gone from server, list and map; shown under Recently deleted) and **restore** of #18 (back in all
> three, statistics unchanged). Clean build, **61/61 tests**, lint 0 errors, debug + release APKs.
> No visits were sent today. Only the student's submission steps remain (Phase 14).
> **3 Dec, ~12:13 → 4 Dec:** the server refused this Mac's connections, while an external checker
> reached it from Germany, Ukraine and the USA (18:19) — refused only for that network address
> (most likely a firewall block), not a key problem and not a server outage. On 4 Dec the Mac was on a different network and connected normally.
> **3 Dec, 11:55–12:20:** after the faculty fixed the key, verified with real data: landmarks/images/
> scores, map, sorting, filtering, GPS, an online visit with job polling, an offline visit synced by
> WorkManager, offline cache; the app's upload was found blocked by the server's firewall and fixed.

## Verification status — four separate levels

| Level | What it means | Result |
|---|---|---|
| **A. Implemented** | Code for the requirement exists in `app/src/main` and talks only to `https://labs.anontech.info/cse489/exm3/api.php`. | ✅ all 10 requirements + 4 tabs |
| **B. Automated tests** | 61 JVM/Robolectric tests. Server answers are **simulated inside the tests** (MockWebServer / request capture); nothing in `app/src/test` is packaged into the app. | ✅ 61/61 green (re-run 4 Dec, 15:57) |
| **C. Emulator** | App run on an Android 14 emulator. Earlier run (10:17–10:26) used a **local test copy of the API** for the flows that need a working key — that copy is now deleted and the app can no longer reach anything but the official server. Later runs (3 Dec from 11:21; 4 Dec 15:45–15:56) used the **official server** with real data. | ✅ device behaviour (GPS, permission prompt, tiles, camera, offline/force-stop sync, key-rejected screen) and every data flow with **real data** (Phase 16) — not yet on the student's physical phone |
| **D. Real faculty API** | The app (and a few direct requests) against the official server with key `24241325`. Writes only with the student's permission. | Before ~11:55 on 3 Dec: every request → 403 (key not on roster). After the faculty fix: ✅ get_landmarks, ✅ get_job_status, ✅ visit_landmark (online + offline-queued via WorkManager), ✅ images, ✅ create_landmark from the app (4 Dec, after the firewall fix), ✅ delete_landmark, ✅ restore_landmark (4 Dec). **All six endpoints verified.** |

Writes sent to the real server (all with the student's permission):
- 3 Dec: 2 visits (one went to the wrong landmark — see log), 2 create attempts from the app (both
  refused by the firewall, nothing created), 1 create via curl (landmark #18 "Test - CSE489 check").
- 4 Dec: 1 create from the app (#93 "Test - CSE489 app upload"), 1 delete of #18, 1 restore of #18.
  No visits.

---

## 0. Analysis summary

Student: Arafat Haque Biswas · ID 24241325 — **the faculty has officially confirmed that the API key is the student ID `24241325`** (3 Dec 2026). It is used for every request and stored only in git-ignored `local.properties`; the app uses no other key and no other backend.

### 0.1 What was provided

| Input | What it actually is |
|---|---|
| `CSE_489_Lab_Exam_v5.pdf` (6 pages) | The exam specification: 10 core functional requirements, UI requirement (bottom nav, 4 tabs), submission structure, README contents, deadline **4 Dec 2026, midnight**. |
| `API_Reference.html` (1.2 MB) | A self-contained **Redoc** page (bundled Redoc JS + an embedded OpenAPI 3.0.3 spec, "CSE 489 — Smart Geo-Tagged Landmarks API" v5.0.0). It is **API documentation, not app source code.** |

### 0.2 Gap analysis — existing implementation vs. requirements

**There is no existing application code.** The working directory contains only the
two documents above: no Gradle project, no Kotlin/Java sources, no Git repository.
"Preserve existing working functionality" therefore applies only to the inputs
themselves (they are left untouched), and every requirement below is a **missing
feature** that must be built from scratch.

### 0.3 Facts extracted from the OpenAPI spec that the PDF does not state

These change the implementation and are easy to miss:

1. Base URL `https://labs.anontech.info/cse489/exm3/api.php`; routing by `action` query param; `key` query param on **every** request.
2. Invalid/missing key → **HTTP 403** `{"error":"invalid_or_expired_key"}` on every endpoint. Verified live: also returned for unknown actions (key is checked first).
3. `get_landmarks` returns only **active** landmarks; fields `id, title, lat, lon, image, is_active, visit_count, avg_distance, score`. `image` is a **relative path** (`uploads/…jpg`) to prefix with `https://labs.anontech.info/cse489/exm3/`. Verified live: `avg_distance`/`score` arrive as plain ints (`0`), so parsing must accept ints, floats **and** numeric strings.
4. `visit_landmark`: **JSON** body `{landmark_id, user_lat, user_lon}` → `{"job_id":42,"status":"pending"}`; `404 landmark_not_found`; `400` on missing fields.
5. `get_job_status&job_id=…` → `pending` | `done` (+`distance`, metres) | **`failed` (+`error`)** — the `failed` state is only in the HTML spec, not the PDF. `404 job_not_found` for unknown/foreign jobs.
6. `create_landmark`: **`multipart/form-data`** with `title`, `lat`, `lon`, optional `image` (jpeg/png/webp, **max 2 MB**) → `{"id":"11"}` (**id is a string**).
7. `delete_landmark` / `restore_landmark`: **`application/x-www-form-urlencoded`** body `id=<int>` → `{"status":"deleted"}` / `{"status":"restored"}`. Since `get_landmarks` hides deleted rows, the app must remember deleted ids locally to offer *Restore*.
8. The spec explicitly requires the polling to be done with **WorkManager**, not a blocking loop.

### 0.4 Requirements traceability matrix

| # | Requirement (PDF) | Roadmap tasks | Verified by |
|---|---|---|---|
| R1 | Landmarks display: fetch, show title/image/score, handle dynamic data | 2.x, 3.x, 6.x | ✅ ApiParsersTest, LandmarkRemoteDataSourceTest, AppUiTest list + screenshots 02/04 |
| R2 | Map: all landmarks, centred on Bangladesh, marker per landmark, details on click, colour by score | 7.x | ✅ DomainLogicTest colours, screenshot 01, marker-tap UI test (live tiles: device) |
| R3 | Visit: GPS → `visit_landmark` → `job_id` → background poll `get_job_status` → show distance + success/failure | 4.x, 8.x | ✅ VisitSyncWorkerTest, visit + failed-visit UI tests (real GPS/permission prompt: device) |
| R4 | List: title/score/image; sort by score; filter by min score | 6.x | ✅ DomainLogicTest + AppUiTest sort/filter, screenshots 02/03 |
| R5 | Activity: recent visits with landmark name, visit time, distance | 9.x | ✅ DaoTest ordering, screenshots 06/07 |
| R6 | Add: title, lat/lon, image; auto-fetch GPS; multipart/form-data | 2.x, 10.x | ✅ multipart tests (unit + UI), validation screenshot 12 (system picker/camera: device) |
| R7 | Soft delete: deleted not in list; no crash if data changes | 3.x, 6.x, 10.x | ✅ DaoTest, soft-delete + sheet-closing UI tests |
| R8 | Offline: cache, show offline, queue visits, sync when online | 3.x, 4.x, 11.x | ✅ offline UI test (screens 06→07), SyncSchedulingTest, worker retry tests |
| R9 | Errors: success via Toast/Snackbar, errors via dialogs, graceful API failures | 5.x and every feature | ✅ SettingsFlowTest (403), failed-visit dialog, error mapping tests |
| R10 | WorkManager: poll pending jobs + drain offline queue with retry/backoff, survive restarts | 4.x | ✅ VisitSyncWorkerTest (resume without re-send), SyncSchedulingTest (constraint + EXPONENTIAL backoff) |
| UI | Bottom Navigation with 4 tabs: Map, Landmarks, Activity, Add/View | 5.x | ✅ AppUiTest label assertions, every screenshot |
| SUB | Structure `app/`, `Ai_usage.txt`, `README.txt` (6 required sections); no build folder | 1.x, 12.x | ✅ file check (12.3); git/GitHub steps are the student's (Phase 14) |

### 0.5 Architecture decisions

| Concern | Choice | Why |
|---|---|---|
| Language/UI | Kotlin + Jetpack Compose (Material 3) | Modern, single-activity, less boilerplate |
| Architecture | MVVM + Repository; **Room as single source of truth**; UI observes `Flow`s; workers write to Room | Recommended in the PDF tip; makes offline + background work natural |
| Networking | Retrofit + OkHttp; key added by an interceptor; responses parsed leniently with kotlinx-serialization `JsonElement` | Tolerates int/float/string numbers, nulls, extra/missing fields → "handle dynamic data", "must not crash" |
| Map | **osmdroid (OpenStreetMap)** | Listed in the PDF resources; needs **no Google Maps API key/billing**; tiles are cached on disk for offline viewing |
| Images | Coil (disk + memory cache) with a key-free OkHttp client | Cached images still show offline; no key leaks into image URLs |
| Location | Fused Location Provider (`getCurrentLocation`, fallback `lastLocation`) | PDF resource #7 |
| Image input | Android Photo Picker + system camera (`TakePicture` via `FileProvider`) | PDF resources #5/#6; no CAMERA/storage permission needed |
| Background | **One** `VisitSyncWorker` (CoroutineWorker), unique work, `NetworkType.CONNECTED`, exponential backoff | Single mechanism for R8 + R10 as the PDF suggests |
| DI | Manual `AppContainer` in `Application` | Avoids Hilt/kapt build complexity for an exam-sized app |
| Toolchain | AGP 9.1.1 (built-in Kotlin), Kotlin 2.2.10, KSP 2.3.5, Gradle 9.3.1, compileSdk 36, minSdk 26, JDK 17 | Same set already proven on this machine (cached), avoids version drift |

### 0.6 Visit state machine (core of R3/R8/R10)

```
user taps Visit ──► GPS fix ──► Room: VisitEntity(status=QUEUED) ──► enqueue VisitSyncWorker
                                                                        │ (waits for network)
   QUEUED ──visit_landmark 200──► PENDING(job_id) ──get_job_status "done"──► DONE(distance)
     │                               │        └──"pending"──► poll again (2 s, bounded), then retry w/ backoff
     │ 4xx (400/403/404)             │ "failed" / 404 job_not_found
     ▼                               ▼
   FAILED(error) ◄───────────────────┘          IOException / 5xx → stay in state, Result.retry()
   (user can tap Retry → QUEUED)
```

---

## Phase 1 — Project scaffolding

- [x] **1.1 Gradle project** — `settings.gradle.kts`, root `build.gradle.kts`, `gradle/libs.versions.toml`, `gradle.properties`, Gradle wrapper 9.3.1, `app/build.gradle.kts`. — ✅ *`./gradlew :app:assembleDebug` OK, 0 Kotlin warnings*
- [x] **1.2 Configuration without hard-coding secrets** — `CSE489_API_KEY` read from `local.properties` → `BuildConfig.DEFAULT_API_KEY`; key also editable at runtime in Settings (stored in app-private SharedPreferences). `BuildConfig.API_BASE_URL` is the official server in **every** build type (the earlier debug-only `CSE489_BASE_URL` override was removed in Phase 15). — ✅ *generated BuildConfig (debug + release): `https://labs.anontech.info/cse489/exm3/`, key `24241325`*
  - Security: `local.properties` is git-ignored.
- [x] **1.3 Manifest** — `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION`; `FileProvider` for camera captures; `Application` class; `allowBackup=false`. — ✅ *merged manifest builds; permissions + FileProvider + WorkManager initializer removal*
- [x] **1.4 Network security** — cleartext disabled in **all** builds (the debug-only exception for `10.0.2.2`/`localhost` was removed in Phase 15). — ✅ *both APKs: `cleartextTrafficPermitted=false`, no domain exceptions*
- [x] **1.5 `.gitignore`** — `build/`, `.gradle/`, `local.properties`, `.idea/`, `*.apk`, keystores (satisfies "app/ without Build folder"). — ✅ *file present*
- [x] **1.6 Verify** — `./gradlew :app:assembleDebug` succeeds. — ✅ *`./gradlew :app:assembleDebug` OK, 0 Kotlin warnings*

## Phase 2 — API layer (Retrofit) — *PDF tip: API integration first*

- [x] **2.1 `LandmarkApi` Retrofit interface** — all 6 endpoints with correct encodings: GET landmarks; POST JSON visit; GET job status; POST **multipart** create; POST **form-urlencoded** delete/restore. — ✅ *LandmarkRemoteDataSourceTest (10 tests) + ApiParsersTest (7 tests) green*
- [x] **2.2 `ApiKeyInterceptor`** — appends `key` query param to every request from the current settings value. — ✅ *LandmarkRemoteDataSourceTest (10 tests) + ApiParsersTest (7 tests) green*
- [x] **2.3 Lenient parsing (`ApiParsers`)** — number/strings/nulls tolerant; drops rows without a valid id/coords; filters `is_active == 0`; never throws on unexpected shapes. — ✅ *LandmarkRemoteDataSourceTest (10 tests) + ApiParsersTest (7 tests) green*
- [x] **2.4 Error model (`ApiResult` / `ApiError`)** — `InvalidKey` (403), `NotFound` (404 + server code), `BadRequest` (400), `Server` (5xx), `Network` (IOException), `Unexpected`; maps `{"error":…}` bodies even on HTTP 200. — ✅ *LandmarkRemoteDataSourceTest (10 tests) + ApiParsersTest (7 tests) green*
- [x] **2.5 Tests** — JVM unit tests with MockWebServer: request method/encoding/params for each endpoint, multipart part names, 403/404/500 mapping, lenient parsing cases. — ✅ *LandmarkRemoteDataSourceTest (10 tests) + ApiParsersTest (7 tests) green*
  - Security: no logging of the key in release (HTTP logging only in debug, with the `key` param redacted).

## Phase 3 — Local persistence (Room)

- [x] **3.1 Entities** — `LandmarkEntity` (incl. `isActive`, `deletedAt`), `VisitEntity` (local id, landmark id + **title snapshot**, user lat/lon, created time, status, job id, distance, error, attempts). — ✅ *DaoTest (5 Robolectric tests) green*
- [x] **3.2 DAOs** — observe active landmarks; observe by id; transactional `replaceActive(serverList)` that upserts server rows and drops active rows missing from the server (keeps locally soft-deleted rows for Restore); visit queue queries (`QUEUED`, `PENDING`), history ordered by time. — ✅ *DaoTest (5 Robolectric tests) green*
- [x] **3.3 Tests** — Robolectric in-memory DB: replace semantics, soft-deleted rows hidden from list, visit ordering/status queries. — ✅ *DaoTest (5 Robolectric tests) green*

## Phase 4 — Repository + background job queue (R3, R8, R10)

- [x] **4.1 `LandmarkRepository`** — `landmarks` Flow from Room; `refresh()` (network → Room, errors surfaced, cache kept); `create()`, `delete()`, `restore()`. — ✅ *exercised by VisitSyncWorkerTest (refresh after completion) and DaoTest semantics*
- [x] **4.2 `VisitRepository`** — `queueVisit()` writes `QUEUED` row then schedules sync; `retry(visitId)`; history Flow. — ✅ *SyncSchedulingTest: queueVisit → QUEUED row + unique work enqueued*
- [x] **4.3 `VisitSyncWorker`** — submits queued visits, polls pending jobs every 2 s (bounded per run), updates Room, refreshes landmark scores after completions, returns `retry()` on network/server errors (exponential backoff) — no Thread/timer loops. — ✅ *VisitSyncWorkerTest (6 tests): pending→pending→done, offline retry, 503 backoff, 403, failed/404 jobs, resume after restart without re-sending*
- [x] **4.4 `SyncScheduler`** — unique work `visit-sync`, `NetworkType.CONNECTED`, `APPEND_OR_REPLACE`, exponential backoff; `ensureScheduled()` on app start if anything is outstanding (survives restarts). — ✅ *SyncSchedulingTest: work ENQUEUED while offline (NetworkType.CONNECTED), SUCCEEDED once constraint met; EXPONENTIAL backoff*
- [x] **4.5 Tests** — Robolectric + `TestListenableWorkerBuilder` + MockWebServer: happy path (queued → pending → done + distance), `failed` job, 404 job, 403, network error → `retry()` with state preserved. — ✅ *39/39 unit + Robolectric tests green (`./gradlew :app:testDebugUnitTest`)*

## Phase 5 — UI shell

- [x] **5.1 Theme + `MainActivity`** — Material 3, edge-to-edge. — ✅ *all screens render under Robolectric native graphics (screenshots in app/build/ui-screens)*
- [x] **5.2 Bottom Navigation with exactly 4 tabs: Map, Landmarks, Activity, Add/View** (Navigation Compose, state saved per tab). — ✅ *AppUiTest asserts the 4 labels Map/Landmarks/Activity/Add/View and navigates all of them*
- [x] **5.3 App-level feedback** — Snackbar host for success; `AlertDialog` for errors; offline banner (ConnectivityManager callback); pending-sync indicator. — ✅ *snackbars (visit sent/queued/recorded, delete+Undo), error dialogs (invalid key, visit failed), offline banner — AppUiTest*
- [x] **5.4 Settings dialog** — set/change API key (student ID); changing key clears the landmark cache and refreshes. Prompt shown automatically when no key is configured or the server answers 403. — ✅ *SettingsFlowTest: first launch asks for key and sends none without it; 403 → "Open settings"; toolbar icon*

## Phase 6 — Landmarks list (R1, R4, R7)

- [x] **6.1 List items** — image (Coil, placeholder/error state), title, score badge coloured by score, visit count. — ✅ *screenshot 02; image via Coil (sheet screenshot 04)*
- [x] **6.2 Sort by score** (high→low / low→high) and **filter by minimum score** (slider bounded by data range); pure functions unit-tested. — ✅ *DomainLogicTest + AppUiTest (High→Low / Low→High order; min 60 → "Showing 3 of 9"); list now scrolls to top on change (bug found by the test)*
- [x] **6.3 Pull-to-refresh + empty/loading/error states**; cached data shown when refresh fails. — ✅ *pull_to_refresh test triggers get_landmarks; cached list stays visible offline*
- [x] **6.4 Detail bottom sheet** (shared with the map) — image, title, score, visits, avg distance, coordinates, **Visit** and **Delete** actions; closes gracefully if the landmark disappears. — ✅ *screenshot 04; sheet closes with a notice when the landmark is deleted server-side (no crash)*
- [x] **6.5 Soft delete** — confirm dialog → `delete_landmark` → hidden locally → Snackbar with **Undo** (`restore_landmark`). — ✅ *delete is form-urlencoded id=9, list 9→8, Undo snackbar, restore → 9 again*

## Phase 7 — Map view (R2)

- [x] **7.1 osmdroid `MapView` in Compose** — user agent set, multi-touch zoom, tile disk cache. — ✅ *live OpenStreetMap tiles verified on emulator (Bangladesh, 9 coloured pins)*
- [x] **7.2 Centred on Bangladesh** (≈23.685 N, 90.356 E, zoom ≈7). — ✅ *all 9 seeded landmarks inside the initial viewport at zoom 7 (screenshot 01)*
- [x] **7.3 One marker per landmark**; markers rebuilt when data changes. — ✅ *legend reports "9 landmarks on map"*
- [x] **7.4 Marker colour reflects score** — continuous red → amber → green scale on `[min(0, minScore), maxScore]`; legend on map; unit-tested. — ✅ *DomainLogicTest (red/amber/green channels) + screenshot 01*
- [x] **7.5 Marker click → details sheet** (same as 6.4, including Visit). — ✅ *tapping_a_map_marker test opens the Sundarbans sheet*

## Phase 8 — Visit feature (R3)

- [x] **8.1 Location permission flow** — request fine/coarse; denial → explanatory dialog. — ✅ *verified on emulator: system prompt "Allow Smart Landmarks to access this device's location?" → While using the app → visit continued*
- [x] **8.2 Current GPS fix** — `getCurrentLocation(HIGH_ACCURACY)` with timeout, fallback `lastLocation`; failure → dialog. — ✅ *verified on emulator: real fix (23.6999983, 90.4) sent in visit_landmark. Device run also exposed a hang in the lastLocation fallback → now time-boxed + platform last-known fallback (LocationProviderTest)*
- [x] **8.3 Queue + schedule** — `VisitRepository.queueVisit()`; Snackbar "sending…" or "offline – queued". — ✅ *visit + offline UI tests (QUEUED row, unique work, "sent"/"queued" snackbars)*
- [x] **8.4 Result feedback** — app observes the visit row; on `DONE` shows the **distance** (Snackbar + in Activity); on `FAILED` shows an error dialog with the reason. — ✅ *"recorded — distance 812.35 m" snackbar + Activity row; failed job → "Visit failed" dialog with Retry*

## Phase 9 — Activity screen (R5)

- [x] **9.1 Recent visits** — landmark name, visit time (local date/time), distance (or status chip: Queued / Waiting for server / Failed + reason). — ✅ *screenshots 06/07: name, "Visited 3 Dec 2026, 9:53 AM", "Distance: 812.35 m", status chips*
- [x] **9.2 Retry failed visits**; empty state. — ✅ *Retry → QUEUED → DONE (UI test); "No visits yet" empty state*

## Phase 10 — Add/View screen (R6, R7)

- [x] **10.1 Form** — title, latitude, longitude, image; validation (non-empty title, lat ∈ [-90,90], lon ∈ [-180,180], image chosen). — ✅ *validation errors shown (screenshot 12) + LandmarkFormValidator unit test*
- [x] **10.2 Auto-fetch GPS** into lat/lon when the tab opens (permission-aware) + "Use my location" button. — ✅ *tab opening fills 23.700000 / 90.400000 from the location source (real GPS: see 8.2)*
- [x] **10.3 Image** — Photo Picker and camera; EXIF-aware downscale + JPEG re-encode to **≤ 2 MB** off the main thread. — ✅ *3000×2000 photo → JPEG ≤ 2 MB under Robolectric; found & fixed a bug where every pick failed ("Cannot open the selected image"); system picker/camera UI needs a device*
- [x] **10.4 Upload** as **multipart/form-data** (`title`, `lat`, `lon`, `image`) → success Snackbar with new id → refresh → form reset; errors → dialog. — ✅ *multipart/form-data with title, lat, lon, image parts; form resets; list grows to 10*
- [x] **10.5 "View" section** — recently deleted landmarks with **Restore**; link to the faculty's online viewer. — ✅ *Recently deleted (1) → Restore → (0) (UI test)*

## Phase 11 — Offline support end-to-end (R8) & robustness

- [x] **11.1 Cached data displayed offline** (list, map markers, images, activity). — ✅ *list stays populated while offline (UI test); images use Coil disk cache ignoring cache headers*
- [x] **11.2 Visits queued offline**, auto-synced on reconnect, including after app restart. — ✅ *offline UI test + SyncSchedulingTest (held by NetworkType.CONNECTED, drained on reconnect) + worker resume test*
- [x] **11.3 Data-change robustness** — landmark deleted elsewhere / detail open / malformed payload: no crash. — ✅ *malformed/partial JSON tests + sheet-closing test*
- [x] **11.4 Emulator run of device behaviour** — ✅ *Pixel 8 emulator, Android 14, **with a local test copy of the API** (because the real key is rejected): map tiles, permission prompt, real GPS → visit → job polling → distance, Activity, offline queue → force-stop → reconnect → sent exactly once, camera capture, form validation. ⚠ The landmarks/scores/distances seen in that run were **test data**, so this is NOT real-API verification. The test copy has since been deleted (Phase 15).*

- [x] **11.5 Real-API end-to-end run** — ✅ *see Phase 16: reads, visits and offline sync (3 Dec); upload, delete and restore from the app (4 Dec) — all with real data and key `24241325`*
- [x] **11.6 UI simplification** (user request: friendly, not overloaded) — ✅ *one compact list toolbar (sort toggle + "Min score" chip that reveals the slider), shorter messages and banner, no technical text, smaller photo area, quieter Delete; details sheet closes after Visit so messages are visible*

## Phase 12 — Documentation & submission structure

- [x] **12.1 `README.txt`** — Project Overview, Features Implemented, API Usage, Offline Strategy, Architecture Used, Challenges Faced (+ build/run instructions). — ✅ *all six required sections + build/run/test instructions*
- [x] **12.2 `Ai_usage.txt`** — truthful draft of how AI was used; **the student must review and complete it**. — ✅ *factual draft written; sections 5–6 left for the student to complete*
- [x] **12.3 Structure check** — `app/`, `Ai_usage.txt`, `README.txt` at root; no `build/` folders in what gets committed. — ✅ *root has app/, Ai_usage.txt, README.txt; .gitignore excludes build/, .gradle/, .kotlin/, local.properties*

## Phase 13 — Final review against the PDF

- [x] **13.1** Re-walk every PDF bullet against the running app and tests; fill the "Verified by" column with evidence. — ✅ *see "Final review against the PDF" below*
- [x] **13.2** Full test suite + lint + clean builds. — ✅ *final run 4 Dec 2026 15:57–15:58 (clean, no build cache, tests and lint analysis forced to re-run): 61/61 tests green, lint 0 errors (1 cosmetic ObsoleteSdkInt warning kept: `mipmap-anydpi-v26` folder name), assembleDebug + assembleRelease OK, both wired to the official URL*
- [x] **13.3** PDF re-read on 4 Dec 2026 (all 6 pages) and every functional + UI requirement re-checked — ✅ *see the table "Final review against the PDF"*

## Phase 15 — Real-data audit (user request, 2026-12-03)

- [x] **15.1 Every request uses the official endpoint** — ✅ *`OfficialEndpointTest`: all six operations (get_landmarks GET, visit_landmark POST, get_job_status GET, create_landmark POST, delete_landmark POST, restore_landmark POST) go to `https://labs.anontech.info/cse489/exm3/api.php` — captured inside the real OkHttp chain, nothing sent; BuildConfig (debug + release) and the app container point at the official URL; app log on emulator: `--> GET https://labs.anontech.info/cse489/exm3/api.php?action=get_landmarks&key=<redacted>`*
- [x] **15.2 Key `24241325` on every request** — ✅ *`BuildConfig.DEFAULT_API_KEY = "24241325"` (from git-ignored local.properties); `OfficialEndpointTest` asserts `key=24241325` on all six requests; `ApiKeyInterceptor` adds it to every call*
- [x] **15.3 Diagnose the 403 (read-only)** — ✅ *10 read-only probes: the app's exact URL, swapped parameter order, the app's User-Agent, get_job_status, header-based keys — all 403; no key / nonsense key give the identical 403; http→301 to https. The API reference says keys are "validated against the current semester's roster" and 403 means "missing, mistyped, or belongs to a previous semester". **Conclusion: request format is correct; the server's roster does not accept `24241325`.** Only the faculty can fix this.*
- [x] **15.4 Remove test hooks from the application** — ✅ *removed: `CSE489_BASE_URL` override, debug `network_security_config` (cleartext to 10.0.2.2/localhost), `ui-test-manifest` (test activity in debug builds — replaced by a Robolectric-only rule), unused `ui-tooling` (PreviewActivity); local test copy of the API deleted from the scratchpad*
- [x] **15.5 No invented values** — ✅ *a missing `score` / `visit_count` is kept as unknown and shown as "—" (grey marker/badge, sorted last, excluded by the score filter) instead of 0; a missing title shows "Untitled landmark #id"; DB version 2 discards any cache built before; tests added*
- [x] **15.6 Rejected key → clear error, no data** — ✅ *dialog + persistent banner "The server rejected the API key (invalid_or_expired_key)" with "Change key" + list message "Can't load landmarks"; verified against the **real server** on the emulator (screens show 0 landmarks, nothing else); `SettingsFlowTest` asserts no landmarks appear*
- [x] **15.7 APK audit** — ✅ *debug + release APKs: no test/mock classes of ours, no MockWebServer/JUnit/Robolectric code, no `10.0.2.2` / `:8489` / test key strings; activities = MainActivity + Play Services' GoogleApiActivity only. Two `http://localhost` strings exist inside the **osmdroid library's** list of optional tile servers — not used by the app.*
- [x] **15.8 Real-API verification of data flows** — ✅ *done after the faculty fixed the key — see Phase 16 (all data flows, including upload and delete/restore, verified by 4 Dec)*

## Phase 16 — Real-API verification after the faculty fixed the key (3 Dec 2026, 11:55–12:20; 4 Dec 2026, 15:41–15:58)

- [x] **16.1 Key accepted** — ✅ *`get_landmarks` → HTTP 200, 9 real landmarks; `get_job_status` (unknown id) → documented 404 `job_not_found`; real image `uploads/1796202261_7647.jpg` → 200 image/jpeg*
- [x] **16.2 Real landmarks in the app** — ✅ *emulator, official server: map "9 landmarks" with real positions; list with real titles, images, scores (8, 7.98, 0…); details sheet with real image + coordinates (Ahsan Manzil 23.708600, 90.406600); app log `<-- 200 …get_landmarks`*
- [x] **16.3 Sorting / filtering on real data** — ✅ *"Lowest score first" reorders; filter "Score ≥ 7.98 → 2 of 9"*
- [x] **16.4 GPS** — ✅ *Add form auto-filled 23.718900 / 90.388198 from the emulator GPS (the time-boxed location fix works on device)*
- [x] **16.5 Offline cache of real data** — ✅ *airplane mode + force-stop + relaunch → all 9 real landmarks shown from cache with "You're offline · showing saved data"*
- [x] **16.6 Online visit + async job polling** — ✅ *`POST visit_landmark` → job 4 → `get_job_status` polled until done → distance 218,209.58 m shown → landmarks refreshed. ⚠ Went to **Ratargul** instead of the approved Sundarbans (helper mis-tap — see log).*
- [x] **16.7 Offline-queued visit + WorkManager sync** — ✅ *queued in airplane mode (DB checked before sending: Sundarbans, 21.9496983 / 89.1833); reconnect 12:07:52 → VisitSyncWorker started 12:07:54 → job 5 → polled every 2 s → done, 0.19 m → "Visit recorded · 0.19 m from Sundarbans Mangrove Forest"*
- [x] **16.8 Upload bug found on the real server and fixed** — ✅ *the app's `create_landmark` got HTTP 403 twice. Probes with an invalid key (cannot create anything) showed the cause: Retrofit's `@Part("name") RequestBody` adds `Content-Transfer-Encoding: binary` to each part and the server's **nginx firewall** answers such uploads with an HTML 403. The identical upload without that header succeeded via curl (`{"id":"18"}`, the one approved test landmark). Fix: all fields sent as plain `MultipartBody.Part.createFormData(...)`; a unit test forbids the header. Also fixed: any 403 that is not the documented `invalid_or_expired_key` JSON is no longer shown as "Invalid API key".*
- [x] **16.9 Fixed upload from the app on the real server** — ✅ *4 Dec 15:48, approved, key `24241325`. Add/View: title "Test - CSE489 app upload", GPS auto-filled 23.810300 / 90.412498 (emulator location), photo from the system camera (emulator test scene). App log: `--> POST …action=create_landmark&key=<redacted> (25862-byte body)` → `<-- 200` (956 ms), then the automatic `get_landmarks` → 200. Read-only check: server list 53 → 54, new **#93** (23.8103, 90.412498, `uploads/0149e7249f38a0c3ec2b533b02a28377.jpg`, score 0, 0 visits); the image URL returns 200 image/jpeg, 1200×1600, 25,276 bytes (re-encoded by the app, < 2 MB). Shown in the app list with its photo ("54 of 54") and on the map ("53 landmarks" — #74 has no coordinates). The firewall fix (16.8) is confirmed.*
- [x] **16.10 Delete + restore of test landmark #18 "Test - CSE489 check" on the real server** — ✅ *4 Dec, approved. Before each write the id and title were checked: server list (only row with that title is id 18), map marker sheet (title, 23.718900 / 90.388198, score −621,203.36, 5 visits), confirm dialog ("“Test - CSE489 check” will be hidden…"). **Delete 15:51:** `POST delete_landmark` (5-byte body `id=18`) → 200; snackbar "Deleted “Test - CSE489 check”" (Undo not used); map 53 → 52 with the Lalbagh marker gone; list "53 of 53" without it; Add/View "Recently deleted (1)"; app DB `isActive=0`; server: only #18 gone (54 → 53). **Restore 15:54** (Restore button of that row): `POST restore_landmark` (`id=18`) → 200 → refresh 200; "Restored “Test - CSE489 check”"; "Recently deleted (0)"; list "54 of 54" with #18; map 53, marker back and its sheet shows the same title/coordinates; server: #18 back, **identical** to before (5 visits, same score, same image). No other landmark touched by the app (app log shows only these requests).*
- [x] **16.11 Real data exposed two UI issues, fixed** — ✅ *a visit from far away gives a hugely negative score (−27,268.2), which squashed every other marker into one colour and made the min-score slider unusable → colours now follow the **rank** of the real scores and the slider steps through the real distinct scores (tests added; checked on device: red / orange / yellow-green / green)*
- [x] **16.12 Full automated suite + lint** — ✅ *superseded by 16.15*
- [x] **16.13 Errors, timeouts and server unavailability keep the cache, no crash** — ✅ *`RefreshFailureKeepsCacheTest`: after a successful fetch, 503 / firewall HTML 403 / rejected key / malformed reply / timeout / unreachable server all fail cleanly and the cached landmarks stay; **live on the emulator at ~12:28 with the real server unreachable from this network**: `get_landmarks` → `ConnectException`, app kept running (0 crash entries) and showed the 9 real landmarks cached at 12:14 on map and list. No app change was needed.*
- [x] **16.14 Investigation of unexpected server-data changes (read-only, nothing modified)** — ✅ *see "Investigation" below; cause not established*
- [x] **16.15 Final checks** — ✅ *4 Dec 15:57: clean build; 61/61 tests; lint 0 errors (1 cosmetic warning); debug + release APKs built from unchanged source (no file newer than the 3 Dec build), key in the build = `24241325`; only the official URL, no test/mock/dummy classes, no local/test addresses*
- [x] **16.16 Connectivity diagnosis (read-only)** — ✅ *3 Dec 18:18: this Mac's network (one address) → TCP 80 and 443 refused, DNS OK, other sites OK; the same moment an external checker (check-host.net, hostname only, no key) connected to port 443 from 4 locations → the refusal was specific to that network, not the key and not a server outage. 4 Dec 15:41, on a different network: `get_landmarks` → 200. No requests were repeated while refused.*
- [x] **16.17 Real data with gaps handled** — ✅ *the 4 Dec list contains #74 with no title and no coordinates: shown in the list as "Untitled landmark #74", left off the map (map 52/53 vs list 53/54), no crash; landmarks without images show a placeholder*
- [x] **16.18 APK for the student's phone** — ✅ *`app/build/outputs/apk/debug/app-debug.apk` (12.9 MB, 4 Dec 15:57, SHA-256 6414ed47…7e92), copied to `~/Desktop/SmartLandmarks-CSE489-debug.apk` (outside the project; `*.apk` is git-ignored). Installed and used on the emulator for 16.9/16.10. Not yet run on the physical phone (student).*

## Phase 14 — Submission (owner: student — outward-facing, not done by the assistant)

- [ ] 14.1 Create a **private** GitHub repository; commit work incrementally (git usage is evaluated).
- [ ] 14.2 Add collaborator **`rahman9909`**.
- [ ] 14.3 Submit the repository link via the form (only one submission) before **4 Dec 2026, midnight**.

---

## Final review against the PDF (13.1)

Columns follow the four levels above: **Impl** = implemented · **Tests** = automated tests (simulated responses) · **Emulator** (📱 = device behaviour checked; data was test data) · **Real API**.

| PDF section | Bullet | Impl | Tests | Emulator | Real API |
|---|---|---|---|---|---|
| Rules | Use the provided API only; backend not built or modified | ✅ | ✅ OfficialEndpointTest | ✅ app log shows only the official URL | ✅ only the official server used |
| API | `key` on every request; 403 handling | ✅ | ✅ | ✅ | ✅ key accepted after the faculty fix; firewall 403 now reported honestly |
| 1 Display | Fetch landmarks; show title, image, score; handle dynamic data | ✅ | ✅ | 📱 | ✅ 9 real landmarks (3 Dec); 53–54 on 4 Dec incl. one without title/coordinates, no crash |
| 2 Map | All landmarks; centred on Bangladesh; marker per landmark; details on click; colour = score | ✅ | ✅ | 📱 tiles, centring, colours | ✅ 52–53 real markers, rank colours, marker tap → details of #18 |
| 3 Visit | GPS → `visit_landmark` → `job_id` → background polling → distance + success/failure message | ✅ | ✅ | 📱 permission prompt, real GPS, polling | ✅ jobs 4 and 5, distances shown |
| 4 List | Title, score, image; sort by score; filter by minimum score | ✅ | ✅ | 📱 | ✅ sort + filter on real scores |
| 5 Activity | Recent visits with landmark name, visit time, distance | ✅ | ✅ | 📱 | ✅ real visits listed with distances |
| 6 Add | Title, lat/lon, image; auto-fetch GPS; multipart/form-data | ✅ | ✅ | 📱 camera + GPS fill | ✅ 4 Dec: #93 created from the app (multipart, photo + GPS), image served by the server |
| 7 Soft delete | Deleted not in list; no crash when data changes | ✅ | ✅ | 📱 | ✅ 4 Dec: #18 deleted → gone from list + map, restored → back in both; other clients' changes mirrored without crash |
| 8 Offline | Cache; show offline; queue visits; sync when online | ✅ | ✅ | 📱 offline + force-stop + reconnect | ✅ real cache offline; queued visit synced |
| 9 Errors | Snackbar for success; dialogs for errors; graceful API failures | ✅ | ✅ | ✅ | ✅ |
| 10 Background | WorkManager polls jobs + drains queue with retry/backoff; survives restarts | ✅ | ✅ | 📱 | ✅ VisitSyncWorker sent + polled job 5 after reconnect |
| UI | Bottom navigation with 4 tabs: Map, Landmarks, Activity, Add/View | ✅ | ✅ | ✅ | — |
| Submission | `app/` (no build folder), `Ai_usage.txt`, `README.txt` with the six sections | ✅ | — | — | — |
| Submission | Private GitHub repo, collaborator `rahman9909`, form link, deadline 4 Dec 2026 | ⏳ student (Phase 14) | | | |

### Investigation: unexpected server-data changes (3–4 Dec 2026, read-only)

| Time | Observation | Made by this app / session? | Evidence |
|---|---|---|---|
| 11:55 | Cox's Bazar already had 1 visit (score 8) | **No** | first successful read of the session; the session's first write was at 12:01 |
| ~11:59 | Cox's Bazar 2 visits (15.98), Ahsan Manzil 1 visit (7.98, avg 0.17 m) | **No** | still before the session's first write |
| 12:01 | Ratargul visit, job 4, 218,209.58 m | **Yes** (assistant's mis-tap) | app log + app database |
| 12:07 | Sundarbans visit, job 5, 0.19 m | **Yes** (approved) | app log + app database |
| ~12:08–12:12 | Sundarbans (#2) missing from `get_landmarks` | **No evidence it was** | the app's database had no app-side soft delete for #2 (`isActive=1`); the app deletes only after a tap on Delete + confirmation, and none was made |
| ~12:14 | Sundarbans back, with the job-5 statistics | **No evidence it was** | the app had nothing in "Recently deleted" to restore |
| 12:12 | curl create returned id **18** | **Yes** (approved test landmark) | — ids 10–17 existed before; none is returned for this key, so they may belong to other keys or be soft-deleted — unknown |
| 4 Dec 15:59 | read-only `get_job_status` with key `24241325`: jobs **1, 2, 3 → 404 `job_not_found`**; jobs **4, 5 → 200** (this session's visits, same distances as on 3 Dec) | — | the PDF: "A job_id belongs to the key that created it". So jobs 1–3 were **not created with this key** |
| 4 Dec 15:41 | the list for key `24241325` has grown from 9 to **53** landmarks (ids up to 92), many with titles this session never used (e.g. "badda", "nabil", one containing another student ID); #18 now has 5 visits this session never sent | **No** | this session's only writes are listed above; app log + app database |
| 4 Dec 15:41–15:55 | between this session's requests, visits were recorded on #90, #52 and #83 | **No** | the app log for those minutes shows only create/delete/restore/get_landmarks; app DB still has only the two 3 Dec visits |
| 4 Dec | the faculty's own network log (shared by the student) shows `get_landmarks` with a **different key** | — | — |

**Conclusion (updated 4 Dec):** none of these changes was made by this app or session. The
evidence now points away from someone using key `24241325`: visit jobs are tied to the key that
created them, and jobs 1–3 do not belong to this key, while landmark ids, titles and visits from
other clients appear in this key's list. This is **consistent with one landmark list shared by all
keys** (and with the PDF's "API behavior may vary per student"). The server's design was not tested
further — that would need another key, which must not be used — and only the faculty can confirm it.

**Remaining issues before submission** (as of 4 Dec 2026, 16:00)
1. No open technical issue: all 10 functional requirements and the UI requirement are verified at
   all four levels, including the real server.
2. **Server data from testing (left as is, all approved):** test landmark #18 "Test - CSE489 check",
   test landmark #93 "Test - CSE489 app upload", Ratargul's far-away visit (3 Dec; cannot be undone),
   the Sundarbans visit. They can be deleted from the app if the student wants (that is a server write
   — not done without permission).
3. **Student:** install the APK on the phone and try it (16.18); complete sections 5–6 of
   `Ai_usage.txt`; Phase 14 (private repo, own commits, collaborator `rahman9909`, one form
   submission) — **deadline today, 4 Dec 2026, midnight**.
4. Cosmetic lint warning `ObsoleteSdkInt` left unchanged (feature freeze; no effect at runtime).

---

## Testing procedures (summary)

| Level | Tooling | Command |
|---|---|---|
| Unit (parsers, sort/filter, colour scale, API encodings) | JUnit4 + MockWebServer | `./gradlew :app:testDebugUnitTest` |
| Persistence + worker | Robolectric + Room in-memory + WorkManager testing | `./gradlew :app:testDebugUnitTest` |
| Static checks | Android Lint | `./gradlew :app:lintDebug` |
| Endpoint wiring | Request capture inside the real OkHttp chain (no network) | `OfficialEndpointTest` |
| Device | Emulator (Pixel_8, Android 14) + `adb`, airplane-mode toggles, screenshots; disk watchdog | see 11.4, 15.6 |

## Security considerations (summary)

- API key never hard-coded in source: `local.properties` (git-ignored) or entered in-app; stored in app-private prefs; redacted from debug logs; never sent to image hosts.
- HTTPS only, in every build type; the app can only reach the official server.
- No CAMERA / storage permissions (system camera + Photo Picker); FileProvider scoped to the cache directory.
- User input validated before upload; uploads re-encoded (strips EXIF GPS metadata, enforces 2 MB limit).
- `allowBackup=false` so the key/visit history are not exported via backups.

---

## Blockers, errors and plan changes log

| Date | Item | Impact / resolution |
|---|---|---|
| 2026-12-03 | No existing app code — only the spec PDF and the Redoc API reference. | Whole app built from scratch; "preserve functionality" applies to the two input files (left untouched). |
| 2026-12-03 | **Student API key (student ID) not available to the assistant.** Live calls with a dummy key return 403 as documented. | Key made configurable (local.properties / in-app Settings). Full E2E done against a spec-faithful local test double; real-API smoke test needs the student's key. |
| 2026-12-03 | Student ID added to this file (`24241325`) was tried as the key with one **read-only** `get_landmarks` call → **HTTP 403 `invalid_or_expired_key`**. The faculty-issued key is evidently not the bare student ID. | Later, with the user's go-ahead, stored as the key in git-ignored `local.properties` (per the PDF, ID = key). Rechecked: still 403 — student to confirm with faculty. |
| 2026-12-03 | Robolectric needs Java 21 to simulate API 36; the project toolchain is JDK 17. | Plan change: Robolectric tests pinned to API 34 via `app/src/test/resources/robolectric.properties` (no API-35+ behaviour is under test). |
| 2026-12-03 | MockWebServer `DISCONNECT_AT_START` on a pooled connection is silently retried by OkHttp, so it did not simulate "offline". | Test changed to shut the server down (connection refused), matching the worker tests. |
| 2026-12-03 | **Emulator E2E blocked by disk space.** Only ~2.5 GB free; Pixel_8 refused to start, and a reduced-RAM launch pushed free space to ~470 MB via macOS swap, so it was stopped immediately. | Plan change: UI verified with Robolectric + Compose UI tests (native graphics screenshots) against a stateful fake API and the real test WorkManager. Device-only items (runtime permission prompt, real GPS fix, live OSM tiles, system photo picker/camera) remain to be checked on a phone. |
| 2026-12-03 | Robolectric NATIVE graphics never reports Compose idle once a dialog containing a text field is opened from a loaded screen. Isolated with 10 experiments: the same dialog idles fine standalone, over the full shell, on first launch, and when opened programmatically. | Treated as a harness artifact. Settings flows tested in `SettingsFlowTest` (default graphics mode). |
| 2026-12-03 | **Bugs found by testing and fixed:** (1) every photo pick failed — `decodeStream` with `inJustDecodeBounds` always returns null and was treated as "cannot open"; (2) list kept the old first item in view after re-sorting (jumped to bottom); (3) a blank `CSE489_API_KEY=` in local.properties overrode the environment variable; (4) "1 visits" / "avg 0 m" wording. | All fixed and covered by tests. |
| 2026-12-03 | User allowed the emulator. Ran with 1.5 GB RAM, no snapshots, Gradle stopped, and a **disk watchdog** (kill if free < 1 GB). It fired at 10:26 after the main flows were verified. | Remaining device flows covered by JVM UI tests; to finish on a device, free ~5 GB or use a phone. |
| 2026-12-03 | **Bugs found on the emulator and fixed:** (5) Snackbars were hidden behind the details sheet (separate window) → the sheet now closes after Visit; (6) the location fallback `lastLocation` could hang forever → every step time-boxed + platform last-known fallback; (7) distance shown as "1.17 km" → now exactly as returned ("1,168.92 m"). | Covered by tests (54/54). |
| 2026-12-03 | UI simplified on user request ("user friendly, not too much"). | See 11.6. |
| 2026-12-03 | **Real-data audit (Phase 15).** Re-read the PDF and API reference; 10 read-only probes → the key is rejected by the server's roster, not by a URL/parameter problem. | Test hooks removed from the app, missing values no longer shown as 0, persistent key-rejected banner added, APKs audited. Real-API verification still blocked. |
| 2026-12-03 | User freed disk space (14 GB free). | Emulator run against the official server done safely (watchdog armed): one GET, HTTP 403, clear error, no data. |
| 2026-12-03 11:55 | **Faculty fixed the key**; `24241325` accepted. | Real-API verification started (Phase 16). |
| 2026-12-03 12:01 | **Mistake (assistant):** the approved online visit went to Ratargul instead of Sundarbans — a scroll gesture opened the wrong details sheet and the helper tapped Visit without checking the title. Made from Dhaka (218 km), so Ratargul's score became −27,268.2. Visits cannot be undone. | Reported to the student immediately; every later write was gated on checking the open landmark and, for the offline visit, the queued row in the app database before sending. |
| 2026-12-03 | Server data changed during testing in ways this app/session did not cause (visits before 12:01; Sundarbans deleted and restored). | Investigated read-only — cause not established (see Investigation). An earlier note that "someone else is using the key" was withdrawn as not sufficiently supported. |
| 2026-12-03 12:11 | App upload → HTTP 403 (firewall, not key). Found with non-writing probes; fixed; one approved landmark (#18) created via curl. | See 16.8. |
| 2026-12-03 ~12:13 | Server refuses all connections (this Mac and an independent fetcher); still refused at 12:24 and 12:26 (one read-only request each, to avoid tripping the firewall). | Fixed upload and delete/restore not re-tested yet (16.9, 16.10). Used the outage to verify the app's behaviour when the server is unavailable (16.13). |
| 2026-12-03 | **Faculty officially confirmed: API key = student ID `24241325`.** | No change needed — the app already uses exactly this key for every request (OfficialEndpointTest). |
| 2026-12-03 12:38–12:41 | Read-only checks: TCP connection to port 443 refused; DNS resolves; other sites reachable. | Classified as a server connectivity issue, not an invalid key. Approved upload + delete/restore of #18 postponed until the server is reachable; nothing was sent. |
| 2026-12-03 | Feature freeze (student's decision). | Only the approved live checks remain. |
| 2026-12-03 18:18 | Faculty said the server works. From this Mac: `get_landmarks` refused after 60 ms; TCP 80 + 443 refused; DNS + internet OK. External checker (hostname only): port 443 reachable from Germany, Ukraine, USA. | Refusal specific to this Mac's network address (most likely a firewall block); no further requests from it. Tests/lint/builds run meanwhile: 61/61, 0 errors. |
| 2026-12-04 15:41 | Faculty confirmed the server works (their log: `get_landmarks` → 200 with their own key). Mac on a different network: `get_landmarks` with `24241325` → **200**, 53 landmarks. | Live tests resumed. Baseline snapshot saved before any write. |
| 2026-12-04 15:44 | Only 2.0 GB disk free (emulator needs more). | Student freed space (5.5 GB); emulator run with 2 GB RAM, no snapshots, Gradle stopped, disk watchdog (< 1 GB → kill); lowest free ~5.1 GB, watchdog never fired. App DB checked first: no queued visits (opening the app could not send a visit). |
| 2026-12-04 15:48–15:54 | Approved writes from the app: create #93, delete #18, restore #18 — each id/title checked first. | All succeeded (16.9, 16.10). No visits sent. |
| 2026-12-04 15:57 | Final clean build, tests and lint forced to re-run. | 61/61, lint 0 errors, debug + release APKs (16.15, 16.18). |
| 2026-12-04 15:59 | Read-only `get_job_status` jobs 1–5. | Jobs 1–3 → 404 (not this key), 4–5 → 200: earlier unexplained visits were not made with this key (Investigation). |
| 2026-12-03 | Git/GitHub submission steps are outward-facing and graded on the student's own git usage. | Left to the student (Phase 14). |
