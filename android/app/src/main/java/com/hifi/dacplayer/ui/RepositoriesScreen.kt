package com.hifi.dacplayer.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.AddLink
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hifi.dacplayer.library.LocalLibraryIndex
import com.hifi.dacplayer.nativeaudio.Uac2Capabilities
import com.hifi.dacplayer.repo.DownloadStatus
import com.hifi.dacplayer.repo.MusicRepoManager
import com.hifi.dacplayer.repo.RemoteTrack
import com.hifi.dacplayer.ui.theme.HiFiColors
import com.hifi.dacplayer.ui.theme.KairoActiveFont
import com.hifi.dacplayer.ui.theme.KairoDesignStore
import com.hifi.dacplayer.ui.theme.KairoMonoFont
import com.hifi.dacplayer.ui.theme.KairoRadii
import com.hifi.dacplayer.ui.theme.KairoUiFont
import com.hifi.dacplayer.ui.theme.rememberKairoWindowMetrics

private enum class RepoSourceMode(val label: String) {
    FREE("Música Libre"),
    NAS("NAS"),
    REPOS("Repos JSON")
}

private data class CatalogAlbumGroup(
    val title: String,
    val artist: String,
    val coverUrl: String?,
    val tracks: List<RemoteTrack>
)

internal fun remoteTrackCoverUrl(track: RemoteTrack): String? {
    if (!track.coverUrl.isNullOrBlank()) return track.coverUrl
    if (!track.id.startsWith("archive:")) return null
    val identifier = track.id.removePrefix("archive:").substringBefore('/')
    return if (identifier.isNotBlank()) "https://archive.org/services/img/$identifier" else null
}

private val DISCOVERY_GENRES = listOf(
    "" to "Tendencias",
    "Electronic" to "Electrónica",
    "Hip-Hop/Rap" to "Hip-Hop",
    "Pop" to "Pop",
    "Rock" to "Rock",
    "Lo-Fi" to "Lo-Fi",
    "House" to "House",
    "Ambient" to "Ambient",
    "Jazz" to "Jazz",
    "Classical" to "Clásica",
    "Indie" to "Indie"
)

private val FREE_MUSIC_GENRES = listOf(
    "Jazz" to "24bit Jazz",
    "Clásica" to "Classical FLAC",
    "Rock" to "Rock FLAC live",
    "Electrónica" to "Electronic FLAC",
    "Ambient" to "Ambient FLAC",
    "Acústico" to "Live Acoustic",
    "24-Bit Live" to "24bit live soundboard"
)

/**
 * Explorador unificado estilo catálogo para:
 * - Música Libre (Tendencias abiertas con portadas + FLAC Lossless de archivo)
 * - NAS (Navidrome / Subsonic / WebDAV con cabecera plegable)
 * - Repos JSON (registry.json)
 * Detecta automáticamente canciones que ya existen en la biblioteca local.
 */
