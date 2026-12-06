package com.destinationalert.domain.engine

import com.destinationalert.domain.model.GeoPoint
import kotlin.math.roundToLong

/**
 * Google Encoded Polyline Algorithm Format (precision 1e-5), as returned by the Routes API.
 * Used to persist routes compactly so route matching works offline.
 */
object PolylineCodec {

    fun decode(encoded: String): List<GeoPoint> {
        val points = ArrayList<GeoPoint>()
        var index = 0
        var lat = 0L
        var lng = 0L
        while (index < encoded.length) {
            val (dLat, next1) = decodeValue(encoded, index)
            val (dLng, next2) = decodeValue(encoded, next1)
            index = next2
            lat += dLat
            lng += dLng
            points += GeoPoint(lat / 1e5, lng / 1e5)
        }
        return points
    }

    fun encode(points: List<GeoPoint>): String {
        val sb = StringBuilder()
        var prevLat = 0L
        var prevLng = 0L
        for (p in points) {
            val lat = (p.latitude * 1e5).roundToLong()
            val lng = (p.longitude * 1e5).roundToLong()
            encodeValue(lat - prevLat, sb)
            encodeValue(lng - prevLng, sb)
            prevLat = lat
            prevLng = lng
        }
        return sb.toString()
    }

    private fun decodeValue(s: String, start: Int): Pair<Long, Int> {
        var result = 0L
        var shift = 0
        var i = start
        while (true) {
            require(i < s.length) { "Malformed polyline" }
            val b = s[i++].code - 63
            result = result or ((b and 0x1f).toLong() shl shift)
            shift += 5
            if (b < 0x20) break
        }
        val value = if (result and 1L != 0L) (result shr 1).inv() else result shr 1
        return value to i
    }

    private fun encodeValue(v: Long, sb: StringBuilder) {
        var value = if (v < 0) (v shl 1).inv() else v shl 1
        while (value >= 0x20) {
            sb.append(((0x20 or (value and 0x1f).toInt()) + 63).toChar())
            value = value shr 5
        }
        sb.append((value + 63).toInt().toChar())
    }
}
