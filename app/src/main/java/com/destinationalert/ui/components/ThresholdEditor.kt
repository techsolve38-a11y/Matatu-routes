package com.destinationalert.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.destinationalert.R
import com.destinationalert.data.settings.DistanceUnit
import com.destinationalert.domain.model.AlertLevel
import com.destinationalert.domain.model.AlertThreshold
import com.destinationalert.util.Formatters
import kotlin.math.abs
import kotlin.math.roundToInt

object ThresholdSteps {
    val distances = listOf(100, 150, 200, 300, 400, 500, 750, 1000, 1500, 2000, 3000, 4000, 5000, 8000, 10000, 15000, 20000)
    /** null = ETA condition off for this level. */
    val etas: List<Int?> = listOf(null, 30, 60, 90, 120, 180, 240, 300, 420, 480, 600, 900, 1200, 1800)

    fun nearestDistanceIndex(m: Int) = distances.indices.minBy { abs(distances[it] - m) }
    fun nearestEtaIndex(s: Int?) = if (s == null) 0 else etas.indices.drop(1).minBy { abs(etas[it]!! - s) }
}

@Composable
fun levelTitle(level: AlertLevel): String = stringResource(
    when (level) {
        AlertLevel.EARLY -> R.string.level_early
        AlertLevel.PREPARE -> R.string.level_prepare
        AlertLevel.FINAL -> R.string.level_final
    },
)

@Composable
fun ThresholdEditor(
    threshold: AlertThreshold,
    units: DistanceUnit,
    etaAlertsEnabled: Boolean,
    onChange: (AlertThreshold) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var distanceIdx by remember(threshold.distanceMeters) { mutableFloatStateOf(ThresholdSteps.nearestDistanceIndex(threshold.distanceMeters).toFloat()) }
    var etaIdx by remember(threshold.etaSeconds) { mutableFloatStateOf(ThresholdSteps.nearestEtaIndex(threshold.etaSeconds).toFloat()) }
    val distance = ThresholdSteps.distances[distanceIdx.roundToInt()]
    val eta = ThresholdSteps.etas[etaIdx.roundToInt()]

    Card(modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = MaterialTheme.shapes.medium) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(levelTitle(threshold.level), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Switch(checked = threshold.enabled, onCheckedChange = { onChange(threshold.copy(enabled = it)) })
            }
            if (threshold.enabled) {
                val distanceText = Formatters.distance(context, distance.toDouble(), units)
                Text(stringResource(R.string.threshold_distance, distanceText), style = MaterialTheme.typography.bodyMedium)
                Slider(
                    value = distanceIdx,
                    onValueChange = { distanceIdx = it },
                    onValueChangeFinished = { onChange(threshold.copy(distanceMeters = ThresholdSteps.distances[distanceIdx.roundToInt()])) },
                    valueRange = 0f..(ThresholdSteps.distances.size - 1).toFloat(),
                    steps = ThresholdSteps.distances.size - 2,
                    modifier = Modifier.semantics { contentDescription = distanceText },
                )
                if (etaAlertsEnabled) {
                    val etaText = eta?.let { Formatters.duration(context, it.toLong()) } ?: stringResource(R.string.threshold_eta_off)
                    Text(stringResource(R.string.threshold_eta, etaText), style = MaterialTheme.typography.bodyMedium)
                    Slider(
                        value = etaIdx,
                        onValueChange = { etaIdx = it },
                        onValueChangeFinished = { onChange(threshold.copy(etaSeconds = ThresholdSteps.etas[etaIdx.roundToInt()])) },
                        valueRange = 0f..(ThresholdSteps.etas.size - 1).toFloat(),
                        steps = ThresholdSteps.etas.size - 2,
                        modifier = Modifier.semantics { contentDescription = etaText },
                    )
                }
            }
        }
    }
}
