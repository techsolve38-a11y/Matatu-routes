package com.destinationalert.ui.destination

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.EditLocationAlt
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import com.destinationalert.BuildConfig
import com.destinationalert.R
import com.destinationalert.domain.model.Destination
import com.destinationalert.domain.model.GeoPoint
import com.destinationalert.domain.repository.LocationProvider
import com.destinationalert.location.LocationPermissions
import com.destinationalert.ui.components.AppTopBar
import com.destinationalert.ui.components.InfoCard
import com.destinationalert.ui.components.PrimaryButton
import com.destinationalert.ui.components.SecondaryButton
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.rememberCameraPositionState
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Locale
import javax.inject.Inject

@HiltViewModel
class MapPickerViewModel @Inject constructor(val locationProvider: LocationProvider) : ViewModel()

/** Nairobi CBD: default camera when no location is known. */
private val NAIROBI = LatLng(-1.2864, 36.8172)

@Composable
fun MapPickerScreen(
    initial: GeoPoint?,
    onBack: () -> Unit,
    onPicked: (Destination) -> Unit,
    onEnterCoordinates: () -> Unit,
    viewModel: MapPickerViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val camera = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(initial?.let { LatLng(it.latitude, it.longitude) } ?: NAIROBI, 15f)
    }
    val hasLocation = LocationPermissions.hasFine(context) || LocationPermissions.hasCoarse(context)
    LaunchedEffect(Unit) {
        if (initial == null && hasLocation) {
            viewModel.locationProvider.currentLocation()?.let {
                camera.animate(CameraUpdateFactory.newLatLngZoom(LatLng(it.point.latitude, it.point.longitude), 16f))
            }
        }
    }
    val mapsConfigured = BuildConfig.MAPS_API_KEY.isNotBlank()
    val pinnedName = stringResource(R.string.map_pinned_location)

    Scaffold(topBar = { AppTopBar(stringResource(R.string.map_title), onBack) }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            if (mapsConfigured) {
                GoogleMap(
                    modifier = Modifier.fillMaxSize(),
                    cameraPositionState = camera,
                    properties = MapProperties(isMyLocationEnabled = hasLocation),
                    uiSettings = MapUiSettings(zoomControlsEnabled = false, myLocationButtonEnabled = hasLocation, mapToolbarEnabled = false),
                )
                // Fixed centre pin: the user moves the map underneath it.
                Icon(
                    Icons.Default.Place,
                    contentDescription = stringResource(R.string.map_pin_cd),
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.align(Alignment.Center).size(52.dp).offset(y = (-26).dp),
                )
            } else {
                Column(Modifier.align(Alignment.Center).padding(24.dp)) {
                    InfoCard(stringResource(R.string.map_not_configured_title), stringResource(R.string.map_not_configured_body), Icons.Default.Map)
                }
            }
            Surface(
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding(),
                tonalElevation = 3.dp,
                shadowElevation = 8.dp,
                shape = MaterialTheme.shapes.large,
            ) {
                Column(Modifier.padding(16.dp)) {
                    if (mapsConfigured) {
                        val t = camera.position.target
                        Text(
                            String.format(Locale.US, "%.5f, %.5f", t.latitude, t.longitude),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        PrimaryButton(
                            text = stringResource(R.string.map_use_location),
                            icon = Icons.Default.Check,
                            onClick = { onPicked(Destination(name = pinnedName, point = GeoPoint(t.latitude, t.longitude))) },
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    SecondaryButton(stringResource(R.string.search_coordinates), onEnterCoordinates, Modifier.padding(top = 8.dp), Icons.Default.EditLocationAlt)
                }
            }
        }
    }
}
