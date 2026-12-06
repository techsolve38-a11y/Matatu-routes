package com.destinationalert.service

import android.app.ForegroundServiceStartNotAllowedException
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.destinationalert.BuildConfig
import com.destinationalert.audio.ActiveAlert
import com.destinationalert.audio.AlertDispatcher
import com.destinationalert.data.repository.Clock
import com.destinationalert.data.settings.SettingsRepository
import com.destinationalert.data.settings.UserPreferences
import com.destinationalert.domain.engine.AlertDecision
import com.destinationalert.domain.engine.JourneyEvent
import com.destinationalert.domain.engine.JourneyStatus
import com.destinationalert.domain.engine.JourneyTracker
import com.destinationalert.domain.engine.SamplingConfig
import com.destinationalert.domain.engine.TrackerUpdate
import com.destinationalert.domain.engine.offsetMeters
import com.destinationalert.domain.model.AlertEvent
import com.destinationalert.domain.model.AlertLevel
import com.destinationalert.domain.model.Journey
import com.destinationalert.domain.model.LocationSample
import com.destinationalert.domain.repository.JourneyRepository
import com.destinationalert.domain.repository.LocationProvider
import com.destinationalert.location.SimulatedLocationProvider
import com.destinationalert.util.Formatters
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Foreground service (type `location`) that monitors an active journey.
 *
 * Android only guarantees continuous location access to a foreground service with a visible
 * notification; ordinary background execution is throttled to a few fixes per hour. This service:
 *  * runs the [JourneyTracker] pipeline on every fix (fully offline),
 *  * adapts the location request to the distance remaining (battery),
 *  * fires alerts through [AlertDispatcher] and a full-screen notification for the final alert,
 *  * persists progress and fired alerts so a restart (START_STICKY, reboot, process death)
 *    resumes without duplicate alarms,
 *  * mirrors status changes written by [JourneyController] (pause/resume/cancel/complete).
 */
@AndroidEntryPoint
class JourneyService : LifecycleService() {

    @Inject lateinit var journeys: JourneyRepository
    @Inject lateinit var controller: JourneyController
    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var locationProvider: LocationProvider
    @Inject lateinit var dispatcher: AlertDispatcher
    @Inject lateinit var notifications: JourneyNotifications
    @Inject lateinit var monitor: JourneyMonitor
    @Inject lateinit var geofences: GeofenceManager
    @Inject lateinit var clock: Clock

    private class Session(val journey: Journey, val tracker: JourneyTracker, val simulated: Boolean, val job: Job) {
        var lastPersistAt = 0L
        var lastNotifiedAt = 0L
        var arrivedAt: Long? = null
    }

    private var session: Session? = null
    private var prefs: UserPreferences = UserPreferences()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        val journeyId = intent?.getLongExtra(EXTRA_JOURNEY_ID, -1L) ?: -1L
        val simulate = BuildConfig.SIMULATION_AVAILABLE && intent?.getBooleanExtra(EXTRA_SIMULATE, false) == true
        val geofenceLevel = intent?.getStringExtra(EXTRA_GEOFENCE_LEVEL)?.let { name -> AlertLevel.entries.firstOrNull { it.name == name } }

        // startForeground must be called promptly after startForegroundService().
        if (!enterForeground()) return START_NOT_STICKY

