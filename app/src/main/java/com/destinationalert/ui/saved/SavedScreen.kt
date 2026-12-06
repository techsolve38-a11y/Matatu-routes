package com.destinationalert.ui.saved

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.destinationalert.R
import com.destinationalert.domain.model.Destination
import com.destinationalert.domain.repository.DestinationRepository
import com.destinationalert.ui.components.AppTopBar
import com.destinationalert.ui.components.EmptyState
import com.destinationalert.ui.components.ListRow
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SavedViewModel @Inject constructor(private val repo: DestinationRepository) : ViewModel() {
    val saved = repo.observeSaved().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    fun rename(d: Destination, name: String) = viewModelScope.launch { if (name.isNotBlank()) repo.rename(d.id, name) }
    fun unsave(d: Destination) = viewModelScope.launch { repo.setSaved(d.id, false) }
}

@Composable
fun SavedScreen(onBack: () -> Unit, onDestination: (Destination) -> Unit, viewModel: SavedViewModel = hiltViewModel()) {
    val saved by viewModel.saved.collectAsStateWithLifecycle()
    var renaming by remember { mutableStateOf<Destination?>(null) }
    Scaffold(topBar = { AppTopBar(stringResource(R.string.saved_title), onBack) }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp)) {
            if (saved.isEmpty()) item { EmptyState(stringResource(R.string.saved_empty)) }
            items(saved, key = { it.id }) { d ->
                var menu by remember { mutableStateOf(false) }
                ListRow(d.name, d.address, Icons.Default.Bookmark, onClick = { onDestination(d) }, trailing = {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.cd_more)) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.action_rename)) }, onClick = { menu = false; renaming = d })
                        DropdownMenuItem(text = { Text(stringResource(R.string.action_remove)) }, onClick = { menu = false; viewModel.unsave(d) })
                    }
                })
            }
        }
    }
    renaming?.let { d ->
        var name by remember(d.id) { mutableStateOf(d.name) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text(stringResource(R.string.action_rename)) },
            text = { OutlinedTextField(name, { name = it }, singleLine = true) },
            confirmButton = { TextButton(onClick = { viewModel.rename(d, name); renaming = null }) { Text(stringResource(R.string.action_save)) } },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text(stringResource(R.string.action_close)) } },
        )
    }
}
