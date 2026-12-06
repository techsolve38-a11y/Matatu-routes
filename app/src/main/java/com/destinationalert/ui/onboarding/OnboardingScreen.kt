package com.destinationalert.ui.onboarding

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.destinationalert.R
import com.destinationalert.data.settings.SettingsRepository
import com.destinationalert.location.LocationPermissions
import com.destinationalert.ui.components.PrimaryButton
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class OnboardingViewModel @Inject constructor(private val settings: SettingsRepository) : ViewModel() {
    fun finish(onDone: () -> Unit) = viewModelScope.launch {
        settings.setOnboardingCompleted(true)
        onDone()
    }
}

private data class Page(val icon: ImageVector, val title: Int, val body: Int)

private val pages = listOf(
    Page(Icons.Default.DirectionsBus, R.string.onb1_title, R.string.onb1_body),
    Page(Icons.Default.Lock, R.string.onb2_title, R.string.onb2_body),
    Page(Icons.Default.CloudOff, R.string.onb3_title, R.string.onb3_body),
    Page(Icons.Default.LocationOn, R.string.onb4_title, R.string.onb4_body),
)

@Composable
fun OnboardingScreen(onDone: () -> Unit, viewModel: OnboardingViewModel = hiltViewModel()) {
    var index by rememberSaveable { mutableIntStateOf(0) }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        viewModel.finish(onDone)
    }
    val page = pages[index]
    val last = index == pages.lastIndex
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.align(Alignment.End)) {
            if (!last) TextButton(onClick = { index = pages.lastIndex }) { Text(stringResource(R.string.onb_skip)) }
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.size(140.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(page.icon, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(72.dp))
                }
            }
            Spacer(Modifier.height(32.dp))
            Text(stringResource(page.title), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            Text(stringResource(page.body), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 16.dp)) {
            pages.indices.forEach { i ->
                Surface(shape = CircleShape, color = if (i == index) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.size(10.dp)) {}
            }
        }
        if (last) {
            PrimaryButton(stringResource(R.string.onb_allow), { permissions.launch(LocationPermissions.journeyPermissions) }, icon = Icons.Default.NotificationsActive)
            TextButton(onClick = { viewModel.finish(onDone) }, modifier = Modifier.padding(top = 8.dp)) { Text(stringResource(R.string.onb_later)) }
        } else {
            PrimaryButton(stringResource(R.string.onb_next), { index++ })
        }
    }
}