        lifecycleScope.launch {
            prefs = settings.current()
            val journey = if (journeyId > 0) journeys.get(journeyId) else journeys.getActive()
            if (journey == null || journey.status.isTerminal) {
                Log.i(TAG, "No active journey (requested=$journeyId); stopping")
                finish()
                return@launch
            }
            if (session?.journey?.id != journey.id) startSession(journey, simulate)
            if (geofenceLevel != null) session?.let { onGeofence(it, geofenceLevel) }
        }
        // If the system kills the process, recreate the service and resume from the database.
        return START_STICKY
    }

    private fun enterForeground(): Boolean {
        val notification = notifications.monitoring(0, getString(com.destinationalert.R.string.notif_starting), null, prefs.units, false)
        return try {
            ServiceCompat.startForeground(
                this,
                JourneyNotifications.NOTIF_MONITORING,
                notification,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0,
            )
            true
        } catch (e: SecurityException) {
            // Location permission missing or revoked, or while-in-use permission not usable from background.
            Log.e(TAG, "Cannot start location foreground service", e)
            onCannotRunInForeground()
            false
        } catch (e: IllegalStateException) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && e is ForegroundServiceStartNotAllowedException) {
                Log.e(TAG, "Foreground service start not allowed from background", e)
                onCannotRunInForeground()
                false
            } else throw e
        }
    }

    private fun onCannotRunInForeground() {
        lifecycleScope.launch {
            journeys.getActive()?.let { notifications.showResumeNeeded(it.destination.name) }
            stopSelf()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun startSession(journey: Journey, simulate: Boolean) {
        session?.job?.cancel()
        notifications.cancelStatus()
        val tracker = JourneyTracker(
            destination = journey.destination.point,
            alertConfig = journey.alertConfig,
            route = journey.route,
            initialStatus = journey.status,
            alreadyHandled = journey.handledLevels,
        )
        val sampling = MutableStateFlow(SamplingConfig.ACQUIRING)
        val status = MutableStateFlow(journey.status)
        val simulator = if (simulate) {
            val start = locationProvider.currentLocation()?.point ?: journey.destination.point.offsetMeters(0.0, -4_000.0)
            SimulatedLocationProvider(start, journey.destination.point)
        } else null

        lateinit var s: Session
        // Started lazily so `s` is assigned before any child coroutine can run (Main.immediate).
        val job = lifecycleScope.launch(start = CoroutineStart.LAZY) {
            launch { settings.preferences.collect { prefs = it } }

            // Mirror status changes made through JourneyController.
            launch {
                journeys.observeActive().collect { active ->
                    if (active == null || active.id != journey.id) {
                        finish()
                        return@collect
                    }
                    syncStatus(tracker, active.status)
                    status.value = active.status
                    updateNotification(s, force = true)
                }
            }

            // Location updates, re-subscribed whenever the sampling policy or status changes.
            launch {
                combine(sampling, status) { cfg, st -> cfg to st }
                    .distinctUntilChanged()
                    .flatMapLatest { (cfg, st) ->
                        when {
                            !st.isMonitoring -> emptyFlow()
                            simulator != null -> simulator.updates(cfg)
                            else -> locationProvider.locationUpdates(cfg)
                        }
                    }
                    .catch { e ->
                        Log.e(TAG, "Location updates failed", e)
                        notifications.showResumeNeeded(journey.destination.name)
                    }
                    .collect { sample -> onSample(s, sample, sampling) }
            }

            // Periodic tick: signal-loss detection and arrived-journey housekeeping.
            launch {
                while (isActive) {
                    delay(TICK_MILLIS)
                    onTick(s)
                }
            }
        }
        s = Session(journey, tracker, simulate, job)
        if (journey.status == JourneyStatus.ARRIVED) s.arrivedAt = clock.now()
        session = s
        job.start()
        monitor.publish(LiveJourneyState(journey.id, tracker.onTick(clock.now()).progress, simulate, journey.route != null))
        updateNotification(s, force = true)
        if (!simulate) geofences.register(journey)
    }

    private fun syncStatus(tracker: JourneyTracker, dbStatus: JourneyStatus) {
        if (tracker.status == dbStatus) return
        val event = when (dbStatus) {
            JourneyStatus.PAUSED -> JourneyEvent.PAUSE
            JourneyStatus.ACTIVE -> JourneyEvent.RESUME
            JourneyStatus.ARRIVED -> JourneyEvent.ARRIVAL_DETECTED
            JourneyStatus.COMPLETED -> JourneyEvent.COMPLETE
            JourneyStatus.CANCELLED -> JourneyEvent.CANCEL
            JourneyStatus.PLANNED -> return
        }
        tracker.apply(event)
    }

    private suspend fun onSample(s: Session, sample: LocationSample, sampling: MutableStateFlow<SamplingConfig>) {
        val update = s.tracker.onLocation(sample)
        publish(s, update)
        if (prefs.keepBreadcrumbs && update.rejected == null) journeys.recordLocation(s.journey.id, sample)
        update.alert?.let { onAlert(s, it) }
        if (update.progress.sampling != sampling.value) sampling.value = update.progress.sampling

        val now = clock.now()
        if (update.alert != null || now - s.lastPersistAt > PERSIST_INTERVAL_MILLIS) {
            s.lastPersistAt = now
            journeys.updateProgress(s.journey.id, update.progress.remaining?.meters, sample.timestampMillis, s.tracker.handledLevels)
        }
        updateNotification(s)
    }

    private suspend fun onAlert(s: Session, decision: AlertDecision) {
        val j = s.journey
        journeys.recordAlert(
            AlertEvent(
                journeyId = j.id,
                level = decision.level,
                trigger = decision.trigger,
                triggeredAtMillis = clock.now(),
                remainingMeters = decision.remainingMeters,
                etaSeconds = decision.etaSeconds,
            ),
        )
        journeys.updateProgress(j.id, decision.remainingMeters, decision.timestampMillis, s.tracker.handledLevels)
        dispatcher.fire(ActiveAlert(j.id, decision.level, j.destination.name, decision.remainingMeters, clock.now()), prefs)
        notifications.showAlert(j.id, decision.level, j.destination.name, Formatters.distance(this, decision.remainingMeters, prefs.units))
        if (decision.level == AlertLevel.FINAL) {
            s.arrivedAt = clock.now()
            controller.markArrived(j.id)
            geofences.remove(j.id)
        }
        Log.i(TAG, "Alert ${decision.level} via ${decision.trigger} at ${decision.remainingMeters.toInt()} m (superseded ${decision.superseded})")
    }

    private suspend fun onGeofence(s: Session, level: AlertLevel) {
        s.tracker.onGeofenceEntered(level, clock.now())?.let { onAlert(s, it) }
    }

    private suspend fun onTick(s: Session) {
        if (s.simulated) return
        val update = s.tracker.onTick(clock.now())
        publish(s, update)
        if (update.signalLostWarning) {
            notifications.showSignalLost(s.journey.destination.name)
            dispatcher.warnSignalLost(s.journey.destination.name, prefs)
        }
        // Battery safeguard: stop monitoring a while after arrival if the user never completes it.
        val arrivedAt = s.arrivedAt
        if (s.tracker.status == JourneyStatus.ARRIVED && arrivedAt != null && clock.now() - arrivedAt > AUTO_COMPLETE_AFTER_ARRIVAL_MILLIS) {
            Log.i(TAG, "Auto-completing journey ${s.journey.id} after arrival")
            controller.complete(s.journey.id)
        }
        updateNotification(s)
    }

    private fun publish(s: Session, update: TrackerUpdate) {
        monitor.publish(LiveJourneyState(s.journey.id, update.progress, s.simulated, s.journey.route != null))
    }

    private fun updateNotification(s: Session, force: Boolean = false) {
        val now = clock.now()
        if (!force && now - s.lastNotifiedAt < NOTIFICATION_INTERVAL_MILLIS) return
        s.lastNotifiedAt = now
        val progress = monitor.state.value?.takeIf { it.journeyId == s.journey.id }?.progress
        val notification = notifications.monitoring(s.journey.id, s.journey.destination.name, progress, prefs.units, s.simulated)
        if (notifications.canPostNotifications()) {
            getSystemService(android.app.NotificationManager::class.java).notify(JourneyNotifications.NOTIF_MONITORING, notification)
        }
    }

    private fun finish() {
        val s = session
        session = null
        s?.let { lifecycleScope.launch { geofences.remove(it.journey.id) } }
        monitor.publish(null)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
        s?.job?.cancel()
    }

    override fun onDestroy() {
        session?.job?.cancel()
        session = null
        monitor.publish(null)
        super.onDestroy()
    }

    companion object {
        private const val TAG = "JourneyService"
        private const val EXTRA_JOURNEY_ID = "journey_id"
        private const val EXTRA_SIMULATE = "simulate"
        private const val EXTRA_GEOFENCE_LEVEL = "geofence_level"
        private const val TICK_MILLIS = 15_000L
        private const val PERSIST_INTERVAL_MILLIS = 20_000L
        private const val NOTIFICATION_INTERVAL_MILLIS = 5_000L
        private const val AUTO_COMPLETE_AFTER_ARRIVAL_MILLIS = 20 * 60_000L

        fun startIntent(context: Context, journeyId: Long, simulate: Boolean = false) =
            Intent(context, JourneyService::class.java).putExtra(EXTRA_JOURNEY_ID, journeyId).putExtra(EXTRA_SIMULATE, simulate)

        fun geofenceIntent(context: Context, journeyId: Long, level: AlertLevel) =
            Intent(context, JourneyService::class.java).putExtra(EXTRA_JOURNEY_ID, journeyId).putExtra(EXTRA_GEOFENCE_LEVEL, level.name)
    }
}
