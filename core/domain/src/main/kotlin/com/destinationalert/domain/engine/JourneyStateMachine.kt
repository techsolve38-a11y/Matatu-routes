package com.destinationalert.domain.engine

/**
 * Journey lifecycle.
 *
 * ```
 *  PLANNED ──start──▶ ACTIVE ◀──resume── PAUSED
 *                       │  └────pause────▶  │
 *                       │ arrival detected  │
 *                       ▼                   │
 *                    ARRIVED                │
 *                       │ complete          │ complete
 *                       ▼                   ▼
 *                   COMPLETED  ◀────────────┘
 *
 *  any non-terminal ──cancel──▶ CANCELLED
 * ```
 * ACTIVE may also be completed directly (passenger ends the trip early, "I'm here").
 */
enum class JourneyStatus {
    PLANNED, ACTIVE, PAUSED, ARRIVED, COMPLETED, CANCELLED;

    val isTerminal: Boolean get() = this == COMPLETED || this == CANCELLED

    /** States in which the location service must keep running. */
    val isMonitoring: Boolean get() = this == ACTIVE || this == ARRIVED
}

enum class JourneyEvent { START, PAUSE, RESUME, ARRIVAL_DETECTED, COMPLETE, CANCEL }

sealed interface TransitionResult {
    data class Moved(val from: JourneyStatus, val to: JourneyStatus) : TransitionResult
    data class Invalid(val from: JourneyStatus, val event: JourneyEvent) : TransitionResult
}

object JourneyStateMachine {

    private val table: Map<Pair<JourneyStatus, JourneyEvent>, JourneyStatus> = mapOf(
        (JourneyStatus.PLANNED to JourneyEvent.START) to JourneyStatus.ACTIVE,
        (JourneyStatus.PLANNED to JourneyEvent.CANCEL) to JourneyStatus.CANCELLED,

        (JourneyStatus.ACTIVE to JourneyEvent.PAUSE) to JourneyStatus.PAUSED,
        (JourneyStatus.ACTIVE to JourneyEvent.ARRIVAL_DETECTED) to JourneyStatus.ARRIVED,
        (JourneyStatus.ACTIVE to JourneyEvent.COMPLETE) to JourneyStatus.COMPLETED,
        (JourneyStatus.ACTIVE to JourneyEvent.CANCEL) to JourneyStatus.CANCELLED,

        (JourneyStatus.PAUSED to JourneyEvent.RESUME) to JourneyStatus.ACTIVE,
        (JourneyStatus.PAUSED to JourneyEvent.COMPLETE) to JourneyStatus.COMPLETED,
        (JourneyStatus.PAUSED to JourneyEvent.CANCEL) to JourneyStatus.CANCELLED,

        (JourneyStatus.ARRIVED to JourneyEvent.COMPLETE) to JourneyStatus.COMPLETED,
        (JourneyStatus.ARRIVED to JourneyEvent.CANCEL) to JourneyStatus.CANCELLED,
    )

    fun transition(from: JourneyStatus, event: JourneyEvent): TransitionResult =
        table[from to event]?.let { TransitionResult.Moved(from, it) } ?: TransitionResult.Invalid(from, event)

    fun canApply(from: JourneyStatus, event: JourneyEvent): Boolean = table.containsKey(from to event)
}
