package com.destinationalert.domain.model

import com.destinationalert.domain.engine.JourneyStatus

data class Journey(
    val id: Long = 0,
    val destination: Destination,
    val status: JourneyStatus,
    val alertConfig: AlertConfig,
    val route: Route? = null,
    val createdAtMillis: Long,
    val startedAtMillis: Long? = null,
    val endedAtMillis: Long? = null,
    /** Alert levels already fired or superseded; restored after a service restart. */
    val handledLevels: Set<AlertLevel> = emptySet(),
    val lastRemainingMeters: Double? = null,
    val lastFixAtMillis: Long? = null,
) {
    val durationMillis: Long? get() = if (startedAtMillis != null && endedAtMillis != null) endedAtMillis - startedAtMillis else null
}

data class AlertEvent(
    val id: Long = 0,
    val journeyId: Long,
    val level: AlertLevel,
    val trigger: AlertTrigger,
    val triggeredAtMillis: Long,
    val remainingMeters: Double,
    val etaSeconds: Long?,
    val acknowledgedAtMillis: Long? = null,
)

data class JourneyWithEvents(val journey: Journey, val events: List<AlertEvent>)
