package com.destinationalert.data

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.destinationalert.data.local.AppDatabase
import com.destinationalert.data.settings.DistanceUnit
import com.destinationalert.data.settings.LevelAudio
import com.destinationalert.data.settings.SettingsRepository
import com.destinationalert.data.settings.UserPreferences
import com.destinationalert.domain.model.AlertConfig
import com.destinationalert.domain.model.AlertLevel
import com.destinationalert.domain.model.AlertThreshold
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsRepositoryTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var db: AppDatabase
    private val scope = TestScope(UnconfinedTestDispatcher())
    private lateinit var repo: SettingsRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val store = PreferenceDataStoreFactory.create(scope = scope.backgroundScope) { tmp.newFile("prefs.preferences_pb") }
        repo = SettingsRepository(store, db.audioProfileDao())
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun defaultsMatchRecommendedThresholds() = runTest {
        val p = repo.current()
        assertThat(p.alertConfig).isEqualTo(AlertConfig.DEFAULT)
        assertThat(p.units).isEqualTo(DistanceUnit.METRIC)
        assertThat(p.onboardingCompleted).isFalse()
        assertThat(p.keepBreadcrumbs).isFalse()
    }

    @Test
    fun thresholdsAreSanitisedAndPersisted() = runTest {
        repo.setThreshold(AlertThreshold(AlertLevel.FINAL, distanceMeters = 5, etaSeconds = 99_999, enabled = true))
        val t = repo.current().alertConfig.threshold(AlertLevel.FINAL)!!
        assertThat(t.distanceMeters).isEqualTo(UserPreferences.DISTANCE_RANGE_METERS.first)
        assertThat(t.etaSeconds).isEqualTo(UserPreferences.ETA_RANGE_SECONDS.last)
        repo.setThreshold(AlertThreshold(AlertLevel.EARLY, 3000, null, enabled = false))
        val early = repo.current().alertConfig.threshold(AlertLevel.EARLY)!!
        assertThat(early.etaSeconds).isNull()
        assertThat(early.enabled).isFalse()
        repo.resetThresholds()
        assertThat(repo.current().alertConfig).isEqualTo(AlertConfig.DEFAULT)
    }

    @Test
    fun levelAudioIsStoredInRoomAndMergedWithDefaults() = runTest {
        repo.setLevelAudio(AlertLevel.FINAL, LevelAudio("asset:7", volume = 2f, repeatCount = 99, vibrate = false, speak = false))
        val p = repo.current()
        val final = p.audioFor(AlertLevel.FINAL)
        assertThat(final.soundKey).isEqualTo("asset:7")
        assertThat(final.volume).isEqualTo(1f)
        assertThat(final.repeatCount).isEqualTo(10)
        assertThat(p.audioFor(AlertLevel.EARLY)).isEqualTo(UserPreferences.DEFAULT_LEVEL_AUDIO[AlertLevel.EARLY])
    }

    @Test
    fun clearAllRestoresDefaults() = runTest {
        repo.setUnits(DistanceUnit.IMPERIAL)
        repo.setOnboardingCompleted(true)
        repo.setLevelAudio(AlertLevel.EARLY, LevelAudio("none", 1f, 1, true, true))
        repo.clearAll()
        val p = repo.current()
        assertThat(p.units).isEqualTo(DistanceUnit.METRIC)
        assertThat(p.onboardingCompleted).isFalse()
        assertThat(p.levelAudio).isEqualTo(UserPreferences.DEFAULT_LEVEL_AUDIO)
    }
}
