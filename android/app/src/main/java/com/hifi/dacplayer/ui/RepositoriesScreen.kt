package com.hifi.dacplayer.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddLink
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.hifi.dacplayer.ui.theme.rememberKairoWindowMetrics
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn

/**
 * ════════════════════════════════════════════════════════════════════════════
 * RepositoriesScreen — Repositorios JSON (registry.json) y Descargas estilo Mornye
 * ════════════════════════════════════════════════════════════════════════════
 */
@Composable
fun RepositoriesScreen(
    uiState: PlayerUiState,
    controller: PlayerController,
    onPickMusicFolder: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var showSchemaDialog by remember { mutableStateOf(false) }
    var repoUrlInput by remember { mutableStateOf("") }
    var catalogQuery by remember { mutableStateOf("") }
    var archiveQuery by remember { mutableStateOf("") }
    val savedNas = remember { controller.loadNasConfig() }
    var nasType by remember { mutableStateOf(savedNas.first) }
    var nasUrl by remember { mutableStateOf(savedNas.second) }
    var nasUser by remember { mutableStateOf(savedNas.third) }
    var nasPass by remember { mutableStateOf("") }
    var nasQuery by remember { mutableStateOf("") }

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
            title = {
                Text(AppI18n.tr("repo_add_title"), color = HiFiColors.TextPrimary, fontWeight = FontWeight.Bold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        AppI18n.tr("repo_add_desc"),
                        color = HiFiColors.TextSecondary,
                        fontSize = 12.sp
                    )
                    OutlinedTextField(
                        value = repoUrlInput,
                        onValueChange = { repoUrlInput = it },
                        placeholder = { Text("https://.../registry.json", color = HiFiColors.TextMuted, fontSize = 12.sp) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = HiFiColors.AccentNowPlaying,
                            unfocusedBorderColor = HiFiColors.BorderSubtle,
                            focusedTextColor = HiFiColors.TextPrimary,
                            unfocusedTextColor = HiFiColors.TextPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        controller.addRepositoryUrl(repoUrlInput)
                        repoUrlInput = ""
                        showAddDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = HiFiColors.AccentNowPlaying)
                ) {
                    Text(AppI18n.tr("common_add"), fontFamily = FontFamily.Monospace)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) {
                    Text(AppI18n.tr("common_cancel"), color = HiFiColors.TextSecondary)
                }
            }
        )
    }

    if (showSchemaDialog) {
        val clipboard = LocalClipboardManager.current
        AlertDialog(
            onDismissRequest = { showSchemaDialog = false },
            containerColor = HiFiColors.SurfaceElevated,
            title = {
                Text(AppI18n.tr("repo_schema_title"), color = HiFiColors.TextPrimary, fontWeight = FontWeight.Bold)
            },
            text = {
                Text(
                    text = MusicRepoManager.SAMPLE_REGISTRY_SCHEMA,
                    color = HiFiColors.TextSecondary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    lineHeight = 14.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        clipboard.setText(AnnotatedString(MusicRepoManager.SAMPLE_REGISTRY_SCHEMA))
                        showSchemaDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = HiFiColors.AccentNowPlaying)
                ) {
                    Text(AppI18n.tr("repo_copy_json"), fontFamily = FontFamily.Monospace)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSchemaDialog = false }) {
                    Text(AppI18n.tr("common_close"), color = HiFiColors.TextSecondary)
                }
            }
        )
    }

    val repoMetrics = rememberKairoWindowMetrics()
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = repoMetrics.contentMaxWidth)
            .fillMaxHeight(),
        contentPadding = PaddingValues(
            start = if (repoMetrics.isNarrowPhone) 12.dp else 16.dp,
            end = if (repoMetrics.isNarrowPhone) 12.dp else 16.dp,
            top = 10.dp,
            bottom = 156.dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Barra de acciones de Repositorios
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { showAddDialog = true },
                    colors = ButtonDefaults.buttonColors(containerColor = HiFiColors.AccentNowPlaying),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Outlined.AddLink, null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(AppI18n.tr("repo_add_btn"), fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                }

                OutlinedButton(
                    onClick = { showSchemaDialog = true },
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, HiFiColors.BorderSubtle)
                ) {
                    Icon(Icons.Outlined.Code, "Schema", tint = HiFiColors.TextSecondary, modifier = Modifier.size(18.dp))
                }

                OutlinedButton(
                    onClick = { controller.refreshAllRepositories() },
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, HiFiColors.BorderSubtle)
                ) {
                    Icon(Icons.Outlined.Refresh, "Refresh", tint = HiFiColors.TextPrimary, modifier = Modifier.size(18.dp))
                }
            }
        }

        // ── SERVIDOR NAS / SELF-HOSTED (NAVIDROME · SUBSONIC · WEBDAV) ──
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = HiFiColors.Surface),
                border = BorderStroke(1.dp, HiFiColors.BorderSubtle),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "NAS / NAVIDROME / SUBSONIC / WEBDAV",
                        color = HiFiColors.AccentNowPlaying,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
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
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = nasUser,
                            onValueChange = { nasUser = it },
                            placeholder = { Text(AppI18n.tr("repo_nas_user"), color = HiFiColors.TextMuted, fontSize = 12.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = nasPass,
                            onValueChange = { nasPass = it },
                            placeholder = { Text(AppI18n.tr("repo_nas_pass"), color = HiFiColors.TextMuted, fontSize = 12.sp) },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (nasType == "subsonic") {
                        OutlinedTextField(
                            value = nasQuery,
                            onValueChange = { nasQuery = it },
                            placeholder = { Text(AppI18n.tr("repo_nas_search"), color = HiFiColors.TextMuted, fontSize = 12.sp) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Button(
                        onClick = { controller.browseNasServer(nasType, nasUrl, nasUser, nasPass, nasQuery) },
                        enabled = !uiState.isBrowsingNas && nasUrl.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = HiFiColors.AccentNowPlaying),
                        shape = CircleShape,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (uiState.isBrowsingNas) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.Black)
                        } else {
                            Text(AppI18n.tr("repo_nas_browse"), fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = Color.Black, fontWeight = FontWeight.Bold)
                        }
                    }
                    uiState.nasError?.let { err ->
                        Text(err, color = HiFiColors.AccentWarning, fontSize = 11.sp)
                    }
                }
            }
        }
        if (uiState.nasTracks.isNotEmpty()) {
            items(uiState.nasTracks, key = { "nas_${it.id}" }) { trk ->
                RemoteTrackRow(
                    track = trk,
                    downloadState = uiState.downloads[trk.id],
                    onDownload = { controller.downloadRemoteTrack(trk) }
                )
            }
        }

        // Aviso si aún no hay carpeta de destino para descargas
        if (uiState.savedFolders.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = HiFiColors.AccentWarning.copy(alpha = 0.14f)),
                    border = BorderStroke(0.5.dp, HiFiColors.AccentWarning.copy(alpha = 0.5f)),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPickMusicFolder() }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            AppI18n.tr("repo_need_folder"),
                            color = HiFiColors.TextPrimary,
                            fontSize = 12.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Catálogo público legal Hi-Res / FLAC (Internet Archive Open Lossless)
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = HiFiColors.Surface),
                border = BorderStroke(0.5.dp, HiFiColors.BorderSubtle),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
                    Text(
                        text = AppI18n.tr("repo_archive_hdr"),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = HiFiColors.AccentBitPerfect
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = AppI18n.tr("repo_archive_sub"),
                        color = HiFiColors.TextSecondary,
                        fontSize = 11.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = archiveQuery,
                            onValueChange = { archiveQuery = it },
                            placeholder = { Text(AppI18n.tr("repo_archive_hint"), color = HiFiColors.TextMuted, fontSize = 12.sp) },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = {
                                    controller.searchOpenLosslessArchive(archiveQuery.ifBlank { "jazz" })
                                }
                            ),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = HiFiColors.AccentBitPerfect,
                                unfocusedBorderColor = Color.Transparent,
                                focusedContainerColor = HiFiColors.SurfaceElevated,
                                unfocusedContainerColor = HiFiColors.SurfaceElevated,
                                focusedTextColor = HiFiColors.TextPrimary,
                                unfocusedTextColor = HiFiColors.TextPrimary
                            ),
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = { controller.searchOpenLosslessArchive(archiveQuery.ifBlank { "jazz" }) },
                            colors = ButtonDefaults.buttonColors(containerColor = HiFiColors.AccentBitPerfect),
                            shape = RoundedCornerShape(16.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp)
                        ) {
                            Icon(Icons.Outlined.Search, "Search", tint = Color.Black, modifier = Modifier.size(18.dp))
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    val presets = listOf("24bit Jazz", "Classical FLAC", "Live Acoustic", "Ambient", "Electronic")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        presets.forEach { preset ->
                            FilterChip(
                                selected = archiveQuery.equals(preset, ignoreCase = true),
                                onClick = {
                                    archiveQuery = preset
                                    controller.searchOpenLosslessArchive(preset)
                                },
                                label = { Text(preset, fontSize = 11.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = HiFiColors.AccentBitPerfect.copy(alpha = 0.22f),
                                    selectedLabelColor = HiFiColors.AccentBitPerfect,
                                    containerColor = HiFiColors.SurfaceElevated,
                                    labelColor = HiFiColors.TextSecondary
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = archiveQuery.equals(preset, ignoreCase = true),
                                    borderColor = HiFiColors.BorderSubtle
                                )
                            )
                        }
                    }
                }
            }
        }

        if (uiState.isSearchingArchive) {
            item {
                Box(modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = HiFiColors.AccentBitPerfect, modifier = Modifier.size(26.dp))
                }
            }
        } else if (uiState.archiveError != null) {
            item {
                Text(
                    text = uiState.archiveError,
                    color = HiFiColors.TextSecondary,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }

        if (uiState.archiveTracks.isNotEmpty()) {
            item {
                Text(
                    text = AppI18n.trf("repo_archive_results", uiState.archiveTracks.size),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    color = HiFiColors.TextMuted
                )
            }
            items(uiState.archiveTracks, key = { "arch_${it.id}" }) { remote ->
                RemoteTrackRow(
                    track = remote,
                    downloadState = uiState.downloads[remote.id],
                    onDownload = { controller.downloadRemoteTrack(remote) }
                )
                HorizontalDivider(color = HiFiColors.BorderSubtle.copy(alpha = 0.5f), thickness = 0.5.dp)
            }
        }

        // Lista de repositorios agregados
        if (uiState.repositories.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = HiFiColors.Surface),
                    border = BorderStroke(0.5.dp, HiFiColors.BorderSubtle),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(Icons.Outlined.CloudDownload, null, tint = HiFiColors.TextMuted, modifier = Modifier.size(40.dp))
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(AppI18n.tr("repo_none"), color = HiFiColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            AppI18n.tr("repo_none_desc"),
                            color = HiFiColors.TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        } else {
            item {
                Text(
                    text = AppI18n.trf("repo_installed", uiState.repositories.size),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    color = HiFiColors.TextMuted
                )
            }
            items(uiState.repositories, key = { it.url }) { repo ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = HiFiColors.Surface),
                    border = BorderStroke(0.5.dp, HiFiColors.BorderSubtle),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(repo.name, color = HiFiColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = repo.lastError ?: "${repo.trackCount} tracks · ${repo.url}",
                                color = if (repo.lastError != null) HiFiColors.AccentError else HiFiColors.TextSecondary,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Switch(
                            checked = repo.enabled,
                            onCheckedChange = { controller.toggleRepository(repo.url, it) },
                            colors = SwitchDefaults.colors(checkedTrackColor = HiFiColors.AccentNowPlaying)
                        )
                        IconButton(onClick = { controller.removeRepository(repo.url) }) {
                            Icon(Icons.Outlined.DeleteOutline, "Remove", tint = HiFiColors.TextMuted, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }

        // Indicador de carga
        if (uiState.isRefreshingRepos) {
            item {
                Box(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = HiFiColors.AccentNowPlaying, modifier = Modifier.size(26.dp))
                }
            }
        }

        // Catálogo descargable de todos los repos activos
        if (uiState.remoteTracks.isNotEmpty()) {
            item {
                Spacer(modifier = Modifier.height(4.dp))
                OutlinedTextField(
                    value = catalogQuery,
                    onValueChange = { catalogQuery = it },
                    placeholder = { Text(AppI18n.tr("repo_search_tracks"), color = HiFiColors.TextMuted, fontSize = 13.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = HiFiColors.AccentNowPlaying,
                        unfocusedBorderColor = Color.Transparent,
                        focusedContainerColor = HiFiColors.SurfaceElevated,
                        unfocusedContainerColor = HiFiColors.SurfaceElevated,
                        focusedTextColor = HiFiColors.TextPrimary,
                        unfocusedTextColor = HiFiColors.TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            items(filteredCatalog, key = { it.id }) { remote ->
                RemoteTrackRow(
                    track = remote,
                    downloadState = uiState.downloads[remote.id],
                    onDownload = { controller.downloadRemoteTrack(remote) }
                )
                HorizontalDivider(color = HiFiColors.BorderSubtle.copy(alpha = 0.5f), thickness = 0.5.dp)
            }
        }
    }
    }
}

@Composable
private fun RemoteTrackRow(
    track: RemoteTrack,
    downloadState: com.hifi.dacplayer.repo.TrackDownloadState?,
    onDownload: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                color = HiFiColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "${track.artist} · ${Uac2Capabilities.formatSampleRate(track.sampleRate)}",
                    color = HiFiColors.TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(modifier = Modifier.width(6.dp))
                QualityBadge(track.badge)
            }
        }

        Spacer(modifier = Modifier.width(10.dp))

        when (downloadState?.status) {
            DownloadStatus.DOWNLOADING -> {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(40.dp)) {
                    CircularProgressIndicator(
                        progress = { downloadState.progress.coerceIn(0.05f, 1f) },
                        color = HiFiColors.AccentNowPlaying,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(28.dp)
                    )
                    Text(
                        text = "${(downloadState.progress * 100).toInt()}",
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                        color = HiFiColors.TextPrimary
                    )
                }
            }
            DownloadStatus.COMPLETED -> {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Downloaded",
                    tint = HiFiColors.AccentBitPerfect,
                    modifier = Modifier.size(26.dp)
                )
            }
            DownloadStatus.FAILED -> {
                IconButton(onClick = onDownload) {
                    Icon(Icons.Rounded.ErrorOutline, "Retry download", tint = HiFiColors.AccentError)
                }
            }
            else -> {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(HiFiColors.SurfaceElevated)
                        .clickable { onDownload() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = "Download",
                        tint = HiFiColors.AccentNowPlaying,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}
