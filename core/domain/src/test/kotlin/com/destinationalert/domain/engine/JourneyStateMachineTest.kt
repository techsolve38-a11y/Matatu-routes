package com.destinationalert.domain.engine

import com.destinationalert.domain.engine.JourneyEvent.ARRIVAL_DETECTED
import com.destinationalert.domain.engine.JourneyEvent.CANCEL
import com.destinationalert.domain.engine.JourneyEvent.COMPLETE
import com.destinationalert.domain.engine.JourneyEvent.PAUSE
import com.destinationalert.domain.engine.JourneyEvent.RESUME
import com.destinationalert.domain.engine.JourneyEvent.START
import com.destinationalert.domain.engine.JourneyStatus.ACTIVE
import com.destinationalert.domain.engine.JourneyStatus.ARRIVED
import com.destinationalert.domain.engine.JourneyStatus.CANCELLED
import com.destinationalert.domain.engine.JourneyStatus.COMPLETED
import com.destinationalert.domain.engine.JourneyStatus.PAUSED
import com.destinationalert.domain.engine.JourneyStatus.PLANNED
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class JourneyStateMachineTest {

    private fun move(from: JourneyStatus, e: JourneyEvent) = JourneyStateMachine.transition(from, e)

    @Test
    fun `happy path planned to completed`() {
        assertThat(move(PLANNED, START)).isEqualTo(TransitionResult.Moved(PLANNED, ACTIVE))
        assertThat(move(ACTIVE, ARRIVAL_DETECTED)).isEqualTo(TransitionResult.Moved(ACTIVE, ARRIVED))
        assertThat(move(ARRIVED, COMPLETE)).isEqualTo(TransitionResult.Moved(ARRIVED, COMPLETED))
    }

    @Test
    fun `pause and resume`() {
        assertThat(move(ACTIVE, PAUSE)).isEqualTo(TransitionResult.Moved(ACTIVE, PAUSED))
        assertThat(move(PAUSED, RESUME)).isEqualTo(TransitionResult.Moved(PAUSED, ACTIVE))
    }

    @Test
    fun `every non terminal state can be cancelled`() {
        JourneyStatus.entries.filterNot { it.isTerminal }.forEach {
            assertThat(move(it, CANCEL)).isEqualTo(TransitionResult.Moved(it, CANCELLED))
        }
    }

    @Test
    fun `terminal states accept no events`() {
        listOf(COMPLETED, CANCELLED).forEach { s ->
            JourneyEvent.entries.forEach { e -> assertThat(move(s, e)).isInstanceOf(TransitionResult.Invalid::class.java) }
        }
    }

    @Test
    fun `invalid transitions are reported`() {
        assertThat(move(PLANNED, PAUSE)).isEqualTo(TransitionResult.Invalid(PLANNED, PAUSE))
        assertThat(move(PAUSED, ARRIVAL_DETECTED)).isInstanceOf(TransitionResult.Invalid::class.java)
        assertThat(move(ACTIVE, START)).isInstanceOf(TransitionResult.Invalid::class.java)
        assertThat(move(ARRIVED, PAUSE)).isInstanceOf(TransitionResult.Invalid::class.java)
    }

    @Test
    fun `monitoring flags`() {
        assertThat(ACTIVE.isMonitoring).isTrue()
        assertThat(ARRIVED.isMonitoring).isTrue()
        assertThat(PAUSED.isMonitoring).isFalse()
        assertThat(PLANNED.isMonitoring).isFalse()
    }
}
