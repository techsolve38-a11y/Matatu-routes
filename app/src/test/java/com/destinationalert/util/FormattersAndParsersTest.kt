package com.destinationalert.util

import android.content.Context
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.destinationalert.audio.SoundKey
import com.destinationalert.data.settings.DistanceUnit
import com.destinationalert.domain.model.AlertLevel
import com.destinationalert.service.GeofenceManager
import com.destinationalert.ui.components.ThresholdSteps
import com.destinationalert.ui.destination.CoordinateParser
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale

@RunWith(AndroidJUnit4::class)
class FormattersAndParsersTest {
    private val en: Context = ApplicationProvider.getApplicationContext<Context>().let { ctx ->
        ctx.createConfigurationContext(Configuration(ctx.resources.configuration).apply { setLocale(Locale.ENGLISH) })
    }
    private val sw: Context = en.createConfigurationContext(Configuration(en.resources.configuration).apply { setLocale(Locale.forLanguageTag("sw")) })

    @Test
    fun metricDistances() {
        assertThat(Formatters.distance(en, 87.0, DistanceUnit.METRIC)).isEqualTo("90 m")
        assertThat(Formatters.distance(en, 640.0, DistanceUnit.METRIC)).isEqualTo("650 m")
        assertThat(Formatters.distance(en, 1_249.0, DistanceUnit.METRIC)).isEqualTo("1.2 km")
        assertThat(Formatters.distance(en, 12_960.0, DistanceUnit.METRIC)).isEqualTo("13.0 km")
    }

    @Test
    fun imperialDistances() {
        assertThat(Formatters.distance(en, 100.0, DistanceUnit.IMPERIAL)).isEqualTo("350 ft")
        assertThat(Formatters.distance(en, 1_609.344, DistanceUnit.IMPERIAL)).isEqualTo("1.0 mi")
    }

    @Test
    fun durations() {
        assertThat(Formatters.duration(en, 20)).isEqualTo("under 1 min")
        assertThat(Formatters.duration(en, 8 * 60)).isEqualTo("8 min")
        assertThat(Formatters.duration(en, 95 * 60)).isEqualTo("1 h 35 min")
    }

    @Test
    fun spokenDistancesAreLocalised() {
        assertThat(Formatters.spokenDistance(en, 1_000.0, DistanceUnit.METRIC)).isEqualTo("1.0 kilometres")
        assertThat(Formatters.spokenDistance(en, 20.0, DistanceUnit.METRIC)).isEqualTo("50 metres")
        assertThat(Formatters.spokenDistance(sw, 300.0, DistanceUnit.METRIC)).isEqualTo("mita 300")
    }

    @Test
    fun coordinateParsing() {
        assertThat(CoordinateParser.parse("-1.2864", "36.8172")!!.latitude).isEqualTo(-1.2864)
        assertThat(CoordinateParser.parse("-1,2864", "36,8172")!!.longitude).isEqualTo(36.8172)
        assertThat(CoordinateParser.parse("95", "36")).isNull()
        assertThat(CoordinateParser.parse("abc", "36")).isNull()
        assertThat(CoordinateParser.parse("0", "0")).isNull()
        assertThat(CoordinateParser.parsePair("-1.2864, 36.8172")!!.longitude).isEqualTo(36.8172)
        assertThat(CoordinateParser.parsePair("-1.2864 36.8172")).isNotNull()
        assertThat(CoordinateParser.parsePair("-1.2864")).isNull()
    }

    @Test
    fun soundKeys() {
        assertThat(SoundKey.parse("builtin:chime")).isEqualTo(SoundKey.Builtin("chime"))
        assertThat(SoundKey.parse("asset:12")).isEqualTo(SoundKey.Asset(12))
        assertThat(SoundKey.parse("system:alarm")).isEqualTo(SoundKey.SystemAlarm)
        assertThat(SoundKey.parse("none")).isEqualTo(SoundKey.None)
        // Corrupt values fall back to an audible default rather than silence.
        assertThat(SoundKey.parse("asset:x")).isEqualTo(SoundKey.Builtin("pulse"))
        assertThat(SoundKey.parse("???")).isEqualTo(SoundKey.Builtin("pulse"))
        assertThat(SoundKey.parse(SoundKey.Asset(5).key)).isEqualTo(SoundKey.Asset(5))
    }

    @Test
    fun geofenceRequestIds() {
        val id = GeofenceManager.requestId(42, AlertLevel.FINAL)
        assertThat(GeofenceManager.parse(id)).isEqualTo(42L to AlertLevel.FINAL)
        assertThat(GeofenceManager.parse("journey-x-FINAL")).isNull()
        assertThat(GeofenceManager.parse("other")).isNull()
    }

    @Test
    fun thresholdStepsCoverDefaults() {
        assertThat(ThresholdSteps.distances).containsAtLeast(300, 1000, 2000)
        assertThat(ThresholdSteps.etas).containsAtLeast(90, 240, 480)
        assertThat(ThresholdSteps.distances[ThresholdSteps.nearestDistanceIndex(1_100)]).isEqualTo(1000)
        assertThat(ThresholdSteps.etas[ThresholdSteps.nearestEtaIndex(null)]).isNull()
    }
}
