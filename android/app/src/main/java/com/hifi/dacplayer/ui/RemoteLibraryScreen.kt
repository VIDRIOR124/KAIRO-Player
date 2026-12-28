package com.hifi.dacplayer.ui

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hifi.dacplayer.connect.RemoteLibraryItem
import com.hifi.dacplayer.repo.DownloadStatus
import com.hifi.dacplayer.ui.theme.HiFiColors

private enum class RemoteLibSubTab(val label: String) {
    SONGS("Canciones"),
    ALBUMS("Álbumes"),
    ARTISTS("Artistas"),
    HIRES("Hi-Res / DSD")
}

private data class RemoteAlbumGroup(
    val name: String,
    val artist: String,
    val sampleTrackId: String,
    val tracks: List<RemoteLibraryItem>
)

private data class RemoteArtistGroup(
    val name: String,
    val albumCount: Int,
    val sampleTrackId: String,
    val tracks: List<RemoteLibraryItem>
)

/**
 * Pantalla dedicada para navegar la biblioteca de tu PC desde Android
 * con sub-pestañas (Canciones / Álbumes / Artistas / Hi-Res), drilldown,
 * streaming lossless LAN y descargas con progreso real.
 */
@Composable
fun RemoteLibraryScreen(
    uiState: PlayerUiState,
    controller: PlayerController,
    modifier: Modifier = Modifier
) {
    val peer = uiState.browsedRemotePeer ?: uiState.activeRemotePeer
    if (peer == null) {
        LaunchedEffect(Unit) { controller.closeRemoteLibraryFullScreen() }
        return
    }

    var subTab by remember { mutableStateOf(RemoteLibSubTab.ALBUMS) }
    var searchVisible by remember { mutableStateOf(false) }
    var searchText by remember { mutableStateOf("") }
    var selectedAlbum by remember { mutableStateOf<RemoteAlbumGroup?>(null) }
    var selectedArtist by remember { mutableStateOf<RemoteArtistGroup?>(null) }

    val localKeys = remember(uiState.libraryTracks) {
        uiState.libraryTracks.map { "${it.title.lowercase().trim()}|${it.artist.lowercase().trim()}" }.toSet()
    }

    val filtered = remember(uiState.remoteLibrary, searchText) {
        if (searchText.isBlank()) uiState.remoteLibrary
        else uiState.remoteLibrary.filter {
            it.title.contains(searchText, true) ||
                it.artist.contains(searchText, true) ||
                it.album.contains(searchText, true)
        }
    }

    val hiResList = remember(filtered) {
        filtered.filter {
            val q = it.quality.uppercase()
            val ext = it.extension.lowercase()
            "DSD" in q || "SACD" in q || "HR" in q || "HI-RES" in q || "HI_RES" in q ||
                ext == "dsf" || ext == "dff" || it.sampleRateHz >= 88200
        }
    }

    val albumGroups = remember(filtered) {
        filtered.groupBy { it.album.ifBlank { "Sin álbum" } }
            .map { (albumName, tracks) ->
                RemoteAlbumGroup(
                    name = albumName,
                    artist = tracks.firstOrNull()?.artist.orEmpty().ifBlank { "Varios artistas" },
                    sampleTrackId = tracks.firstOrNull()?.id.orEmpty(),
                    tracks = tracks
                )
            }
            .sortedBy { it.name.lowercase() }
    }

    val artistGroups = remember(filtered) {
        filtered.groupBy { it.artist.ifBlank { "Desconocido" } }
            .map { (artistName, tracks) ->
                RemoteArtistGroup(
                    name = artistName,
                    albumCount = tracks.map { it.album.ifBlank { "Sin álbum" } }.distinct().size,
                    sampleTrackId = tracks.firstOrNull()?.id.orEmpty(),
                    tracks = tracks
                )
            }
            .sortedBy { it.name.lowercase() }
    }

    val topInset = LocalKairoTopBarInset.current
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(start = 14.dp, end = 14.dp, top = topInset + 8.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(
                onClick = {
                    when {
                        selectedAlbum != null -> selectedAlbum = null
                        selectedArtist != null -> selectedArtist = null
                        else -> controller.closeRemoteLibraryFullScreen()
                    }
                },
                modifier = Modifier.size(36.dp)
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Volver", tint = HiFiColors.TextPrimary)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    when {
                        selectedAlbum != null -> selectedAlbum!!.name
                        selectedArtist != null -> selectedArtist!!.name
                        else -> peer.deviceName
                    },
                    color = HiFiColors.TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    when {
                        selectedAlbum != null -> "${selectedAlbum!!.artist} · ${selectedAlbum!!.tracks.size} pistas"
                        selectedArtist != null -> "${selectedArtist!!.albumCount} álbumes · ${selectedArtist!!.tracks.size} pistas"
                        else -> "Biblioteca remota · ${uiState.remoteLibrary.size} canciones"
                    },
                    color = HiFiColors.AccentBitPerfect,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1
                )
            }
            IconButton(
                onClick = { searchVisible = !searchVisible },
                modifier = Modifier.size(36.dp)
            ) {
                Icon(Icons.Rounded.Search, "Buscar", tint = HiFiColors.TextSecondary)
            }
        }

        if (searchVisible) {
            OutlinedTextField(
                value = searchText,
                onValueChange = {
                    searchText = it
                    controller.searchRemoteLibrary(it)
                },
                placeholder = { Text("Buscar título, artista o álbum en tu PC...", fontSize = 13.sp) },
                singleLine = true,
                trailingIcon = {
                    if (searchText.isNotEmpty()) {
                        IconButton(onClick = {
                            searchText = ""
                            controller.searchRemoteLibrary("")
                        }) { Icon(Icons.Rounded.Close, "Limpiar", modifier = Modifier.size(16.dp)) }
                    }
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Bulk download progress / action bar
        val activeBulk = uiState.bulkSyncStatus
        if (activeBulk != null) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = HiFiColors.Surface,
                border = BorderStroke(1.dp, HiFiColors.AccentBitPerfect.copy(alpha = 0.45f))
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(activeBulk, color = HiFiColors.TextPrimary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        TextButton(onClick = { controller.cancelBulkSync() }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                            Text("Cancelar", color = HiFiColors.AccentNowPlaying, fontSize = 11.sp)
                        }
                    }
                    LinearProgressIndicator(
                        progress = { uiState.bulkSyncProgress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                        color = HiFiColors.AccentBitPerfect
                    )
                }
            }
        } else if (selectedAlbum != null) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        val trs = selectedAlbum!!.tracks
                        if (trs.isNotEmpty()) controller.playRemoteTrackLocally(trs.first(), trs)
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = HiFiColors.AccentNowPlaying,
                        contentColor = HiFiColors.AccentOnFill
                    )
                ) {
                    Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Escuchar álbum", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = { controller.syncBulkFromRemotePeer(selectedAlbum!!.tracks) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, HiFiColors.AccentBitPerfect.copy(alpha = 0.5f))
                ) {
                    Icon(Icons.Rounded.Download, null, tint = HiFiColors.AccentBitPerfect, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Descargar álbum", color = HiFiColors.AccentBitPerfect, fontSize = 12.sp)
                }
            }
        } else if (filtered.isNotEmpty() && selectedArtist == null) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                RemoteLibSubTab.entries.forEach { tab ->
                    val sel = subTab == tab
                    FilterChip(
                        selected = sel,
                        onClick = { subTab = tab },
                        shape = RoundedCornerShape(12.dp),
                        label = { Text(tab.label, fontSize = 11.5.sp, maxLines = 1, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = HiFiColors.AccentNowPlaying,
                            selectedLabelColor = HiFiColors.AccentOnFill
                        )
                    )
                }
            }
        }

        if (uiState.remoteLibraryLoading && uiState.remoteLibrary.isEmpty()) {
            Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = HiFiColors.AccentBitPerfect, strokeWidth = 2.5.dp)
            }
        } else when {
            selectedAlbum != null -> {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(bottom = 164.dp)
                ) {
                    items(selectedAlbum!!.tracks, key = { it.id }) { item ->
                        RemoteTrackRowItem(item, selectedAlbum!!.tracks, uiState, localKeys, controller)
                    }
                }
            }
            selectedArtist != null -> {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(bottom = 164.dp)
                ) {
                    item {
                        OutlinedButton(
                            onClick = { controller.syncBulkFromRemotePeer(selectedArtist!!.tracks) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, HiFiColors.AccentBitPerfect.copy(alpha = 0.45f))
                        ) {
                            Icon(Icons.Rounded.Download, null, tint = HiFiColors.AccentBitPerfect, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Descargar todo de ${selectedArtist!!.name} (${selectedArtist!!.tracks.size})", color = HiFiColors.AccentBitPerfect, fontSize = 12.sp)
                        }
                    }
                    items(selectedArtist!!.tracks, key = { it.id }) { item ->
                        RemoteTrackRowItem(item, selectedArtist!!.tracks, uiState, localKeys, controller)
                    }
                }
            }
            subTab == RemoteLibSubTab.ALBUMS -> {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 168.dp),
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 164.dp)
                ) {
                    items(albumGroups, key = { it.name }) { alb ->
                        RemoteAlbumCard(alb, controller) { selectedAlbum = alb }
                    }
                }
            }
            subTab == RemoteLibSubTab.ARTISTS -> {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 164.dp)
                ) {
                    items(artistGroups, key = { it.name }) { art ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { selectedArtist = art },
                            color = HiFiColors.Surface,
                            border = BorderStroke(1.dp, HiFiColors.BorderSubtle),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                RemoteThumbBox(art.sampleTrackId, controller, 46.dp)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(art.name, color = HiFiColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${art.albumCount} álbumes · ${art.tracks.size} canciones", color = HiFiColors.TextSecondary, fontSize = 11.sp)
                                }
                                Icon(Icons.Rounded.ChevronRight, null, tint = HiFiColors.TextMuted)
                            }
                        }
                    }
                }
            }
            else -> {
                val listToShow = if (subTab == RemoteLibSubTab.HIRES) hiResList else filtered
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(bottom = 164.dp)
                ) {
                    if (listToShow.isNotEmpty() && activeBulk == null) {
                        item {
                            OutlinedButton(
                                onClick = { controller.syncBulkFromRemotePeer(listToShow) },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, HiFiColors.AccentBitPerfect.copy(alpha = 0.4f))
                            ) {
                                Icon(Icons.Rounded.CloudDownload, null, tint = HiFiColors.AccentBitPerfect, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Descargar faltantes (${listToShow.size})", color = HiFiColors.AccentBitPerfect, fontSize = 12.sp)
                            }
                        }
                    }
                    items(listToShow, key = { it.id }) { item ->
                        RemoteTrackRowItem(item, listToShow, uiState, localKeys, controller)
                    }
                }
            }
        }
    }
}

