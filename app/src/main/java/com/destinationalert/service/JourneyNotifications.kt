package com.destinationalert.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.destinationalert.MainActivity
import com.destinationalert.R
import com.destinationalert.data.settings.DistanceUnit
import com.destinationalert.domain.engine.JourneyProgress
import com.destinationalert.domain.engine.JourneyStatus
import com.destinationalert.domain.model.AlertLevel
import com.destinationalert.domain.model.SignalState
import com.destinationalert.ui.arrival.ArrivalAlertActivity
import com.destinationalert.util.Formatters
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class JourneyNotifications @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    fun createChannels() {
        val monitoring = NotificationChannel(CHANNEL_MONITORING, context.getString(R.string.channel_monitoring), NotificationManager.IMPORTANCE_LOW).apply {
            description = context.getString(R.string.channel_monitoring_desc)
            setShowBadge(false)
        }
        val alerts = NotificationChannel(CHANNEL_ALERTS, context.getString(R.string.channel_alerts), NotificationManager.IMPORTANCE_HIGH).apply {
            description = context.getString(R.string.channel_alerts_desc)
            // Sound and vibration are produced by AlertDispatcher on the alarm stream.
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            setBypassDnd(true)
        }
        val status = NotificationChannel(CHANNEL_STATUS, context.getString(R.string.channel_status), NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = context.getString(R.string.channel_status_desc)
        }
        manager.createNotificationChannels(listOf(monitoring, alerts, status))
    }

    fun monitoring(
        journeyId: Long,
        destinationName: String,
        progress: JourneyProgress?,
        units: DistanceUnit,
        simulated: Boolean,
    ): android.app.Notification {
        val status = progress?.status ?: JourneyStatus.ACTIVE
        val title = context.getString(if (simulated) R.string.notif_title_simulated else R.string.notif_title_monitoring, destinationName)
        val text = when {
            status == JourneyStatus.PAUSED -> context.getString(R.string.notif_paused)
            progress?.remaining == null -> context.getString(R.string.notif_acquiring)
            progress.signal == SignalState.LOST -> context.getString(R.string.notif_signal_lost_short)
            else -> buildString {
                append(context.getString(R.string.notif_remaining, Formatters.distance(context, progress.remaining!!.meters, units)))
                val eta = progress.eta
                if (eta.isTrusted) append(" · ").append(context.getString(R.string.notif_eta, Formatters.duration(context, eta.seconds!!)))
            }
        }
        val builder = NotificationCompat.Builder(context, CHANNEL_MONITORING)
            .setSmallIcon(R.drawable.ic_stat_journey)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openAppIntent())
        if (status == JourneyStatus.PAUSED) {
            builder.addAction(0, context.getString(R.string.action_resume), action(AlertActionReceiver.ACTION_RESUME, journeyId))
        } else if (status == JourneyStatus.ACTIVE) {
            builder.addAction(0, context.getString(R.string.action_pause), action(AlertActionReceiver.ACTION_PAUSE, journeyId))
        }
        if (status == JourneyStatus.ARRIVED) {
            builder.addAction(0, context.getString(R.string.action_complete), action(AlertActionReceiver.ACTION_COMPLETE, journeyId))
        } else {
            builder.addAction(0, context.getString(R.string.action_cancel_journey), action(AlertActionReceiver.ACTION_CANCEL, journeyId))
        }
        return builder.build()
    }

    fun showAlert(journeyId: Long, level: AlertLevel, destinationName: String, remainingText: String) {
        val (title, body) = when (level) {
            AlertLevel.EARLY -> context.getString(R.string.alert_early_title) to context.getString(R.string.alert_early_body, destinationName, remainingText)
            AlertLevel.PREPARE -> context.getString(R.string.alert_prepare_title) to context.getString(R.string.alert_prepare_body, destinationName, remainingText)
            AlertLevel.FINAL -> context.getString(R.string.alert_final_title) to context.getString(R.string.alert_final_body, destinationName)
        }
        val builder = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_stat_journey)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(arrivalIntent(journeyId, level))
            .addAction(0, context.getString(R.string.action_stop_alarm), action(AlertActionReceiver.ACTION_STOP_ALARM, journeyId))
            .setDeleteIntent(action(AlertActionReceiver.ACTION_STOP_ALARM, journeyId))
        if (level == AlertLevel.FINAL) {
            builder.setFullScreenIntent(arrivalIntent(journeyId, level), true).setOngoing(true)
        }
        notify(NOTIF_ALERT, builder.build())
    }

    fun cancelAlert() = manager.cancel(NOTIF_ALERT)

    fun showSignalLost(destinationName: String) {
        notify(
            NOTIF_STATUS,
            NotificationCompat.Builder(context, CHANNEL_STATUS)
                .setSmallIcon(R.drawable.ic_stat_journey)
                .setContentTitle(context.getString(R.string.notif_signal_lost_title))
                .setContentText(context.getString(R.string.notif_signal_lost_body, destinationName))
                .setStyle(NotificationCompat.BigTextStyle().bigText(context.getString(R.string.notif_signal_lost_body, destinationName)))
                .setAutoCancel(true)
                .setContentIntent(openAppIntent())
                .build(),
        )
    }

    /** Shown when monitoring could not be (re)started from the background, e.g. after a reboot. */
    fun showResumeNeeded(destinationName: String) {
        notify(
            NOTIF_STATUS,
            NotificationCompat.Builder(context, CHANNEL_STATUS)
                .setSmallIcon(R.drawable.ic_stat_journey)
                .setContentTitle(context.getString(R.string.notif_resume_title))
                .setContentText(context.getString(R.string.notif_resume_body, destinationName))
                .setStyle(NotificationCompat.BigTextStyle().bigText(context.getString(R.string.notif_resume_body, destinationName)))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(openAppIntent())
                .build(),
        )
    }

    fun cancelStatus() = manager.cancel(NOTIF_STATUS)

    fun canPostNotifications(): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled()

    fun canUseFullScreenIntent(): Boolean =
        if (Build.VERSION.SDK_INT >= 34) manager.canUseFullScreenIntent() else true

    private fun notify(id: Int, notification: android.app.Notification) {
        if (!canPostNotifications()) return
        try {
            manager.notify(id, notification)
        } catch (e: SecurityException) {
            android.util.Log.w("JourneyNotifications", "Notification permission revoked", e)
        }
    }

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        context, 0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun arrivalIntent(journeyId: Long, level: AlertLevel): PendingIntent = PendingIntent.getActivity(
        context, 100 + level.ordinal,
        ArrivalAlertActivity.intent(context, journeyId, level),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun action(action: String, journeyId: Long): PendingIntent = PendingIntent.getBroadcast(
        context, action.hashCode(),
        Intent(context, AlertActionReceiver::class.java).setAction(action).putExtra(AlertActionReceiver.EXTRA_JOURNEY_ID, journeyId),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    companion object {
        const val CHANNEL_MONITORING = "journey_monitoring"
        const val CHANNEL_ALERTS = "arrival_alerts"
        const val CHANNEL_STATUS = "journey_status"
        const val NOTIF_MONITORING = 1
        const val NOTIF_ALERT = 2
        const val NOTIF_STATUS = 3
    }
}
