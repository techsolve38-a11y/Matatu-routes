# Status (version 0.1.0)

## Verified in this environment
| Check | Result |
|---|---|
| `:core:domain:test` | 59 tests, 0 failures (engine and simulated GPS journeys: noise, stops, tunnels, spikes, pause/resume, signal loss) |
| `:app:testDebugUnitTest` (Robolectric, SDK 35) | 25 tests, 0 failures (repositories, settings, Routes API parsing via MockWebServer, formatters and parsers) |
| `:app:lintDebug` | 0 errors; the remaining warnings are mostly "newer dependency version available" |
| `:app:assembleDebug` and `:app:assembleRelease` (R8) | Build succeeds |
| `backend` pytest | 6 tests, 0 failures |

## Not verified yet (needs hardware or credentials)
- **Nothing has run on a device or emulator.** The UI, the foreground service, lock-screen alarm,
  audio focus, TTS voices, vibration, boot recovery and geofences are compiled and reviewed but not
  exercised. No instrumented tests exist yet.
- **Maps, Places and Routes have not been called live**, because there is no API key in this
  environment. The response parsing is tested against recorded-shape fixtures.
- Battery use over a real 1-hour commute.
- Behaviour under aggressive OEM battery savers (Tecno, Infinix, Itel, Xiaomi, Samsung). The
  Diagnostics screen gives advice for each manufacturer, but this is untested.
- The backend has not been run against PostgreSQL or in Docker (tests use SQLite). Firebase token
  verification is mocked in tests.

## Known limitations
- Commuter-rail ETAs use observed progress (Routes `DRIVE` mode doesn't model trains).
- Without a Maps key: no map, place search or road route; monitoring uses straight-line distance.
- Swahili strings are a draft.
- The backend has no migrations (Alembic), push notifications or billing endpoints, and the app
  does not call it yet.

## Next steps
1. Field test on 3–4 popular low- and mid-range devices, on real matatu routes. Tune the
   confirmation streaks and ETA blend from the logs.
2. Instrumented tests: permission flows, service restart, lock-screen alarm (Espresso/Compose UI test).
3. Battery profiling (Battery Historian) against the sampling policy.
4. Play Store: privacy policy URL, data-safety form, permission declarations, signing, screenshots.
5. Decide the items in DECISIONS.md → "Awaiting your approval".