@Composable
fun RepositoriesScreen(
    uiState: PlayerUiState,
    controller: PlayerController,
    onPickMusicFolder: () -> Unit,
    modifier: Modifier = Modifier
) {
    LaunchedEffect(Unit) {
        controller.loadDiscoveryIfNeeded()
    }

    val localIndex = remember(uiState.libraryTracks) { LocalLibraryIndex(uiState.libraryTracks) }
    var mode by remember { mutableStateOf(RepoSourceMode.FREE) }
    var freeSubTab by remember { mutableStateOf("trending") } // trending | flac
    var showAddDialog by remember { mutableStateOf(false) }
    var showSchemaDialog by remember { mutableStateOf(false) }
    var repoUrlInput by remember { mutableStateOf("") }
    var catalogQuery by remember { mutableStateOf("") }
    var discoveryQuery by remember { mutableStateOf("") }
    var archiveQuery by remember { mutableStateOf("") }
    var selectedAlbum by remember { mutableStateOf<CatalogAlbumGroup?>(null) }

    val savedNas = remember { controller.loadNasConfig() }
    var nasType by remember { mutableStateOf(savedNas.first) }
    var nasUrl by remember { mutableStateOf(savedNas.second) }
    var nasUser by remember { mutableStateOf(savedNas.third) }
    var nasPass by remember { mutableStateOf("") }
    var nasQuery by remember { mutableStateOf("") }
    var nasViewAlbums by remember { mutableStateOf(true) }
    var nasConfigExpanded by remember { mutableStateOf(savedNas.second.isBlank() || uiState.nasTracks.isEmpty()) }

    val archiveAlbums = remember(uiState.archiveTracks) {
        uiState.archiveTracks
            .groupBy { it.album.ifBlank { it.title } }
            .map { (alb, list) ->
                CatalogAlbumGroup(
                    title = alb,
                    artist = list.firstOrNull()?.artist.orEmpty().ifBlank { "Catálogo FLAC" },
                    coverUrl = list.firstNotNullOfOrNull { remoteTrackCoverUrl(it) },
                    tracks = list
                )
            }
    }

    val nasFiltered = remember(uiState.nasTracks, nasQuery) {
        val q = nasQuery.trim()
        if (q.isEmpty()) uiState.nasTracks
        else uiState.nasTracks.filter {
            it.title.contains(q, true) || it.artist.contains(q, true) || it.album.contains(q, true)
        }
    }
    val nasAlbums = remember(nasFiltered) {
        nasFiltered
            .groupBy { it.album.ifBlank { it.repoName.ifBlank { "NAS" } } }
            .map { (alb, list) ->
                CatalogAlbumGroup(
                    title = alb,
                    artist = list.firstOrNull()?.artist.orEmpty().ifBlank { "NAS" },
                    coverUrl = null,
                    tracks = list
                )
            }
    }

    val filteredCatalog = remember(uiState.remoteTracks, catalogQuery) {
        if (catalogQuery.isBlank()) uiState.remoteTracks
        else uiState.remoteTracks.filter {
            it.title.contains(catalogQuery, ignoreCase = true) ||
                it.artist.contains(catalogQuery, ignoreCase = true) ||
                it.album.contains(catalogQuery, ignoreCase = true)
        }
    }

    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            containerColor = HiFiColors.SurfaceElevated,
            title = { Text(AppI18n.tr("repo_add_title"), color = HiFiColors.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(AppI18n.tr("repo_add_desc"), color = HiFiColors.TextSecondary, fontSize = 12.sp)
                    OutlinedTextField(
                        value = repoUrlInput,
                        onValueChange = { repoUrlInput = it },
                        placeholder = { Text("https://.../registry.json", color = HiFiColors.TextMuted, fontSize = 12.sp) },
                        singleLine = true,
                        colors = repoFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (repoUrlInput.isNotBlank()) {
                            controller.addRepositoryUrl(repoUrlInput)
                            repoUrlInput = ""
                            showAddDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = HiFiColors.AccentNowPlaying, contentColor = HiFiColors.AccentOnFill)
                ) { Text(AppI18n.tr("common_add"), fontFamily = KairoMonoFont) }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text(AppI18n.tr("common_cancel"), color = HiFiColors.TextSecondary) }
            }
        )
    }

    if (showSchemaDialog) {
        val clipboard = LocalClipboardManager.current
        AlertDialog(
            onDismissRequest = { showSchemaDialog = false },
            containerColor = HiFiColors.SurfaceElevated,
            title = { Text(AppI18n.tr("repo_schema_title"), color = HiFiColors.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    text = MusicRepoManager.SAMPLE_REGISTRY_SCHEMA,
                    color = HiFiColors.AccentBitPerfect,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        clipboard.setText(AnnotatedString(MusicRepoManager.SAMPLE_REGISTRY_SCHEMA))
                        showSchemaDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = HiFiColors.AccentNowPlaying, contentColor = HiFiColors.AccentOnFill)
                ) { Text(AppI18n.tr("repo_copy_json"), fontFamily = KairoMonoFont) }
            },
            dismissButton = {
                TextButton(onClick = { showSchemaDialog = false }) { Text(AppI18n.tr("common_close"), color = HiFiColors.TextSecondary) }
            }
        )
    }

    val repoMetrics = rememberKairoWindowMetrics()
    val topInset = LocalKairoTopBarInset.current
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = repoMetrics.contentMaxWidth)
                .fillMaxHeight()
                .padding(top = topInset)
        ) {
            // Selector editorial ligero con indicador inferior (sin doble cápsula compitiendo con KairoSubTabBar)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = if (repoMetrics.isNarrowPhone) 12.dp else 16.dp,
                        end = if (repoMetrics.isNarrowPhone) 12.dp else 16.dp,
                        top = 6.dp
                    )
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    RepoSourceMode.entries.forEach { m ->
                        val sel = mode == m
                        val fg by animateColorAsState(
                            if (sel) HiFiColors.AccentNowPlaying else HiFiColors.TextMuted,
                            tween(170),
                            label = "repoModeFg"
                        )
                        val barColor by animateColorAsState(
                            if (sel) HiFiColors.AccentNowPlaying else Color.Transparent,
                            tween(170),
                            label = "repoModeBar"
                        )
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                                .clickable {
                                    mode = m
                                    selectedAlbum = null
                                }
                                .padding(top = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = m.label,
                                color = fg,
                                fontFamily = KairoUiFont,
                                fontSize = 12.5.sp,
                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.72f)
                                    .height(2.dp)
                                    .clip(CircleShape)
                                    .background(barColor)
                            )
                        }
                    }
                }
                HorizontalDivider(color = HiFiColors.BorderSubtle, thickness = 0.5.dp)
            }

            val activeAlbum = selectedAlbum
            if (activeAlbum != null) {
                CatalogAlbumDetailView(
                    album = activeAlbum,
                    downloads = uiState.downloads,
                    localIndex = localIndex,
                    onBack = { selectedAlbum = null },
                    onPlayTrack = { trk -> controller.playRemoteCatalogTrack(trk, activeAlbum.tracks) },
                    onDownloadTrack = { trk -> controller.downloadRemoteTrack(trk) },
                    controller = controller,
                    modifier = Modifier.weight(1f).fillMaxWidth()
                )
            } else {
                when (mode) {
                    RepoSourceMode.FREE -> {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 156.dp),
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentPadding = PaddingValues(
                                start = if (repoMetrics.isNarrowPhone) 12.dp else 16.dp,
                                end = if (repoMetrics.isNarrowPhone) 12.dp else 16.dp,
                                top = 4.dp,
                                bottom = 168.dp
                            ),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            item(key = "free_header", span = { GridItemSpan(maxLineSpan) }) {
                                val searchShape = RoundedCornerShape(KairoRadii.Control.coerceAtLeast(10.dp))
                                val chipShape = if (KairoDesignStore.config.cornerRadiusDp <= 6f) RoundedCornerShape(6.dp) else CircleShape
                                val accent = HiFiColors.AccentNowPlaying
                                val accentInk = HiFiColors.AccentOnFill
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    // Buscador compacto de una sola pieza (sin botón externo verde)
                                    val isTrending = freeSubTab == "trending"
                                    val activeQuery = if (isTrending) discoveryQuery else archiveQuery
                                    val doSearch = {
                                        if (isTrending) {
                                            controller.loadDiscoveryCatalog(genre = "", query = discoveryQuery)
                                        } else if (archiveQuery.isNotBlank()) {
                                            controller.searchOpenLosslessArchive(archiveQuery)
                                        }
                                    }
                                    OutlinedTextField(
                                        value = activeQuery,
                                        onValueChange = { if (isTrending) discoveryQuery = it else archiveQuery = it },
                                        placeholder = {
                                            Text(
                                                text = if (isTrending) "Buscar canción o artista..." else "Buscar álbum FLAC público...",
                                                color = HiFiColors.TextMuted,
                                                fontFamily = KairoUiFont,
                                                fontSize = 12.5.sp
                                            )
                                        },
                                        leadingIcon = { Icon(Icons.Rounded.Search, null, tint = HiFiColors.TextMuted, modifier = Modifier.size(18.dp)) },
                                        trailingIcon = {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                modifier = Modifier.padding(end = 6.dp)
                                            ) {
                                                if (activeQuery.isNotEmpty()) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Close,
                                                        contentDescription = "Limpiar",
                                                        tint = HiFiColors.TextMuted,
                                                        modifier = Modifier
                                                            .size(18.dp)
                                                            .clickable {
                                                                if (isTrending) {
                                                                    discoveryQuery = ""
                                                                    controller.loadDiscoveryCatalog(genre = uiState.discoveryGenre, query = "")
                                                                } else {
                                                                    archiveQuery = ""
                                                                }
                                                            }
                                                    )
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .size(32.dp)
                                                        .clip(RoundedCornerShape(8.dp))
                                                        .background(accent)
                                                        .clickable { doSearch() },
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(Icons.Rounded.Search, "Buscar", tint = accentInk, modifier = Modifier.size(16.dp))
                                                }
                                            }
                                        },
                                        singleLine = true,
                                        shape = searchShape,
                                        colors = repoFieldColors(),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                        keyboardActions = KeyboardActions(onSearch = { doSearch() }),
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    // Única fila de chips de género unificada con AccentNowPlaying
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (isTrending) {
                                            DISCOVERY_GENRES.forEach { (gKey, gLabel) ->
                                                val sel = uiState.discoveryGenre == gKey && discoveryQuery.isBlank()
                                                FilterChip(
                                                    selected = sel,
                                                    onClick = {
                                                        discoveryQuery = ""
                                                        controller.loadDiscoveryCatalog(genre = gKey, query = "")
                                                    },
                                                    label = {
                                                        Text(
                                                            text = gLabel,
                                                            fontFamily = KairoUiFont,
                                                            fontSize = 11.5.sp,
                                                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium
                                                        )
                                                    },
                                                    shape = chipShape,
                                                    colors = FilterChipDefaults.filterChipColors(
                                                        selectedContainerColor = accent,
                                                        selectedLabelColor = accentInk,
                                                        containerColor = HiFiColors.SurfaceElevated,
                                                        labelColor = HiFiColors.TextSecondary
                                                    ),
                                                    border = FilterChipDefaults.filterChipBorder(
                                                        enabled = true,
                                                        selected = sel,
                                                        borderColor = HiFiColors.BorderSubtle
                                                    )
                                                )
                                            }
                                        } else {
                                            FREE_MUSIC_GENRES.forEach { (label, query) ->
                                                val sel = archiveQuery.equals(query, ignoreCase = true)
                                                FilterChip(
                                                    selected = sel,
                                                    onClick = {
                                                        archiveQuery = query
                                                        controller.searchOpenLosslessArchive(query)
                                                    },
                                                    label = {
                                                        Text(
                                                            text = label,
                                                            fontFamily = KairoUiFont,
                                                            fontSize = 11.5.sp,
                                                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium
                                                        )
                                                    },
                                                    shape = chipShape,
                                                    colors = FilterChipDefaults.filterChipColors(
                                                        selectedContainerColor = accent,
                                                        selectedLabelColor = accentInk,
                                                        containerColor = HiFiColors.SurfaceElevated,
                                                        labelColor = HiFiColors.TextSecondary
                                                    ),
                                                    border = FilterChipDefaults.filterChipBorder(
                                                        enabled = true,
                                                        selected = sel,
                                                        borderColor = HiFiColors.BorderSubtle
                                                    )
                                                )
                                            }
                                        }
                                    }

                                    // Cabecera de sección + selector compacto inline Abierto | FLAC
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        val countLabel = if (isTrending) {
                                            if (uiState.discoveryTracks.isNotEmpty()) "CATÁLOGO ABIERTO (${uiState.discoveryTracks.size})" else "CATÁLOGO ABIERTO"
                                        } else {
                                            if (archiveAlbums.isNotEmpty()) "ÁLBUMES LOSSLESS (${archiveAlbums.size})" else "ÁLBUMES LOSSLESS"
                                        }
                                        Text(
                                            text = countLabel,
                                            color = HiFiColors.TextMuted,
                                            fontFamily = KairoMonoFont,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Row(
                                            modifier = Modifier
                                                .clip(chipShape)
                                                .background(HiFiColors.SurfaceElevated)
                                                .border(1.dp, HiFiColors.BorderSubtle, chipShape)
                                                .padding(2.dp),
                                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            listOf("trending" to "Abierto", "flac" to "FLAC").forEach { (sk, sl) ->
                                                val active = freeSubTab == sk
                                                Box(
                                                    modifier = Modifier
                                                        .clip(chipShape)
                                                        .background(if (active) accent else Color.Transparent)
                                                        .clickable { freeSubTab = sk }
                                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                                ) {
                                                    Text(
                                                        text = sl,
                                                        color = if (active) accentInk else HiFiColors.TextSecondary,
                                                        fontFamily = KairoUiFont,
                                                        fontSize = 10.5.sp,
                                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    if (isTrending) {
                                        if (uiState.discoveryLoading) {
                                            Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                                                CircularProgressIndicator(color = accent, strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
                                            }
                                        } else if (uiState.discoveryError != null) {
                                            Text(uiState.discoveryError, color = HiFiColors.AccentWarning, fontSize = 12.sp)
                                        }
                                    } else {
                                        if (uiState.isSearchingArchive) {
                                            Box(Modifier.fillMaxWidth().padding(vertical = 22.dp), contentAlignment = Alignment.Center) {
                                                CircularProgressIndicator(color = accent, modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                                            }
                                        } else if (uiState.archiveError != null) {
                                            Text(uiState.archiveError, color = HiFiColors.AccentWarning, fontSize = 12.sp)
                                        }
                                    }
                                }
                            }

                            if (freeSubTab == "trending") {
                                items(uiState.discoveryTracks, key = { "disc_${it.id}" }) { trk ->
                                    val owned = remember(localIndex, trk.title, trk.artist, trk.fileName) {
                                        localIndex.findMatch(trk.title, trk.artist, trk.fileName) != null
                                    }
                                    DiscoveryTrackCard(
                                        track = trk,
                                        isInLibrary = owned,
                                        controller = controller,
                                        onPlay = { controller.playRemoteCatalogTrack(trk) },
                                        onDownload = { controller.downloadRemoteTrack(trk) }
                                    )
                                }
                            } else {
                                items(archiveAlbums, key = { "free_alb_${it.title}_${it.artist}" }) { alb ->
                                    CatalogAlbumCard(
                                        album = alb,
                                        badgeLabel = "FLAC",
                                        badgeColor = HiFiColors.AccentBitPerfect,
                                        controller = controller,
                                        onClick = { selectedAlbum = alb }
                                    )
                                }
                            }
                        }
                    }

                    RepoSourceMode.NAS -> {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 156.dp),
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentPadding = PaddingValues(
                                start = if (repoMetrics.isNarrowPhone) 12.dp else 16.dp,
                                end = if (repoMetrics.isNarrowPhone) 12.dp else 16.dp,
                                top = 4.dp,
                                bottom = 168.dp
                            ),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            item(key = "nas_header", span = { GridItemSpan(maxLineSpan) }) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .kairoMaterialSurface(RoundedCornerShape(KairoRadii.Card), HiFiColors.Surface, HiFiColors.AccentNowPlaying)
                                            .padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { nasConfigExpanded = !nasConfigExpanded },
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(Icons.Rounded.Dns, null, tint = HiFiColors.AccentNowPlaying, modifier = Modifier.size(18.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = if (nasUrl.isNotBlank()) "SERVIDOR NAS (${nasType.uppercase()})" else "CONECTAR SERVIDOR NAS",
                                                    color = HiFiColors.AccentNowPlaying,
                                                    fontFamily = KairoMonoFont,
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                if (nasUrl.isNotBlank() && !nasConfigExpanded) {
                                                    Text(nasUrl, color = HiFiColors.TextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                }
                                            }
                                            Icon(
                                                imageVector = if (nasConfigExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                                contentDescription = null,
                                                tint = HiFiColors.TextSecondary
                                            )
                                        }

                                        if (nasConfigExpanded) {
                                            Text(
                                                "No requiere permiso de archivos: funciona directo por red HTTP/HTTPS.",
                                                color = HiFiColors.TextMuted,
                                                fontSize = 10.5.sp
                                            )
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                listOf("subsonic" to "Navidrome / Subsonic", "webdav" to "WebDAV").forEach { (key, lbl) ->
                                                    FilterChip(
                                                        selected = nasType == key,
                                                        onClick = { nasType = key },
                                                        label = { Text(lbl, fontSize = 11.sp) }
                                                    )
                                                }
                                            }
                                            OutlinedTextField(
                                                value = nasUrl,
                                                onValueChange = { nasUrl = it },
                                                placeholder = { Text("http://192.168.1.50:4533", color = HiFiColors.TextMuted, fontSize = 12.sp) },
                                                singleLine = true,
                                                colors = repoFieldColors(),
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                OutlinedTextField(
                                                    value = nasUser,
                                                    onValueChange = { nasUser = it },
                                                    placeholder = { Text(AppI18n.tr("repo_nas_user"), color = HiFiColors.TextMuted, fontSize = 12.sp) },
                                                    singleLine = true,
                                                    colors = repoFieldColors(),
                                                    modifier = Modifier.weight(1f)
                                                )
                                                OutlinedTextField(
                                                    value = nasPass,
                                                    onValueChange = { nasPass = it },
                                                    placeholder = { Text(AppI18n.tr("repo_nas_pass"), color = HiFiColors.TextMuted, fontSize = 12.sp) },
                                                    visualTransformation = PasswordVisualTransformation(),
                                                    singleLine = true,
                                                    colors = repoFieldColors(),
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                            Button(
                                                onClick = {
                                                    controller.browseNasServer(nasType, nasUrl, nasUser, nasPass, nasQuery)
                                                    nasConfigExpanded = false
                                                },
                                                enabled = !uiState.isBrowsingNas && nasUrl.isNotBlank(),
                                                colors = ButtonDefaults.buttonColors(containerColor = HiFiColors.AccentNowPlaying, contentColor = HiFiColors.AccentOnFill),
                                                shape = RoundedCornerShape(KairoRadii.Control.coerceAtLeast(6.dp)),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                if (uiState.isBrowsingNas) {
                                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = HiFiColors.AccentOnFill)
                                                } else {
                                                    Text(AppI18n.tr("repo_nas_browse"), fontFamily = KairoMonoFont, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                                }
                                            }
                                        }
                                        uiState.nasError?.let { err ->
                                            Text(err, color = HiFiColors.AccentWarning, fontSize = 11.sp)
                                        }
                                    }

                                    if (uiState.nasTracks.isNotEmpty()) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            OutlinedTextField(
                                                value = nasQuery,
                                                onValueChange = { nasQuery = it },
                                                placeholder = { Text("Filtrar catálogo NAS...", color = HiFiColors.TextMuted, fontSize = 12.sp) },
                                                leadingIcon = { Icon(Icons.Rounded.Search, null, modifier = Modifier.size(17.dp)) },
                                                singleLine = true,
                                                colors = repoFieldColors(),
                                                modifier = Modifier.weight(1f)
                                            )
                                            FilterChip(
                                                selected = nasViewAlbums,
                                                onClick = { nasViewAlbums = !nasViewAlbums },
                                                label = { Text(if (nasViewAlbums) "Álbumes" else "Pistas", fontSize = 11.sp) }
                                            )
                                        }
                                    }
                                }
                            }

                            if (nasViewAlbums) {
                                items(nasAlbums, key = { "nas_alb_${it.title}" }) { alb ->
                                    CatalogAlbumCard(
                                        album = alb,
                                        badgeLabel = "NAS",
                                        badgeColor = HiFiColors.AccentNowPlaying,
                                        controller = controller,
                                        onClick = { selectedAlbum = alb }
                                    )
                                }
                            } else {
                                items(nasFiltered, key = { "nas_trk_${it.id}" }, span = { GridItemSpan(maxLineSpan) }) { trk ->
                                    val owned = remember(localIndex, trk.title, trk.artist, trk.fileName) {
                                        localIndex.findMatch(trk.title, trk.artist, trk.fileName) != null
                                    }
                                    RemoteTrackRow(
                                        track = trk,
                                        downloadState = uiState.downloads[trk.id],
                                        isInLibrary = owned,
                                        onPlay = { controller.playRemoteCatalogTrack(trk, nasFiltered) },
                                        onDownload = { controller.downloadRemoteTrack(trk) }
                                    )
                                }
                            }
                        }
                    }

                    RepoSourceMode.REPOS -> {
                        LazyColumn(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentPadding = PaddingValues(
                                start = if (repoMetrics.isNarrowPhone) 12.dp else 16.dp,
                                end = if (repoMetrics.isNarrowPhone) 12.dp else 16.dp,
                                top = 4.dp,
                                bottom = 168.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            item {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = { showAddDialog = true },
                                        colors = ButtonDefaults.buttonColors(containerColor = HiFiColors.AccentNowPlaying, contentColor = HiFiColors.AccentOnFill),
                                        shape = RoundedCornerShape(KairoRadii.Control.coerceAtLeast(6.dp)),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Outlined.AddLink, null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(AppI18n.tr("repo_add_btn"), fontFamily = KairoMonoFont, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                    OutlinedButton(
                                        onClick = { showSchemaDialog = true },
                                        shape = RoundedCornerShape(KairoRadii.Control.coerceAtLeast(6.dp)),
                                        border = BorderStroke(1.dp, HiFiColors.BorderSubtle)
                                    ) {
                                        Icon(Icons.Outlined.Code, "Schema", tint = HiFiColors.TextSecondary, modifier = Modifier.size(18.dp))
                                    }
                                    OutlinedButton(
                                        onClick = { controller.refreshAllRepositories() },
                                        shape = RoundedCornerShape(KairoRadii.Control.coerceAtLeast(6.dp)),
                                        border = BorderStroke(1.dp, HiFiColors.BorderSubtle)
                                    ) {
                                        Icon(Icons.Outlined.Refresh, "Refresh", tint = HiFiColors.TextPrimary, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }

                            if (uiState.repositories.isNotEmpty()) {
                                items(uiState.repositories, key = { it.url }) { repo ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .kairoMaterialSurface(RoundedCornerShape(KairoRadii.Card), HiFiColors.Surface, HiFiColors.AccentNowPlaying)
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(repo.name, color = HiFiColors.TextPrimary, fontFamily = KairoActiveFont, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(
                                                text = repo.lastError ?: "${repo.trackCount} pistas · ${repo.url}",
                                                color = if (repo.lastError != null) HiFiColors.AccentError else HiFiColors.TextSecondary,
                                                fontSize = 10.5.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Switch(
                                            checked = repo.enabled,
                                            onCheckedChange = { enabled -> controller.toggleRepository(repo.url, enabled) },
                                            colors = SwitchDefaults.colors(checkedThumbColor = HiFiColors.AccentOnFill, checkedTrackColor = HiFiColors.AccentNowPlaying)
                                        )
                                        IconButton(onClick = { controller.removeRepository(repo.url) }) {
                                            Icon(Icons.Outlined.DeleteOutline, "Remove", tint = HiFiColors.TextMuted, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }

                            item {
                                OutlinedTextField(
                                    value = catalogQuery,
                                    onValueChange = { catalogQuery = it },
                                    placeholder = { Text("Buscar en catálogos JSON...", color = HiFiColors.TextMuted, fontSize = 12.sp) },
                                    leadingIcon = { Icon(Icons.Rounded.Search, null, modifier = Modifier.size(17.dp)) },
                                    singleLine = true,
                                    colors = repoFieldColors(),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            items(filteredCatalog, key = { "json_${it.id}" }) { remote ->
                                val owned = remember(localIndex, remote.title, remote.artist, remote.fileName) {
                                    localIndex.findMatch(remote.title, remote.artist, remote.fileName) != null
                                }
                                RemoteTrackRow(
                                    track = remote,
                                    downloadState = uiState.downloads[remote.id],
                                    isInLibrary = owned,
                                    onPlay = { controller.playRemoteCatalogTrack(remote, filteredCatalog) },
                                    onDownload = { controller.downloadRemoteTrack(remote) }
                                )
                                HorizontalDivider(color = HiFiColors.BorderSubtle.copy(alpha = 0.45f), thickness = 0.5.dp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscoveryTrackCard(
    track: RemoteTrack,
    isInLibrary: Boolean,
    controller: PlayerController,
    onPlay: () -> Unit,
    onDownload: () -> Unit
) {
    val coverUrl = remoteTrackCoverUrl(track)
    val cover by produceState<android.graphics.Bitmap?>(
        initialValue = controller.getCachedRemoteCoverUrl(coverUrl),
        key1 = coverUrl
    ) {
        val c = controller.getCachedRemoteCoverUrl(coverUrl)
        value = c
        if (c == null && !coverUrl.isNullOrBlank()) {
            value = controller.loadRemoteCoverUrl(coverUrl)
        }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .kairoMaterialSurface(
                shape = RoundedCornerShape(KairoRadii.Card),
                baseColor = HiFiColors.Surface,
                accentTint = if (isInLibrary) HiFiColors.AccentBitPerfect else HiFiColors.AccentNowPlaying,
                borderColor = if (isInLibrary) HiFiColors.AccentBitPerfect.copy(alpha = 0.45f) else HiFiColors.BorderSubtle
            )
            .clickable { onPlay() }
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(KairoRadii.Artwork))
                .background(Brush.linearGradient(listOf(HiFiColors.AccentNowPlaying.copy(alpha = 0.18f), HiFiColors.SurfaceElevated))),
            contentAlignment = Alignment.Center
        ) {
            if (cover != null) {
                Image(
                    bitmap = cover!!.asImageBitmap(),
                    contentDescription = track.title,
                    contentScale = ContentScale.Crop,
                    filterQuality = FilterQuality.High,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(Icons.Rounded.LibraryMusic, null, tint = HiFiColors.AccentNowPlaying.copy(alpha = 0.7f), modifier = Modifier.size(40.dp))
            }
            if (isInLibrary) {
                Text(
                    text = "✓ LOCAL",
                    color = HiFiColors.AccentOnFill,
                    fontFamily = KairoMonoFont,
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(HiFiColors.AccentBitPerfect)
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Color(0xCC0D0E11))
                    .border(1.dp, Color.White.copy(alpha = 0.20f), CircleShape)
                    .clickable { onPlay() },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.PlayArrow, "Reproducir", tint = HiFiColors.TextPrimary, modifier = Modifier.size(18.dp))
            }
        }
        Text(
            text = track.title,
            color = HiFiColors.TextPrimary,
            fontFamily = KairoUiFont,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = track.artist,
                color = HiFiColors.TextSecondary,
                fontSize = 10.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (!isInLibrary) {
                Icon(
                    imageVector = Icons.Outlined.CloudDownload,
                    contentDescription = "Descargar",
                    tint = HiFiColors.TextMuted,
                    modifier = Modifier
                        .size(17.dp)
                        .clickable { onDownload() }
                )
            }
        }
    }
}

@Composable
private fun CatalogAlbumCard(
    album: CatalogAlbumGroup,
    badgeLabel: String,
    badgeColor: Color,
    controller: PlayerController,
    onClick: () -> Unit
) {
    val cover by produceState<android.graphics.Bitmap?>(
        initialValue = controller.getCachedRemoteCoverUrl(album.coverUrl),
        key1 = album.coverUrl
    ) {
        val c = controller.getCachedRemoteCoverUrl(album.coverUrl)
        value = c
        if (c == null && !album.coverUrl.isNullOrBlank()) {
            value = controller.loadRemoteCoverUrl(album.coverUrl)
        }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .kairoMaterialSurface(
                shape = RoundedCornerShape(KairoRadii.Card),
                baseColor = HiFiColors.Surface,
                accentTint = badgeColor,
                borderColor = HiFiColors.BorderSubtle
            )
            .clickable { onClick() }
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(KairoRadii.Artwork))
                .background(Brush.linearGradient(listOf(badgeColor.copy(alpha = 0.24f), HiFiColors.SurfaceElevated))),
            contentAlignment = Alignment.Center
        ) {
            if (cover != null) {
                Image(
                    bitmap = cover!!.asImageBitmap(),
                    contentDescription = album.title,
                    contentScale = ContentScale.Crop,
                    filterQuality = FilterQuality.High,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(Icons.Rounded.Album, null, tint = badgeColor.copy(alpha = 0.85f), modifier = Modifier.size(44.dp))
            }
            Text(
                text = badgeLabel,
                color = HiFiColors.AccentOnFill,
                fontFamily = KairoMonoFont,
                fontSize = 8.5.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(badgeColor)
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            )
        }
        Text(
            text = album.title,
            color = HiFiColors.TextPrimary,
            fontFamily = KairoActiveFont,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 15.sp
        )
        Text(
            text = "${album.artist} · ${album.tracks.size} pista${if (album.tracks.size == 1) "" else "s"}",
            color = HiFiColors.TextSecondary,
            fontSize = 10.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun CatalogAlbumDetailView(
    album: CatalogAlbumGroup,
    downloads: Map<String, com.hifi.dacplayer.repo.TrackDownloadState>,
    localIndex: LocalLibraryIndex,
    onBack: () -> Unit,
    onPlayTrack: (RemoteTrack) -> Unit,
    onDownloadTrack: (RemoteTrack) -> Unit,
    controller: PlayerController,
    modifier: Modifier = Modifier
) {
    val cover by produceState<android.graphics.Bitmap?>(
        initialValue = controller.getCachedRemoteCoverUrl(album.coverUrl),
        key1 = album.coverUrl
    ) {
        val c = controller.getCachedRemoteCoverUrl(album.coverUrl)
        value = c
        if (c == null && !album.coverUrl.isNullOrBlank()) {
            value = controller.loadRemoteCoverUrl(album.coverUrl)
        }
    }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 168.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth().clickable { onBack() }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, tint = HiFiColors.TextPrimary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text("Volver al catálogo", color = HiFiColors.TextSecondary, fontSize = 12.sp)
            }
        }
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .kairoMaterialSurface(RoundedCornerShape(KairoRadii.Card), HiFiColors.Surface, HiFiColors.AccentNowPlaying)
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(88.dp)
                        .clip(RoundedCornerShape(KairoRadii.Artwork))
                        .background(HiFiColors.SurfaceElevated),
                    contentAlignment = Alignment.Center
                ) {
                    if (cover != null) {
                        Image(bitmap = cover!!.asImageBitmap(), contentDescription = album.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    } else {
                        Icon(Icons.Rounded.Album, null, tint = HiFiColors.AccentNowPlaying, modifier = Modifier.size(40.dp))
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(album.title, color = HiFiColors.TextPrimary, fontFamily = KairoActiveFont, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(album.artist, color = HiFiColors.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Button(
                        onClick = { album.tracks.firstOrNull()?.let(onPlayTrack) },
                        colors = ButtonDefaults.buttonColors(containerColor = HiFiColors.AccentNowPlaying, contentColor = HiFiColors.AccentOnFill),
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Reproducir álbum", fontFamily = KairoUiFont, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        items(album.tracks, key = { "det_${it.id}" }) { trk ->
            val owned = remember(localIndex, trk.title, trk.artist, trk.fileName) {
                localIndex.findMatch(trk.title, trk.artist, trk.fileName) != null
            }
            RemoteTrackRow(
                track = trk,
                downloadState = downloads[trk.id],
                isInLibrary = owned,
                onPlay = { onPlayTrack(trk) },
                onDownload = { onDownloadTrack(trk) }
            )
            HorizontalDivider(color = HiFiColors.BorderSubtle.copy(alpha = 0.4f), thickness = 0.5.dp)
        }
    }
}

@Composable
private fun RemoteTrackRow(
    track: RemoteTrack,
    downloadState: com.hifi.dacplayer.repo.TrackDownloadState?,
    isInLibrary: Boolean = false,
    onPlay: () -> Unit,
    onDownload: () -> Unit
) {
    val isDsd = track.format.contains("DSD", true) || track.format.contains("DSF", true) || track.format.contains("DFF", true)
    val badgeColor = if (isDsd) HiFiColors.AccentDsd else HiFiColors.AccentBitPerfect
    val spec = buildString {
        append(track.format)
        if (track.sampleRate > 0) append(" · ${Uac2Capabilities.formatSampleRate(track.sampleRate)}")
        if (track.bitDepth > 0) append(" / ${track.bitDepth}-bit")
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(KairoRadii.Control))
            .clickable { onPlay() }
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(KairoRadii.Artwork))
                .background(badgeColor.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.PlayArrow, null, tint = badgeColor, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                color = HiFiColors.TextPrimary,
                fontFamily = KairoActiveFont,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (isInLibrary) {
                    Text("✓ En biblioteca", color = HiFiColors.AccentBitPerfect, fontFamily = KairoMonoFont, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                }
                Text(
                    text = "${track.artist} · $spec",
                    color = HiFiColors.TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (downloadState?.status == DownloadStatus.DOWNLOADING) {
                Spacer(Modifier.height(4.dp))
                LinearProgressIndicator(
                    progress = { downloadState.progress },
                    color = HiFiColors.AccentNowPlaying,
                    trackColor = HiFiColors.SurfaceElevated,
                    modifier = Modifier.fillMaxWidth().height(3.dp)
                )
            }
        }
        Spacer(Modifier.width(6.dp))
        when {
            isInLibrary || downloadState?.status == DownloadStatus.COMPLETED -> Icon(Icons.Rounded.CheckCircle, "En biblioteca", tint = HiFiColors.AccentBitPerfect, modifier = Modifier.size(22.dp))
            downloadState?.status == DownloadStatus.DOWNLOADING -> Text(
                "${(downloadState.progress * 100).toInt()}%",
                color = HiFiColors.AccentNowPlaying,
                fontFamily = KairoMonoFont,
                fontSize = 10.sp
            )
            downloadState?.status == DownloadStatus.FAILED -> IconButton(onClick = onDownload, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Rounded.ErrorOutline, "Reintentar", tint = HiFiColors.AccentError, modifier = Modifier.size(20.dp))
            }
            else -> IconButton(onClick = onDownload, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Outlined.CloudDownload, "Descargar", tint = HiFiColors.TextSecondary, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun repoFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = HiFiColors.AccentNowPlaying,
    unfocusedBorderColor = HiFiColors.BorderStrong,
    focusedTextColor = HiFiColors.TextPrimary,
    unfocusedTextColor = HiFiColors.TextPrimary,
    focusedPlaceholderColor = HiFiColors.TextMuted,
    unfocusedPlaceholderColor = HiFiColors.TextMuted
)
