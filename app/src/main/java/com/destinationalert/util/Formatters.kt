package com.destinationalert.util

import android.content.Context
import com.destinationalert.R
import com.destinationalert.data.settings.DistanceUnit
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** Pure formatting helpers (unit-tested). */
object Formatters {
    private const val METERS_PER_MILE = 1609.344
    private const val FEET_PER_METER = 3.28084

    fun distance(context: Context, meters: Double, units: DistanceUnit): String = when (units) {
        DistanceUnit.METRIC -> if (meters < 1000) {
            context.getString(R.string.fmt_meters, roundTo(meters, if (meters < 200) 10 else 50))
        } else {
            context.getString(R.string.fmt_km, oneDecimal(meters / 1000.0, context))
        }
        DistanceUnit.IMPERIAL -> if (meters < 0.1 * METERS_PER_MILE) {
            context.getString(R.string.fmt_feet, roundTo(meters * FEET_PER_METER, 50))
        } else {
            context.getString(R.string.fmt_miles, oneDecimal(meters / METERS_PER_MILE, context))
        }
    }

    /** Distance phrased for speech in the voice language context. */
    fun spokenDistance(voiceContext: Context, meters: Double, units: DistanceUnit): String = when (units) {
        DistanceUnit.METRIC -> if (meters < 1000) {
            voiceContext.getString(R.string.spoken_meters, roundTo(meters, 50).coerceAtLeast(50))
        } else {
            voiceContext.getString(R.string.spoken_km, oneDecimal(meters / 1000.0, voiceContext))
        }
        DistanceUnit.IMPERIAL -> voiceContext.getString(R.string.spoken_miles, oneDecimal(meters / METERS_PER_MILE, voiceContext))
    }

    fun duration(context: Context, seconds: Long): String {
        val minutes = (seconds / 60.0).roundToLong()
        return when {
            seconds < 60 -> context.getString(R.string.fmt_under_minute)
            minutes < 60 -> context.getString(R.string.fmt_minutes, minutes)
            else -> context.getString(R.string.fmt_hours_minutes, minutes / 60, minutes % 60)
        }
    }

    fun clockTime(context: Context, epochMillis: Long): String =
        DateFormat.getTimeInstance(DateFormat.SHORT, locale(context)).format(Date(epochMillis))

    fun dateTime(context: Context, epochMillis: Long): String =
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale(context)).format(Date(epochMillis))

    fun roundTo(value: Double, step: Int): Int = ((value / step).roundToInt() * step)

    private fun oneDecimal(v: Double, context: Context): String = String.format(locale(context), "%.1f", v)

    private fun locale(context: Context): Locale = context.resources.configuration.locales[0]
}
