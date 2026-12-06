package com.destinationalert.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.destinationalert.R
import com.destinationalert.ui.components.AppTopBar
import com.destinationalert.ui.components.PrimaryButton
import com.destinationalert.ui.components.SectionHeader
import com.destinationalert.ui.theme.LocalStatusColors

@Composable
fun PrivacyScreen(onBack: () -> Unit, onDataDeleted: () -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()
    var confirm by remember { mutableStateOf(false) }
    Scaffold(topBar = { AppTopBar(stringResource(R.string.privacy_title), onBack) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp)) {
            Text(stringResource(R.string.privacy_summary), style = MaterialTheme.typography.bodyLarge)
            SectionHeader(stringResource(R.string.privacy_what_title))
            Text(stringResource(R.string.privacy_what_body), style = MaterialTheme.typography.bodyMedium)
            SectionHeader(stringResource(R.string.privacy_sharing_title))
            Text(stringResource(R.string.privacy_sharing_body), style = MaterialTheme.typography.bodyMedium)
            SectionHeader(stringResource(R.string.privacy_controls))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.privacy_breadcrumbs), style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(R.string.privacy_breadcrumbs_sub), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = prefs.keepBreadcrumbs, onCheckedChange = { viewModel.setKeepBreadcrumbs(it) })
            }
            PrimaryButton(
                stringResource(R.string.privacy_delete_all), { confirm = true }, Modifier.padding(vertical = 24.dp),
                icon = Icons.Default.DeleteForever, containerColor = LocalStatusColors.current.danger,
            )
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(R.string.privacy_delete_all)) },
            text = { Text(stringResource(R.string.privacy_delete_confirm)) },
            confirmButton = { TextButton(onClick = { confirm = false; viewModel.deleteAllData(onDataDeleted) }) { Text(stringResource(R.string.action_delete)) } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.action_close)) } },
        )
    }
}
