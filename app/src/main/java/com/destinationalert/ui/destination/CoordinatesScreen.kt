package com.destinationalert.ui.destination

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.destinationalert.R
import com.destinationalert.domain.model.Destination
import com.destinationalert.domain.model.GeoPoint
import com.destinationalert.location.LocationPermissions
import com.destinationalert.ui.components.AppTopBar
import com.destinationalert.ui.components.PrimaryButton
import com.destinationalert.ui.components.SecondaryButton
import kotlinx.coroutines.launch
import java.util.Locale

/** Parses "lat, lon" or separate fields; accepts decimal degrees only. Visible for testing. */
object CoordinateParser {
    fun parse(lat: String, lon: String): GeoPoint? {
        val la = lat.trim().replace(',', '.').toDoubleOrNull() ?: return null
        val lo = lon.trim().replace(',', '.').toDoubleOrNull() ?: return null
        if (la !in -90.0..90.0 || lo !in -180.0..180.0) return null
        if (la == 0.0 && lo == 0.0) return null
        return GeoPoint(la, lo)
    }

    /** Parses a pasted "lat, lon" pair (e.g. copied from a maps app). */
    fun parsePair(text: String): GeoPoint? {
        val parts = text.trim().split(Regex("[,\\s]+")).filter { it.isNotBlank() }
        return if (parts.size == 2) parse(parts[0], parts[1]) else null
    }
}

/** Manual coordinate entry — works fully offline, without Google Maps. */
@Composable
fun CoordinatesScreen(
    onBack: () -> Unit,
    onPicked: (Destination) -> Unit,
    viewModel: MapPickerViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by rememberSaveable { mutableStateOf("") }
    var lat by rememberSaveable { mutableStateOf("") }
    var lon by rememberSaveable { mutableStateOf("") }
    var locating by rememberSaveable { mutableStateOf(false) }
    val pasted = CoordinateParser.parsePair(lat)
    if (pasted != null && lon.isBlank()) {
        lat = String.format(Locale.US, "%.6f", pasted.latitude)
        lon = String.format(Locale.US, "%.6f", pasted.longitude)
    }
    val point = CoordinateParser.parse(lat, lon)
    val defaultName = stringResource(R.string.map_pinned_location)

    Scaffold(topBar = { AppTopBar(stringResource(R.string.search_coordinates), onBack) }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(20.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(stringResource(R.string.coords_explainer), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.coords_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(
                lat, { lat = it }, label = { Text(stringResource(R.string.coords_lat)) }, singleLine = true,
                placeholder = { Text("-1.2864") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                isError = lat.isNotBlank() && lat.replace(',', '.').toDoubleOrNull()?.let { it !in -90.0..90.0 } ?: lat.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                lon, { lon = it }, label = { Text(stringResource(R.string.coords_lon)) }, singleLine = true,
                placeholder = { Text("36.8172") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                isError = lon.isNotBlank() && lon.replace(',', '.').toDoubleOrNull()?.let { it !in -180.0..180.0 } ?: lon.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            )
            if (LocationPermissions.hasFine(context) || LocationPermissions.hasCoarse(context)) {
                SecondaryButton(
                    text = stringResource(if (locating) R.string.coords_locating else R.string.coords_use_current),
                    icon = Icons.Default.MyLocation,
                    enabled = !locating,
                    onClick = {
                        locating = true
                        scope.launch {
                            viewModel.locationProvider.currentLocation()?.let {
                                lat = String.format(Locale.US, "%.6f", it.point.latitude)
                                lon = String.format(Locale.US, "%.6f", it.point.longitude)
                            }
                            locating = false
                        }
                    },
                )
            }
            PrimaryButton(
                text = stringResource(R.string.coords_continue),
                icon = Icons.Default.Check,
                enabled = point != null,
                onClick = { point?.let { onPicked(Destination(name = name.trim().ifBlank { defaultName }, point = it)) } },
            )
        }
    }
}
