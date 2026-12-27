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
import androidx.compose.material.icons.rounded.Download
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
import com.hifi.dacplayer.nativeaudio.Uac2Capabilities
import com.hifi.dacplayer.repo.DownloadStatus
import com.hifi.dacplayer.repo.MusicRepoManager
import com.hifi.dacplayer.repo.RemoteTrack
import com.hifi.dacplayer.ui.theme.HiFiColors
import com.hifi.dacplayer.ui.theme.KairoActiveFont
import com.hifi.dacplayer.ui.theme.KairoMonoFont
import com.hifi.dacplayer.ui.theme.KairoRadii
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
    if (!track.id.startsWith("archive:")) return null
    val identifier = track.id.removePrefix("archive:").substringBefore('/')
    return if (identifier.isNotBlank()) "https://archive.org/services/img/$identifier" else null
}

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
 * - Música Libre (Internet Archive Open Lossless en cuadrícula de álbumes)
 * - NAS (Navidrome / Subsonic / WebDAV con cabecera plegable y vista álbum/lista)
 * - Repos JSON (registry.json con reproducción directa y descarga sin permisos SAF)
 */
@Composable
fun RepositoriesScreen(
    uiState: PlayerUiState,
    controller: PlayerController,
    onPickMusicFolder: () -> Unit,
    modifier: Modifier = Modifier
) {
    var mode by remember { mutableStateOf(RepoSourceMode.FREE) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showSchemaDialog by remember { mutableStateOf(false) }
    var repoUrlInput by remember { mutableStateOf("") }
    var catalogQuery by remember { mutableStateOf("") }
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
                    artist = list.firstOrNull()?.artist.orEmpty().ifBlank { "Internet Archive" },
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
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = repoMetrics.contentMaxWidth)
                .fillMaxHeight()
        ) {
            // Selector superior unificado: Música Libre | NAS | Repos JSON
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (repoMetrics.isNarrowPhone) 12.dp else 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RepoSourceMode.entries.forEach { m ->
                    val sel = mode == m
                    val bg by animateColorAsState(
                        if (sel) HiFiColors.AccentNowPlaying else HiFiColors.SurfaceElevated,
                        tween(170),
                        label = "repoModeBg"
                    )
                    val fg by animateColorAsState(
                        if (sel) HiFiColors.AccentOnFill else HiFiColors.TextSecondary,
                        tween(170),
                        label = "repoModeFg"
                    )
                    val count = when (m) {
                        RepoSourceMode.FREE -> uiState.archiveTracks.size
                        RepoSourceMode.NAS -> uiState.nasTracks.size
                        RepoSourceMode.REPOS -> uiState.remoteTracks.size
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .kairoMaterialSurface(
                                shape = RoundedCornerShape(KairoRadii.Control.coerceAtLeast(6.dp)),
                                baseColor = bg,
                                accentTint = HiFiColors.AccentNowPlaying,
                                borderColor = if (sel) HiFiColors.AccentNowPlaying else HiFiColors.BorderSubtle,
                                isControl = true
                            )
                            .clickable {
                                mode = m
                                selectedAlbum = null
                            }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (count > 0) "${m.label} ($count)" else m.label,
                            color = fg,
                            fontFamily = KairoActiveFont,
                            fontSize = 11.5.sp,
                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Vista detalle de álbum seleccionado (Música Libre o NAS)
            val activeAlbum = selectedAlbum
            if (activeAlbum != null) {
                CatalogAlbumDetailView(
                    album = activeAlbum,
                    downloads = uiState.downloads,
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
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    // Buscador estilo catálogo
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedTextField(
                                            value = archiveQuery,
                                            onValueChange = { archiveQuery = it },
                                            placeholder = { Text("Buscar álbum o artista Hi-Res gratis...", color = HiFiColors.TextMuted, fontSize = 12.sp) },
                                            leadingIcon = { Icon(Icons.Rounded.Search, null, tint = HiFiColors.TextSecondary, modifier = Modifier.size(18.dp)) },
                                            singleLine = true,
                                            shape = RoundedCornerShape(KairoRadii.Card.coerceAtLeast(8.dp)),
                                            colors = repoFieldColors(),
                                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                            keyboardActions = KeyboardActions(onSearch = {
                                                if (archiveQuery.isNotBlank()) controller.searchOpenLosslessArchive(archiveQuery)
                                            }),
                                            modifier = Modifier.weight(1f)
                                        )
                                        Box(
                                            modifier = Modifier
                                                .size(50.dp)
                                                .clip(RoundedCornerShape(KairoRadii.Control.coerceAtLeast(8.dp)))
                                                .background(HiFiColors.AccentBitPerfect)
                                                .clickable {
                                                    if (archiveQuery.isNotBlank()) controller.searchOpenLosslessArchive(archiveQuery)
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.Rounded.Search, "Buscar", tint = HiFiColors.AccentOnFill, modifier = Modifier.size(20.dp))
                                        }
                                    }

                                    // Géneros rápidos de descubrimiento (1 toque)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        FREE_MUSIC_GENRES.forEach { (label, query) ->
                                            val sel = archiveQuery.equals(query, ignoreCase = true)
                                            FilterChip(
                                                selected = sel,
                                                onClick = {
                                                    archiveQuery = query
                                                    controller.searchOpenLosslessArchive(query)
                                                },
                                                label = { Text(label, fontFamily = KairoActiveFont, fontSize = 11.5.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium) },
                                                shape = CircleShape,
                                                colors = FilterChipDefaults.filterChipColors(
                                                    selectedContainerColor = HiFiColors.AccentBitPerfect,
                                                    selectedLabelColor = HiFiColors.AccentOnFill,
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

                                    if (uiState.isSearchingArchive) {
                                        Box(Modifier.fillMaxWidth().padding(vertical = 22.dp), contentAlignment = Alignment.Center) {
                                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                CircularProgressIndicator(color = HiFiColors.AccentBitPerfect, modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                                                Text("Explorando grabaciones FLAC públicas...", color = HiFiColors.TextSecondary, fontSize = 12.sp)
                                            }
                                        }
                                    } else if (uiState.archiveError != null) {
                                        Text(uiState.archiveError, color = HiFiColors.AccentWarning, fontSize = 12.sp)
                                    } else if (archiveAlbums.isEmpty()) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .kairoMaterialSurface(RoundedCornerShape(KairoRadii.Card), HiFiColors.Surface, HiFiColors.AccentBitPerfect)
                                                .padding(18.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(Icons.Rounded.LibraryMusic, null, tint = HiFiColors.AccentBitPerfect, modifier = Modifier.size(34.dp))
                                            Text("Música Libre Lossless (FLAC)", color = HiFiColors.TextPrimary, fontFamily = KairoActiveFont, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                                            Text(
                                                "Toca un género arriba (Jazz, Clásica, Rock...) o busca cualquier artista para explorar álbumes con portada y reproducir directo.",
                                                color = HiFiColors.TextSecondary,
                                                fontSize = 11.5.sp
                                            )
                                        }
                                    } else {
                                        Text(
                                            text = "ÁLBUMES LOSSLESS (${archiveAlbums.size})",
                                            color = HiFiColors.TextMuted,
                                            fontFamily = KairoMonoFont,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }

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
                                    // Tarjeta plegable de conexión NAS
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
                                    RemoteTrackRow(
                                        track = trk,
                                        downloadState = uiState.downloads[trk.id],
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
                                RemoteTrackRow(
                                    track = remote,
                                    downloadState = uiState.downloads[remote.id],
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
                .background(
                    Brush.linearGradient(
                        listOf(badgeColor.copy(alpha = 0.24f), HiFiColors.SurfaceElevated)
                    )
                ),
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
                    .kairoMaterialSurface(RoundedCornerShape(KairoRadii.Card), HiFiColors.Surface, HiFiColors.AccentBitPerfect)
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
                        Icon(Icons.Rounded.Album, null, tint = HiFiColors.AccentBitPerfect, modifier = Modifier.size(40.dp))
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(album.title, color = HiFiColors.TextPrimary, fontFamily = KairoActiveFont, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(album.artist, color = HiFiColors.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Button(
                        onClick = { album.tracks.firstOrNull()?.let(onPlayTrack) },
                        colors = ButtonDefaults.buttonColors(containerColor = HiFiColors.AccentBitPerfect, contentColor = HiFiColors.AccentOnFill),
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Reproducir álbum", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        items(album.tracks, key = { "det_${it.id}" }) { trk ->
            RemoteTrackRow(
                track = trk,
                downloadState = downloads[trk.id],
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
            Text(
                text = "${track.artist} · $spec",
                color = HiFiColors.TextSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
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
        when (downloadState?.status) {
            DownloadStatus.DOWNLOADING -> Text(
                "${(downloadState.progress * 100).toInt()}%",
                color = HiFiColors.AccentNowPlaying,
                fontFamily = KairoMonoFont,
                fontSize = 10.sp
            )
            DownloadStatus.COMPLETED -> Icon(Icons.Rounded.CheckCircle, "Descargada", tint = HiFiColors.AccentBitPerfect, modifier = Modifier.size(22.dp))
            DownloadStatus.FAILED -> IconButton(onClick = onDownload, modifier = Modifier.size(34.dp)) {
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
