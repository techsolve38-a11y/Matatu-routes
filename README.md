# Destination Alert

A GPS commuter assistant for Kenya. Choose where you are going, start the journey, lock your phone,
and get a loud, unmistakable alarm before your stop, whether you are on a matatu, bus, train or coach.
It needs no account, and once the destination is set it keeps working without data.

> Status: **pre-release (0.1.0)**. The app builds, and its unit tests pass. It has **not** yet been
> run on a real device or emulator. See [docs/STATUS.md](docs/STATUS.md) for what has been verified
> and what has not.

## Features
- **Destination**: Google Places search (restricted to Kenya), a map picker, typed coordinates,
  and saved and recent places.
- **Three alert levels**, each triggered by distance or ETA, whichever comes first:
  - Early: 2 km or 8 min
  - Prepare: 1 km or 4 min
  - Final: 300 m or 90 s
  
  All thresholds can be changed.
- **Lock-screen alarm**: a full-screen alarm activity, alarm-stream audio, vibration, and spoken
  announcements in English or Kiswahili. Final alerts briefly raise the alarm volume.
- **Robust tracking**:
  - Kalman-smoothed GPS with jump rejection.
  - Route matching with deviation hysteresis.
  - ETA confidence scoring.
  - Multi-fix confirmation before any alert fires.
  - Adaptive sampling to save battery.
  - A geofence safety net.
  - Restart-safe: an alert that has fired never fires again after the app is restarted.
- **Offline**: the route polyline is stored when the journey starts. After that, monitoring needs only GPS.
- **Sounds**: original built-in tones, the system alarm sound, your own audio files, or a recording
  you make in the app.
- **History**, **dark mode** and **diagnostics** (including battery-optimisation advice for each manufacturer).

## Project layout
| Path | What |
|---|---|
| `core/domain` | Pure Kotlin: models, repository interfaces and the Journey Intelligence Engine (filter, route matcher, distance, ETA, alert engine, state machine, sampling policy). No Android dependencies. |
| `app` | Android app: Compose UI, Room, DataStore, the foreground location service, audio, and Maps/Places/Routes. |
| `backend` | **Optional** FastAPI and PostgreSQL service for sync, feedback and remote config. The app does not need it. See [backend/README.md](backend/README.md). |
| `tools/generate_tones.py` | Regenerates the original alarm tones in `app/src/main/res/raw`. |
| `docs/` | Architecture, decisions, privacy and status. |

## Build
Requirements: JDK 17 or newer and the Android SDK (platform 36).

```bash
./gradlew :core:domain:test            # engine tests (pure JVM)
./gradlew :app:testDebugUnitTest       # app tests (Robolectric)
./gradlew :app:assembleDebug           # debug APK
./gradlew :app:lintDebug
```

### Google Maps Platform key (optional, but needed for search and routes)
Without a key the app still works: you can pick a destination by typing coordinates or choosing a
saved place, and it monitors the straight-line distance. A key turns on the map, place search and
road routes.

1. In Google Cloud, enable **Maps SDK for Android**, **Places API (New)** and **Routes API**.
2. Restrict the key to **Android apps**, listing package `com.destinationalert.app` (and
   `com.destinationalert.app.debug`) with your signing SHA-1, and to just those three APIs.
3. Put it in `local.properties` (git-ignored) or set it as an environment variable:
   ```
   MAPS_API_KEY=your-key
   ```
Never commit the key. The Routes call sends the app's package name and certificate fingerprint so
that the Android-restricted key is accepted.

### Release signing
Create a git-ignored `keystore.properties` file containing `storeFile`, `storePassword`, `keyAlias` and
`keyPassword`. Without it, `assembleRelease` produces an unsigned, minified APK.

## Trying it without travelling
Debug builds show a **Simulate journey** button on the journey setup screen. It drives the real
pipeline (service, engine, alerts and alarm) with a time-compressed synthetic GPS track along the
route. The live screen and the notification are labelled so a simulation can never be mistaken for
real tracking. Release builds do not include this button.

## Privacy
Location never leaves the device, apart from the origin and destination sent to Google when a
route is requested. Breadcrumbs (a sampled track kept for your own history) are off by default.
When they are on, points older than 24 hours are purged each time the app starts, and all data
can be erased from Settings. Details: [docs/PRIVACY.md](docs/PRIVACY.md).

## Documentation
- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md): modules, the journey pipeline and the alert rules
- [docs/DECISIONS.md](docs/DECISIONS.md): decisions taken, and those awaiting approval
- [docs/STATUS.md](docs/STATUS.md): verified vs. unverified, known limitations, next steps
- [docs/PRIVACY.md](docs/PRIVACY.md): data inventory and Kenya Data Protection Act 2019 notes
