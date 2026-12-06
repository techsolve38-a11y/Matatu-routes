package com.destinationalert.ui.arrival

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.destinationalert.R
import com.destinationalert.audio.AlertDispatcher
import com.destinationalert.domain.model.AlertLevel
import com.destinationalert.domain.repository.JourneyRepository
import com.destinationalert.service.JourneyController
import com.destinationalert.ui.components.levelTitle
import com.destinationalert.ui.theme.DestinationAlertTheme
import com.destinationalert.ui.theme.Navy900
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Full-screen alarm shown over the lock screen (via the alert notification's full-screen intent).
 * Deliberately minimal: one huge "Stop alarm" button, plus "I've got off" to complete the journey.
 */
@AndroidEntryPoint
class ArrivalAlertActivity : ComponentActivity() {
    @Inject lateinit var controller: JourneyController
    @Inject lateinit var journeys: JourneyRepository
    @Inject lateinit var dispatcher: AlertDispatcher

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val journeyId = intent.getLongExtra(EXTRA_JOURNEY_ID, -1L)
        val level = intent.getStringExtra(EXTRA_LEVEL)?.let { n -> AlertLevel.entries.firstOrNull { it.name == n } } ?: AlertLevel.FINAL
        var destinationName by androidx.compose.runtime.mutableStateOf("")
        lifecycleScope.launch { destinationName = journeys.get(journeyId)?.destination?.name.orEmpty() }

        setContent {
            val active by dispatcher.active.collectAsStateWithLifecycle()
            DestinationAlertTheme(darkTheme = true) {
                Column(
                    Modifier.fillMaxSize().background(Navy900).safeDrawingPadding().padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(Icons.Default.NotificationsActive, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(96.dp))
                    Spacer(Modifier.height(16.dp))
                    Text(levelTitle(level), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.tertiary, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(8.dp))
                    Text(destinationName, style = MaterialTheme.typography.displaySmall, color = androidx.compose.ui.graphics.Color.White, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(48.dp))
                    Button(
                        onClick = { stopAlarm(journeyId) },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.tertiary, contentColor = MaterialTheme.colorScheme.onTertiary),
                        modifier = Modifier.size(220.dp),
                    ) {
                        Text(stringResource(R.string.action_stop_alarm), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                    }
                    Spacer(Modifier.height(32.dp))
                    TextButton(onClick = { complete(journeyId) }, modifier = Modifier.fillMaxWidth().height(64.dp)) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = androidx.compose.ui.graphics.Color.White)
                        Spacer(Modifier.size(8.dp))
                        Text(stringResource(R.string.arrival_got_off), color = androidx.compose.ui.graphics.Color.White, style = MaterialTheme.typography.titleMedium)
                    }
                    if (active == null) {
                        Text(stringResource(R.string.arrival_alarm_stopped), color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.7f))
                    }
                }
            }
        }
    }

    private fun stopAlarm(journeyId: Long) {
        lifecycleScope.launch {
            if (journeyId > 0) controller.acknowledgeAlert(journeyId) else dispatcher.stop()
            dismiss()
        }
    }

    private fun complete(journeyId: Long) {
        lifecycleScope.launch {
            if (journeyId > 0) controller.complete(journeyId) else dispatcher.stop()
            dismiss()
        }
    }

    /** Closes the alarm screen; the phone stays locked (no unlock prompt just to silence it). */
    private fun dismiss() = finish()

    companion object {
        const val EXTRA_JOURNEY_ID = "journey_id"
        const val EXTRA_LEVEL = "level"
        fun intent(context: Context, journeyId: Long, level: AlertLevel) =
            Intent(context, ArrivalAlertActivity::class.java)
                .putExtra(EXTRA_JOURNEY_ID, journeyId)
                .putExtra(EXTRA_LEVEL, level.name)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)
    }
}