@Composable
private fun RemoteAlbumCard(
    album: RemoteAlbumGroup,
    controller: PlayerController,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() },
        color = HiFiColors.Surface,
        border = BorderStroke(1.dp, HiFiColors.BorderSubtle),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            var bmp by remember(album.sampleTrackId) { mutableStateOf<Bitmap?>(null) }
            LaunchedEffect(album.sampleTrackId) {
                if (album.sampleTrackId.isNotBlank()) bmp = controller.loadRemoteTrackArtwork(album.sampleTrackId)
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(CircleShape)
                    .background(HiFiColors.SurfaceElevated),
                contentAlignment = Alignment.Center
            ) {
                if (bmp != null) {
                    Image(bmp!!.asImageBitmap(), album.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    Icon(Icons.Rounded.Album, null, tint = HiFiColors.TextMuted, modifier = Modifier.size(36.dp))
                }
            }
            Text(album.name, color = HiFiColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${album.artist} · ${album.tracks.size}", color = HiFiColors.TextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun RemoteThumbBox(
    trackId: String,
    controller: PlayerController,
    size: androidx.compose.ui.unit.Dp
) {
    var bmp by remember(trackId) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(trackId) {
        if (trackId.isNotBlank()) bmp = controller.loadRemoteTrackArtwork(trackId)
    }
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(HiFiColors.SurfaceElevated),
        contentAlignment = Alignment.Center
    ) {
        if (bmp != null) {
            Image(bmp!!.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Icon(Icons.Rounded.MusicNote, null, tint = HiFiColors.TextMuted, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun RemoteTrackRowItem(
    item: RemoteLibraryItem,
    listContext: List<RemoteLibraryItem>,
    uiState: PlayerUiState,
    localKeys: Set<String>,
    controller: PlayerController
) {
    val isStreaming = uiState.streamingRemoteTrackId == item.id
    val dl = uiState.lanDownloads[item.id]
    val alreadyLocal = "${item.title.lowercase().trim()}|${item.artist.lowercase().trim()}" in localKeys
    val isDone = alreadyLocal || dl?.status == DownloadStatus.COMPLETED
    val isDownloading = dl?.status == DownloadStatus.DOWNLOADING

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = !isStreaming) { controller.playRemoteTrackLocally(item, listContext) },
        color = HiFiColors.Surface,
        border = BorderStroke(1.dp, HiFiColors.BorderSubtle),
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            RemoteThumbBox(item.id, controller, 44.dp)
            Column(modifier = Modifier.weight(1f)) {
                Text(item.title, color = HiFiColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    buildString {
                        append(item.artist.ifBlank { "Desconocido" })
                        if (item.album.isNotBlank()) append(" · ${item.album}")
                    },
                    color = HiFiColors.TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (item.quality.isNotBlank()) {
                val qColor = when {
                    "DSD" in item.quality.uppercase() -> HiFiColors.AccentDsd
                    "HR" in item.quality.uppercase() || item.sampleRateHz >= 88200 -> HiFiColors.AccentNowPlaying
                    else -> HiFiColors.AccentBitPerfect
                }
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(qColor.copy(alpha = 0.14f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(item.quality.take(8), color = qColor, fontSize = 10.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                }
            }
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isDone) HiFiColors.AccentBitPerfect.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.06f))
                    .clickable(enabled = !isDownloading) { controller.downloadRemotePeerTrack(item) },
                contentAlignment = Alignment.Center
            ) {
                when {
                    isDownloading -> CircularProgressIndicator(
                        progress = { (dl?.progress ?: 0f).coerceIn(0.05f, 1f) },
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = HiFiColors.AccentNowPlaying
                    )
                    isDone -> Icon(Icons.Rounded.Check, "Guardada", tint = HiFiColors.AccentBitPerfect, modifier = Modifier.size(18.dp))
                    else -> Icon(Icons.Rounded.Download, "Descargar", tint = HiFiColors.TextSecondary, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}
