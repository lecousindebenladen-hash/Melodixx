package com.melodix.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.melodix.app.data.PlaylistSummary
import com.melodix.app.data.PlaylistTarget
import com.melodix.app.data.YoutubeSearchState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YoutubeSearchSheet(
    state: YoutubeSearchState,
    playlists: List<PlaylistSummary>,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onToggleTrack: (String) -> Unit,
    onSelectAll: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onInstall: (PlaylistTarget) -> Unit
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val selectedCount = state.results.count { it.selected }
    var askPlaylistStep by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Panel
    ) {
        if (!askPlaylistStep) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Recherche YouTube",
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Fermer", tint = Muted)
                    }
                }
                Text(
                    "Recherche un titre ou un artiste sur YouTube, vérifie sa durée et importe la piste complète dans une playlist.",
                    color = Muted,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(12.dp))

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = state.query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        placeholder = { Text("Titre, artiste…", color = Muted, fontSize = 14.sp) },
                        leadingIcon = { Icon(Icons.Rounded.Search, null, tint = Muted) },
                        trailingIcon = {
                            if (state.query.isNotEmpty()) {
                                IconButton(onClick = { onQueryChange("") }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Effacer", tint = Muted)
                                }
                            }
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = {
                            keyboard?.hide()
                            onSearch()
                        }),
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Accent,
                            unfocusedBorderColor = Muted,
                            focusedContainerColor = Ink,
                            unfocusedContainerColor = Ink
                        )
                    )
                    Button(
                        onClick = {
                            keyboard?.hide()
                            onSearch()
                        },
                        enabled = !state.isSearching && state.query.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Ink),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
                    ) {
                        Text("Chercher", fontWeight = FontWeight.Bold)
                    }
                }

                if (state.isSearching) {
                    Spacer(Modifier.height(14.dp))
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = Accent,
                        trackColor = Ink
                    )
                    Spacer(Modifier.height(6.dp))
                    Text("Recherche sur YouTube en cours…", color = Muted, fontSize = 12.sp)
                }

                if (!state.error.isNullOrBlank()) {
                    Spacer(Modifier.height(12.dp))
                    Surface(
                        color = Color(0xFF3A1E1E),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            state.error,
                            color = Color(0xFFFF9E9E),
                            fontSize = 12.sp,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                if (state.results.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${state.results.size} résultat(s)",
                            color = Muted,
                            fontSize = 12.sp,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { onSelectAll(selectedCount != state.results.size) }) {
                            Text(
                                if (selectedCount == state.results.size) "Tout décocher" else "Tout cocher",
                                color = Accent,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }

            if (state.results.isNotEmpty()) {
                LazyColumn(
                    Modifier.fillMaxWidth().heightIn(max = 360.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    items(state.results, key = { it.id }) { item ->
                        OnlineTrackSelectRow(item = item, onToggle = { onToggleTrack(item.id) })
                    }
                }
            } else {
                Spacer(Modifier.height(18.dp))
            }

            Row(
                Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Fermer", color = Muted)
                }
                Button(
                    onClick = { askPlaylistStep = true },
                    enabled = selectedCount > 0 && !state.isSearching,
                    modifier = Modifier.weight(1.4f),
                    colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Ink),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.CheckCircle, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Installer ($selectedCount)", fontWeight = FontWeight.Bold)
                }
            }
        } else {
            PlaylistTargetStep(
                playlists = playlists,
                onBack = { askPlaylistStep = false },
                onConfirm = onInstall
            )
        }
    }
}
