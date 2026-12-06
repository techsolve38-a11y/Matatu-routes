# Decisions

## Taken
| # | Decision | Why |
|---|---|---|
| 1 | Journey engine in a pure-Kotlin `core:domain` module | Deterministic JVM tests with simulated GPS; no emulator needed for the hardest logic. |
| 2 | Alerts fire on distance **or** trusted ETA, with multi-fix confirmation | Matatus stop and start constantly. ETA alone is noisy and distance alone is late at speed. Confirmation stops single GPS spikes from waking someone up. |
| 3 | Route polyline stored when the journey starts | Offline monitoring afterwards, with no further network use. |
| 4 | Routes API via REST (OkHttp), not a client library | Small dependency, field-masked responses, and easy to test with MockWebServer. |
| 5 | Alarm stream (`USAGE_ALARM`) and full-screen intent | Plays even when media volume is muted. Visible over the lock screen. |
| 6 | Original synthesised tones only (`tools/generate_tones.py`) | No licensing risk. Users may pick their own files; nothing is distributed or streamed. |
| 7 | No account; backend optional | Works for everyone from day one. Less personal data held. |
| 8 | Translations shipped in the base APK (language splits disabled) | The voice language can differ from the device language. |
| 9 | AGP 8.13 / Kotlin 2.2 / compileSdk 36, minSdk 26 | Current stable toolchain; minSdk 26 covers the large majority of Android devices in use in Kenya. |

## Awaiting your approval
1. **User preferences in DataStore, not as a Room `UserPreferences` entity.** The brief lists it as an
   entity. DataStore is the platform-recommended store for key-value settings and is transactional.
   Per-level audio profiles *are* in Room. This can be switched if you need it in Room for sync.
2. **No SQLCipher.** The app relies on Android's file-based encryption, `allowBackup=false` and
   minimal location storage (breadcrumbs off by default). SQLCipher adds about 7 MB and a key-management
   question. Recommended only if the backend sync stores history on the device for longer.
3. **Routes travel mode `DRIVE`, traffic-aware.** Matatus and buses follow roads. `TRANSIT` would give
   train timetables but has patchy coverage in Kenya. Commuter-rail ETAs therefore fall back to
   progress-based estimates.
4. **Google Play policy.**
   - `USE_FULL_SCREEN_INTENT` is only granted automatically to alarm and calling apps on Android 14+.
     A declaration is needed, and the app already handles the permission being denied by falling back
     to a heads-up notification.
   - `ACCESS_BACKGROUND_LOCATION` is optional (geofence safety net only) and needs a Play declaration
     and video. It could be removed for the first release to simplify review.
5. **Staying on AGP 8.x for now**, rather than AGP 9, until the Hilt and KSP plugins are verified with it.
6. **Swahili copy** is a draft and needs review by a native speaker before release.
