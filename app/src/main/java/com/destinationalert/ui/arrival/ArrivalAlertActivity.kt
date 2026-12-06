package com.destinationalert.ui.arrival

import android.content.Context
import android.content.Intent
import androidx.activity.ComponentActivity
import com.destinationalert.domain.model.AlertLevel

class ArrivalAlertActivity : ComponentActivity() {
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
