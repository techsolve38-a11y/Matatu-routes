# Architecture

## Modules
```
core/domain   Pure Kotlin. Models, repository interfaces, Journey Intelligence Engine.
              Unit-tested on the JVM with simulated GPS journeys.
app           Android. Clean-architecture outer layers:
  data/       Room (entities, DAOs, schema exported to app/schemas), DataStore preferences, repositories
  location/   Fused Location Provider (callbackFlow), debug-only SimulatedLocationProvider, permissions
  service/    JourneyController (single status writer), JourneyService (foreground, type=location),
              JourneyMonitor (live state for the UI), GeofenceManager, receivers (alert actions, geofence, boot)
  audio/      AlarmPlayer (Media3 ExoPlayer, USAGE_ALARM), Announcer (TTS), AlertVibrator,
              AlertDispatcher (orchestrates one active alert), SoundCatalog, AudioRecorder
  maps/       RoutesApiClient (Routes API REST), PlaceSearch (Places New), AppIdentity
  ui/         Compose screens and ViewModels (MVVM), Navigation Compose with type-safe routes
  di/         Hilt modules: everything is injected behind interfaces where a fake is useful
backend       Optional FastAPI service; the app does not depend on it
```

The dependency direction is `app → core:domain`. The domain module has no Android dependencies, which is
why the engine's behaviour can be tested deterministically.

## Journey pipeline
Every location fix goes through `JourneyTracker.onLocation(sample)`, a pure function of its inputs and
the fix timestamps (it never reads the wall clock):

1. **LocationFilter**
   - Rejects fixes worse than 250 m accuracy and implausible jumps (over 55 m/s).
   - Re-anchors after 3 consistent "jumps", so a genuine teleport, such as a GPS cold start, recovers.
   - Kalman-smooths the remaining fixes in a local metric projection.
2. **RouteMatcher**
   - When the route is known, snaps to the stored polyline, with tolerance max(60 m, 1.5 × accuracy).
   - Penalises snapping backwards along the route.
   - Declares a deviation only after 3 off-route fixes, and a rejoin after 2.
3. **DistanceCalculator**: remaining distance along the route, or haversine distance when the
   rider is off-route or no route is known.
4. **EtaEstimator**
   - Progress speed over a 5-minute window, blended with the route's own duration prior.
   - Confidence comes from observation time, sample count and agreement with the prior.
   - Only estimates with confidence ≥ 0.5 can trigger ETA alerts.
   - Returns null while the rider is stationary.
5. **AlertEngine**: decides which level fires (see below).
6. **JourneyStateMachine**
   - States: PLANNED → ACTIVE ⇄ PAUSED → ARRIVED → COMPLETED, or CANCELLED.
   - Invalid transitions are rejected, not ignored silently.

`onTick(now)` handles loss of signal. After 45 s without a fix the signal is marked as lost, and if
the rider is close to the destination they are warned once.

## Alert rules
- Each level fires when its distance threshold **or** its trusted-ETA threshold is crossed, if enabled.
- **Confirmation streaks** suppress one-off GPS spikes. EARLY needs 1 fix, PREPARE 2 and FINAL at least 2.
- **Supersession**: when a more urgent level fires, the lesser levels are marked as handled, so they
  never fire late.
- **Deferral**: a lesser level does not fire while a more urgent one is still being confirmed, which
  prevents a burst of three alarms, for example when resuming close to the stop.
- Handled levels are persisted with the journey, so a process restart never repeats an alarm.
- A geofence (when background location is granted) acts as a FINAL safety net if the fused-location
  stream stalls.

## Sampling policy
| Situation | Interval |
|---|---|
| Acquiring first fix | 4 s |
| Within max(3 km, 1.5 × early distance) or ETA ≤ 12 min | 3 s, high accuracy |
| ≤ 10 km | 8 s |
| ≤ 30 km | 15–30 s |
| Further | 30–60 s, balanced power |

## Service lifecycle
- `JourneyController.start` creates the journey and requests a route, with a 6 s timeout before it
  falls back to straight-line monitoring. It then starts `JourneyService`.
- The service builds its session first and only then starts its coroutines (lazy start), which avoids
  reading half-initialised state.
- It persists progress every 20 s, refreshes the notification every 5 s and ticks every 15 s.
- It runs with `START_STICKY`. `BootReceiver` and a sticky restart resume the active journey from the
  database. An ARRIVED journey auto-completes 20 minutes after arrival.
- Status changes go only through `JourneyController`, the single writer. The UI and service observe
  the database.

## Alarm delivery
`AlertDispatcher.fire(level)` does the following:
- Posts a high-priority notification with a full-screen intent to `ArrivalAlertActivity`, which shows
  over the lock screen without dismissing the keyguard.
- Plays the chosen sound on the alarm stream with transient audio focus. If a sound fails, the
  built-in tone plays instead.
- Vibrates with the level's pattern.
- Speaks the announcement in the chosen language.

For FINAL alerts the alarm volume is raised temporarily and restored afterwards. Only one alert is
active at a time, and replacing it is race-free (compare-and-set).

## Data model (Room, version 1)
`DestinationEntity`, `JourneyEntity` (destination fields denormalised so history survives deleting a
place; encoded route polyline; handled levels), `AlertRuleEntity`, `AlertEventEntity`,
`JourneyLocationEntity` (optional breadcrumbs), `AudioProfileEntity` (per level) and `AudioAssetEntity`.
User preferences live in DataStore (see DECISIONS.md).
