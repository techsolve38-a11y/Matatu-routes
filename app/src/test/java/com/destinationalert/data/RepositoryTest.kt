package com.destinationalert.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.destinationalert.data.local.AppDatabase
import com.destinationalert.data.repository.Clock
import com.destinationalert.data.repository.RoomDestinationRepository
import com.destinationalert.data.repository.RoomJourneyRepository
import com.destinationalert.domain.engine.JourneyStatus
import com.destinationalert.domain.model.AlertConfig
import com.destinationalert.domain.model.AlertEvent
import com.destinationalert.domain.model.AlertLevel
import com.destinationalert.domain.model.AlertTrigger
import com.destinationalert.domain.model.Destination
import com.destinationalert.domain.model.GeoPoint
import com.destinationalert.domain.model.Journey
import com.destinationalert.domain.model.LocationSample
import com.destinationalert.domain.model.Route
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RepositoryTest {
    private lateinit var db: AppDatabase
    private lateinit var destinations: RoomDestinationRepository
    private lateinit var journeys: RoomJourneyRepository
    private var now = 1_700_000_000_000L
    private val clock = Clock { now }
    private val westlands = Destination(name = "Westlands", point = GeoPoint(-1.2676, 36.8108))

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        destinations = RoomDestinationRepository(db.destinationDao(), clock)
        journeys = RoomJourneyRepository(db.journeyDao(), db.alertEventDao(), db.journeyLocationDao())
    }

    @After
    fun tearDown() = db.close()

    private fun journey(destination: Destination, route: Route? = null) = Journey(
        destination = destination,
        status = JourneyStatus.ACTIVE,
        alertConfig = AlertConfig.DEFAULT,
        route = route,
        createdAtMillis = now,
        startedAtMillis = now,
    )

    @Test
    fun destinationsAreDeduplicatedByCoordinatesAndPlaceId() = runTest {
        val a = destinations.upsert(westlands.copy(lastUsedAtMillis = now))
        val b = destinations.upsert(westlands.copy(name = "Westlands stage", lastUsedAtMillis = now + 1))
        assertThat(b).isEqualTo(a)
        val c = destinations.upsert(Destination(name = "KU", point = GeoPoint(-1.18, 36.93), placeId = "p1"))
        val d = destinations.upsert(Destination(name = "Kenyatta University", point = GeoPoint(-1.1801, 36.9301), placeId = "p1"))
        assertThat(d).isEqualTo(c)
        assertThat(destinations.observeRecent(10).first().map { it.name }).containsExactly("Westlands stage")
    }

    @Test
    fun savedFlagIsNotLostOnReuseButCanBeExplicitlyCleared() = runTest {
        val id = destinations.upsert(westlands.copy(isSaved = true))
        destinations.upsert(westlands.copy(isSaved = false, lastUsedAtMillis = now))
        assertThat(destinations.get(id)!!.isSaved).isTrue()
        destinations.upsert(destinations.get(id)!!.copy(isSaved = false))
        assertThat(destinations.observeSaved().first()).isEmpty()
    }

    @Test
    fun journeyRoundTripsWithRouteRulesAndHandledLevels() = runTest {
        val destId = destinations.upsert(westlands)
        val route = Route(listOf(GeoPoint(-1.2864, 36.825), GeoPoint(-1.28, 36.817), GeoPoint(-1.2676, 36.8108)), 600, 3200.0)
        val id = journeys.create(journey(westlands.copy(id = destId), route))
        journeys.updateProgress(id, 850.0, now, setOf(AlertLevel.EARLY, AlertLevel.PREPARE))

        val restored = journeys.getActive()!!
        assertThat(restored.id).isEqualTo(id)
        assertThat(restored.handledLevels).containsExactly(AlertLevel.EARLY, AlertLevel.PREPARE)
        assertThat(restored.lastRemainingMeters).isEqualTo(850.0)
        assertThat(restored.alertConfig).isEqualTo(AlertConfig.DEFAULT)
        assertThat(restored.route!!.points).hasSize(3)
        assertThat(restored.route!!.durationSeconds).isEqualTo(600)
        assertThat(restored.route!!.points.last().latitude).isWithin(1e-5).of(-1.2676)
    }

    @Test
    fun statusTransitionsMoveJourneyIntoHistoryWithAlerts() = runTest {
        val id = journeys.create(journey(westlands))
        journeys.recordAlert(AlertEvent(journeyId = id, level = AlertLevel.FINAL, trigger = AlertTrigger.DISTANCE, triggeredAtMillis = now + 60_000, remainingMeters = 280.0, etaSeconds = null))
        journeys.acknowledgeAlerts(id, now + 70_000)
        now += 120_000
        journeys.updateStatus(id, JourneyStatus.COMPLETED, now)

        assertThat(journeys.getActive()).isNull()
        val history = journeys.observeHistory().first()
        assertThat(history).hasSize(1)
        val (j, events) = history.single()
        assertThat(j.status).isEqualTo(JourneyStatus.COMPLETED)
        assertThat(j.durationMillis).isEqualTo(120_000)
        assertThat(events.single().acknowledgedAtMillis).isEqualTo(now - 50_000)
    }

    @Test
    fun journeySurvivesDeletionOfItsSavedDestination() = runTest {
        val destId = destinations.upsert(westlands)
        val id = journeys.create(journey(westlands.copy(id = destId)))
        destinations.delete(destId)
        val j = journeys.get(id)!!
        assertThat(j.destination.name).isEqualTo("Westlands")
        assertThat(j.destination.id).isEqualTo(0)
    }

    @Test
    fun breadcrumbsAreThrottledAndPurged() = runTest {
        val id = journeys.create(journey(westlands))
        repeat(10) { i -> journeys.recordLocation(id, LocationSample(GeoPoint(-1.28, 36.82), 10f, 10f, null, now + i * 5_000L)) }
        assertThat(db.journeyLocationDao().forJourney(id)).hasSize(2) // t=0 and t=30s
        journeys.purgeLocationsOlderThan(now + 31_000)
        assertThat(db.journeyLocationDao().forJourney(id)).isEmpty()
    }

    @Test
    fun deleteHistoryKeepsActiveJourney() = runTest {
        val done = journeys.create(journey(westlands))
        journeys.updateStatus(done, JourneyStatus.CANCELLED, now)
        val active = journeys.create(journey(westlands))
        journeys.deleteHistory()
        assertThat(journeys.observeHistory().first()).isEmpty()
        assertThat(journeys.getActive()!!.id).isEqualTo(active)
    }
}
