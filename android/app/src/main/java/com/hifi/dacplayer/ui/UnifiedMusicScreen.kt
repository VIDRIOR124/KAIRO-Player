package com.hifi.dacplayer.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.ui.text.style.TextAlign
import com.hifi.dacplayer.library.AudioQualityBadge
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hifi.dacplayer.library.LibraryTrack
import com.hifi.dacplayer.library.LocalLibraryIndex
import com.hifi.dacplayer.radio.RadioStation
import com.hifi.dacplayer.repo.RemoteTrack
import com.hifi.dacplayer.telegram.mtproto.TelegramTdClient
import com.hifi.dacplayer.telegram.mtproto.TgDiscoveredAudio
import com.hifi.dacplayer.ui.theme.HiFiColors
import com.hifi.dacplayer.ui.theme.KairoActiveFont
import com.hifi.dacplayer.ui.theme.KairoMonoFont
import com.hifi.dacplayer.ui.theme.KairoRadii
import com.hifi.dacplayer.ui.theme.KairoUiFont
import com.hifi.dacplayer.ui.theme.rememberKairoWindowMetrics
import java.util.Locale

private enum class UnifiedSource(val label: String) {
    ALL("Todo"),
    LOCAL("Local"),
    PC("PC / Red"),
    CATALOG("Descubrir / NAS"),
    TELEGRAM("Telegram"),
    RADIO("Radio")
}

private sealed interface UnifiedEntry {
    val key: String
    val source: UnifiedSource
    val title: String
    val subtitle: String
    val searchText: String
    val badgeColor: Color
    val badgeLabel: String
    val isInLibrary: Boolean

    data class Local(val track: LibraryTrack) : UnifiedEntry {
        override val key = "loc_${track.id}"
        override val source = UnifiedSource.LOCAL
        override val title = track.title
        override val subtitle = listOf(track.artist, track.album).filter { it.isNotBlank() }.joinToString(" · ")
        override val searchText = "${track.title} ${track.artist} ${track.album}".lowercase(Locale.ROOT)
        override val badgeColor = HiFiColors.AccentBitPerfect
        override val badgeLabel = "LOCAL"
        override val isInLibrary = true
    }

    data class RemotePc(val item: com.hifi.dacplayer.connect.RemoteLibraryItem, override val isInLibrary: Boolean) : UnifiedEntry {
        override val key = "pc_${item.id}"
        override val source = UnifiedSource.PC
        override val title = item.title
        override val subtitle = listOf(item.artist, item.album).filter { it.isNotBlank() }.joinToString(" · ")
        override val searchText = "${item.title} ${item.artist} ${item.album}".lowercase(Locale.ROOT)
        override val badgeColor = HiFiColors.AccentPcm
        override val badgeLabel = if (isInLibrary) "✓ LOCAL" else "PC"
    }

    data class Catalog(val track: RemoteTrack, val kindLabel: String, val color: Color, override val isInLibrary: Boolean) : UnifiedEntry {
        override val key = "cat_${kindLabel}_${track.id}"
        override val source = UnifiedSource.CATALOG
        override val title = track.title
        override val subtitle = listOf(track.artist, track.album).filter { it.isNotBlank() }.joinToString(" · ")
        override val searchText = "${track.title} ${track.artist} ${track.album} ${track.repoName}".lowercase(Locale.ROOT)
        override val badgeColor = if (isInLibrary) HiFiColors.AccentBitPerfect else color
        override val badgeLabel = if (isInLibrary) "✓ LOCAL" else kindLabel
    }

    data class Telegram(val item: TgDiscoveredAudio, override val isInLibrary: Boolean) : UnifiedEntry {
        override val key = "tg_${item.audio.fileId}"
        override val source = UnifiedSource.TELEGRAM
        override val title = item.audio.title.ifBlank { item.audio.fileName.substringBeforeLast('.') }
        override val subtitle = listOf(item.audio.performer.ifBlank { "@${item.username}" }, item.audio.extension).filter { it.isNotBlank() }.joinToString(" · ")
        override val searchText = "$title ${item.audio.performer} ${item.username} ${item.audio.extension}".lowercase(Locale.ROOT)
        override val badgeColor = if (isInLibrary) HiFiColors.AccentBitPerfect else Color(0xFF38A5E0)
        override val badgeLabel = if (isInLibrary) "✓ LOCAL" else "TG"
    }

    data class Radio(val station: RadioStation) : UnifiedEntry {
        override val key = "rad_${station.uuid}_${station.url}"
        override val source = UnifiedSource.RADIO
        override val title = station.name
        override val subtitle = listOf(station.country, station.codec.uppercase(Locale.ROOT)).filter { it.isNotBlank() }.joinToString(" · ")
        override val searchText = "${station.name} ${station.country} ${station.tags} ${station.codec}".lowercase(Locale.ROOT)
        override val badgeColor = HiFiColors.AccentError
        override val badgeLabel = "LIVE"
        override val isInLibrary = false
    }
}

private val EXPLORE_DISCOVERY_GENRES = listOf(
    "" to "Tendencias",
    "Electronic" to "Electrónica",
    "Lo-Fi" to "Lo-Fi",
    "Rock" to "Rock",
    "Pop" to "Pop",
    "Hip-Hop/Rap" to "Hip-Hop",
    "Jazz" to "Jazz",
    "Ambient" to "Ambient",
    "Classical" to "Clásica",
    "Indie" to "Indie"
)

private data class UnifiedAlbumCardData(
    val key: String,
    val title: String,
    val artist: String,
    val badge: String,
    val color: Color,
    val localTrack: LibraryTrack? = null,
    val localAlbumName: String? = null,
    val coverUrl: String? = null,
    val firstRemoteTrack: RemoteTrack? = null
)

/**
 * Hub Unificado de Música (Local + PC / Red + Descubrir / NAS / Libre + Telegram + Radio).
 * Carga automáticamente el catálogo abierto de descubrimiento al abrirse y detecta
 * qué pistas ya tienes guardadas en tu biblioteca local.
 */
@Composable
fun UnifiedMusicScreen(
    uiState: PlayerUiState,
    controller: PlayerController,
    onOpenLocalAlbum: (String) -> Unit,
    onOpenNetworkSubTab: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    LaunchedEffect(Unit) {
        controller.loadDiscoveryIfNeeded()
        if (uiState.radioStations.isEmpty() && !uiState.radioLoading) {
            controller.loadRadioStations()
        }
    }

    val context = LocalContext.current
    val metrics = rememberKairoWindowMetrics()
    val topInset = LocalKairoTopBarInset.current
    val localIndex = remember(uiState.libraryTracks) { LocalLibraryIndex(uiState.libraryTracks) }
    var query by remember { mutableStateOf("") }
    var activeSource by remember { mutableStateOf(UnifiedSource.ALL) }
    var activeCollectionTab by remember { mutableStateOf(0) } // 0=Masters, 1=Álbumes, 2=Artistas, 3=Recientes
    val tgAudios = TelegramTdClient.discoveredAudios

    val hiResTracks = remember(uiState.libraryTracks) {
        uiState.libraryTracks.filter {
            it.badge == AudioQualityBadge.DSD || it.badge == AudioQualityBadge.HR
        }
    }
    val favoriteTracks = remember(uiState.libraryTracks, uiState.favoriteTrackIds) {
        uiState.libraryTracks.filter { it.id in uiState.favoriteTrackIds }
    }
    val recentTracks = remember(uiState.libraryTracks) {
        uiState.libraryTracks.asReversed().distinctBy { it.album.ifBlank { it.id } }.take(12)
    }
    val topArtists = remember(uiState.libraryTracks) {
        uiState.libraryTracks
            .filter { it.artist.isNotBlank() && !it.artist.equals("Unknown", true) && !it.artist.equals("Desconocido", true) }
            .groupBy { it.artist }
            .entries
            .sortedByDescending { it.value.size }
            .take(12)
            .map { (artist, list) -> Triple(artist, list.first(), list) }
    }
    val quickRadioStations = remember(uiState.radioFavorites, uiState.radioStations) {
        (uiState.radioFavorites + uiState.radioStations).distinctBy { it.url }.take(10)
    }

    val allEntries = remember(
        uiState.libraryTracks,
        uiState.remoteLibrary,
        uiState.discoveryTracks,
        uiState.nasTracks,
        uiState.archiveTracks,
        uiState.remoteTracks,
        tgAudios,
        uiState.radioFavorites,
        uiState.radioStations,
        localIndex
    ) {
        val list = mutableListOf<UnifiedEntry>()
        uiState.libraryTracks.forEach { list.add(UnifiedEntry.Local(it)) }
        uiState.remoteLibrary.forEach { r ->
            val owned = localIndex.findMatch(r.title, r.artist, r.fileName) != null
            list.add(UnifiedEntry.RemotePc(r, owned))
        }
        uiState.discoveryTracks.forEach { d ->
            val owned = localIndex.findMatch(d.title, d.artist, d.fileName) != null
            list.add(UnifiedEntry.Catalog(d, "ABIERTO", HiFiColors.AccentBitPerfect, owned))
        }
        uiState.nasTracks.forEach { n ->
            val owned = localIndex.findMatch(n.title, n.artist, n.fileName) != null
            list.add(UnifiedEntry.Catalog(n, "NAS", HiFiColors.AccentNowPlaying, owned))
        }
        uiState.archiveTracks.forEach { a ->
            val owned = localIndex.findMatch(a.title, a.artist, a.fileName) != null
            list.add(UnifiedEntry.Catalog(a, "FLAC", HiFiColors.AccentBitPerfect, owned))
        }
        uiState.remoteTracks.forEach { rp ->
            val owned = localIndex.findMatch(rp.title, rp.artist, rp.fileName) != null
            list.add(UnifiedEntry.Catalog(rp, "REPO", HiFiColors.AccentDsd, owned))
        }
        tgAudios.forEach { tg ->
            val owned = localIndex.findMatch(tg.audio.title, tg.audio.performer, tg.audio.fileName) != null
            list.add(UnifiedEntry.Telegram(tg, owned))
        }
        val radCombined = (uiState.radioFavorites + uiState.radioStations).distinctBy { it.url }.take(24)
        radCombined.forEach { list.add(UnifiedEntry.Radio(it)) }
        list
    }

    val counts = remember(allEntries) {
        UnifiedSource.entries.associateWith { src ->
            if (src == UnifiedSource.ALL) allEntries.size else allEntries.count { it.source == src }
        }
    }
    val activeSourceCount = remember(counts) {
        UnifiedSource.entries.count { it != UnifiedSource.ALL && (counts[it] ?: 0) > 0 }
    }

    val filteredEntries = remember(allEntries, query, activeSource) {
        val q = query.trim().lowercase(Locale.ROOT)
        allEntries.filter { e ->
            (activeSource == UnifiedSource.ALL || e.source == activeSource) &&
                (q.isEmpty() || e.searchText.contains(q))
        }.take(180)
    }

    val featuredAlbums = remember(uiState.libraryTracks, uiState.archiveTracks, uiState.nasTracks) {
        val out = mutableListOf<UnifiedAlbumCardData>()
        uiState.libraryTracks
            .filter { it.album.isNotBlank() }
            .groupBy { it.album }
            .entries
            .take(8)
            .forEach { (alb, tracks) ->
                val rep = tracks.first()
                out.add(
                    UnifiedAlbumCardData(
                        key = "u_loc_$alb",
                        title = alb,
                        artist = rep.artist,
                        badge = "LOCAL",
                        color = HiFiColors.AccentBitPerfect,
                        localTrack = rep,
                        localAlbumName = alb
                    )
                )
            }
        uiState.archiveTracks
            .groupBy { it.album.ifBlank { it.title } }
            .entries
            .take(6)
            .forEach { (alb, tracks) ->
                val first = tracks.first()
                out.add(
                    UnifiedAlbumCardData(
                        key = "u_arch_$alb",
                        title = alb,
                        artist = first.artist,
                        badge = "FLAC",
                        color = HiFiColors.AccentBitPerfect,
                        coverUrl = remoteTrackCoverUrl(first),
                        firstRemoteTrack = first
                    )
                )
            }
        uiState.nasTracks
            .groupBy { it.album.ifBlank { it.repoName.ifBlank { "NAS" } } }
            .entries
            .take(6)
            .forEach { (alb, tracks) ->
                val first = tracks.first()
                out.add(
                    UnifiedAlbumCardData(
                        key = "u_nas_$alb",
                        title = alb,
                        artist = first.artist,
                        badge = "NAS",
                        color = HiFiColors.AccentNowPlaying,
                        firstRemoteTrack = first
                    )
                )
            }
        out
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = metrics.contentMaxWidth)
                .fillMaxHeight(),
            contentPadding = PaddingValues(
                start = if (metrics.isNarrowPhone) 12.dp else 16.dp,
                end = if (metrics.isNarrowPhone) 12.dp else 16.dp,
                top = topInset + 6.dp,
                bottom = 172.dp
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "u_search") {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(AppI18n.tr("explore_search_hint"), color = HiFiColors.TextMuted, fontFamily = KairoUiFont, fontSize = 12.sp) },
                    leadingIcon = { Icon(Icons.Rounded.Search, null, tint = HiFiColors.TextSecondary, modifier = Modifier.size(18.dp)) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Rounded.Close, "Limpiar", tint = HiFiColors.TextSecondary, modifier = Modifier.size(17.dp))
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(KairoRadii.Card.coerceAtLeast(8.dp)),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = HiFiColors.AccentNowPlaying,
                        unfocusedBorderColor = HiFiColors.BorderSubtle,
                        focusedContainerColor = HiFiColors.SurfaceElevated,
                        unfocusedContainerColor = HiFiColors.SurfaceElevated,
                        focusedTextColor = HiFiColors.TextPrimary,
                        unfocusedTextColor = HiFiColors.TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            item(key = "u_hero") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .kairoMaterialSurface(
                            shape = RoundedCornerShape(KairoRadii.Card),
                            baseColor = HiFiColors.Surface,
                            accentTint = HiFiColors.AccentNowPlaying,
                            elevated = true
                        )
                        .background(Brush.horizontalGradient(listOf(HiFiColors.AccentNowPlaying.copy(alpha = 0.16f), Color.Transparent)))
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("BIBLIOTECA UNIFICADA", color = HiFiColors.AccentNowPlaying, fontFamily = KairoMonoFont, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        Text(
                            text = "${allEntries.size} elementos · $activeSourceCount fuente${if (activeSourceCount == 1) "" else "s"}",
                            color = HiFiColors.TextPrimary,
                            fontFamily = KairoActiveFont,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text("Tu música y descubrimiento en un solo lugar", color = HiFiColors.TextSecondary, fontSize = 11.5.sp)
                    }
                    Button(
                        onClick = {
                            if (uiState.libraryTracks.isNotEmpty()) {
                                val shuffled = uiState.libraryTracks.shuffled()
                                controller.playTrackFromList(shuffled.first(), shuffled)
                            } else {
                                onOpenNetworkSubTab(0)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = HiFiColors.AccentNowPlaying, contentColor = HiFiColors.AccentOnFill),
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Rounded.Shuffle, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(if (uiState.libraryTracks.isNotEmpty()) "Aleatorio" else "Explorar", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            item(key = "u_chips") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    UnifiedSource.entries.forEach { src ->
                        val sel = activeSource == src
                        val c = counts[src] ?: 0
                        val bg by animateColorAsState(if (sel) HiFiColors.AccentNowPlaying else HiFiColors.SurfaceElevated, tween(160), label = "uSrcBg")
                        val fg by animateColorAsState(if (sel) HiFiColors.AccentOnFill else HiFiColors.TextSecondary, tween(160), label = "uSrcFg")
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(bg)
                                .border(1.dp, if (sel) HiFiColors.AccentNowPlaying else HiFiColors.BorderSubtle, CircleShape)
                                .clickable { activeSource = src }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("${src.label} ($c)", color = fg, fontFamily = KairoUiFont, fontSize = 11.5.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
                        }
                    }
                }
            }

            if (activeSource == UnifiedSource.ALL && query.isBlank()) {
                // Ritmo 2: Mezclas rápidas 2×2
                item(key = "u_quick_mixes") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Spacer(Modifier.height(6.dp))
                        Text("ACCESOS Y MEZCLAS RÁPIDAS", color = HiFiColors.TextMuted, fontFamily = KairoMonoFont, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ExploreQuickMixCard(
                                title = "Masters DSD & HR",
                                subtitle = if (hiResTracks.isNotEmpty()) "${hiResTracks.size} pistas Hi-Res" else "Explora FLAC",
                                icon = Icons.Rounded.GraphicEq,
                                accent = HiFiColors.AccentDsd,
                                onClick = {
                                    if (hiResTracks.isNotEmpty()) {
                                        val shuf = hiResTracks.shuffled()
                                        controller.playTrackFromList(shuf.first(), shuf)
                                    } else {
                                        onOpenNetworkSubTab(0)
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                            ExploreQuickMixCard(
                                title = "Tus Favoritas",
                                subtitle = if (favoriteTracks.isNotEmpty()) "${favoriteTracks.size} guardadas" else "Marca con ♥",
                                icon = Icons.Rounded.Favorite,
                                accent = HiFiColors.AccentNowPlaying,
                                onClick = {
                                    if (favoriteTracks.isNotEmpty()) {
                                        val shuf = favoriteTracks.shuffled()
                                        controller.playTrackFromList(shuf.first(), shuf)
                                    } else if (uiState.libraryTracks.isNotEmpty()) {
                                        val shuf = uiState.libraryTracks.shuffled()
                                        controller.playTrackFromList(shuf.first(), shuf)
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ExploreQuickMixCard(
                                title = "Mix Descubrir",
                                subtitle = if (uiState.discoveryTracks.isNotEmpty()) "${uiState.discoveryTracks.size} tendencias" else "Catálogo libre",
                                icon = Icons.Rounded.Explore,
                                accent = HiFiColors.AccentBitPerfect,
                                onClick = {
                                    val pick = uiState.discoveryTracks.randomOrNull()
                                    if (pick != null) controller.playRemoteCatalogTrack(pick)
                                    else onOpenNetworkSubTab(0)
                                },
                                modifier = Modifier.weight(1f)
                            )
                            ExploreQuickMixCard(
                                title = "Radio en Vivo",
                                subtitle = if (quickRadioStations.isNotEmpty()) "${quickRadioStations.size} emisoras listas" else "Sintonizar",
                                icon = Icons.Rounded.Radio,
                                accent = HiFiColors.AccentError,
                                onClick = {
                                    val st = quickRadioStations.firstOrNull()
                                    if (st != null) controller.playRadioStation(st)
                                    else controller.loadRadioStations()
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // Ritmo 3: "Para Descubrir" + selector inline de géneros
                item(key = "u_disc_hdr") {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("PARA DESCUBRIR", color = HiFiColors.TextMuted, fontFamily = KairoMonoFont, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        Text(
                            text = "Ver todo →",
                            color = HiFiColors.AccentNowPlaying,
                            fontFamily = KairoMonoFont,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable { onOpenNetworkSubTab(0) }
                        )
                    }
                }
                item(key = "u_disc_genres") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        EXPLORE_DISCOVERY_GENRES.forEach { (genreKey, genreLabel) ->
                            val sel = uiState.discoveryGenre.equals(genreKey, ignoreCase = true)
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (sel) HiFiColors.AccentNowPlaying else HiFiColors.SurfaceElevated)
                                    .border(1.dp, if (sel) HiFiColors.AccentNowPlaying else HiFiColors.BorderSubtle, CircleShape)
                                    .clickable { controller.loadDiscoveryCatalog(genre = genreKey) }
                                    .padding(horizontal = 11.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = genreLabel,
                                    color = if (sel) HiFiColors.AccentOnFill else HiFiColors.TextSecondary,
                                    fontFamily = KairoUiFont,
                                    fontSize = 11.sp,
                                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
                item(key = "u_disc_row") {
                    if (uiState.discoveryLoading && uiState.discoveryTracks.isEmpty()) {
                        Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = HiFiColors.AccentNowPlaying, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                        }
                    } else if (uiState.discoveryTracks.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(uiState.discoveryTracks.take(14), key = { "u_d_${it.id}" }) { trk ->
                                val owned = remember(localIndex, trk.title, trk.artist, trk.fileName) {
                                    localIndex.findMatch(trk.title, trk.artist, trk.fileName) != null
                                }
                                UnifiedAlbumTile(
                                    album = UnifiedAlbumCardData(
                                        key = trk.id,
                                        title = trk.title,
                                        artist = trk.artist,
                                        badge = if (owned) "✓ LOCAL" else "NUEVO",
                                        color = if (owned) HiFiColors.AccentBitPerfect else HiFiColors.AccentNowPlaying,
                                        coverUrl = remoteTrackCoverUrl(trk),
                                        firstRemoteTrack = trk
                                    ),
                                    controller = controller,
                                    onClick = { controller.playRemoteCatalogTrack(trk) }
                                )
                            }
                        }
                    }
                }

                // Ritmo 4: Tu Colección unificada (selector inline Masters | Álbumes | Artistas | Recientes)
                if (hiResTracks.isNotEmpty() || featuredAlbums.isNotEmpty() || topArtists.isNotEmpty() || recentTracks.isNotEmpty()) {
                    item(key = "u_col_hdr") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Spacer(Modifier.height(10.dp))
                            Text("TU COLECCIÓN", color = HiFiColors.TextMuted, fontFamily = KairoMonoFont, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf("Masters DSD/HR", "Álbumes", "Artistas", "Recientes").forEachIndexed { idx, lbl ->
                                    val sel = activeCollectionTab == idx
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(if (sel) HiFiColors.AccentNowPlaying else HiFiColors.SurfaceElevated)
                                            .border(1.dp, if (sel) HiFiColors.AccentNowPlaying else HiFiColors.BorderSubtle, CircleShape)
                                            .clickable { activeCollectionTab = idx }
                                            .padding(horizontal = 11.dp, vertical = 5.dp)
                                    ) {
                                        Text(
                                            text = lbl,
                                            color = if (sel) HiFiColors.AccentOnFill else HiFiColors.TextSecondary,
                                            fontFamily = KairoUiFont,
                                            fontSize = 11.sp,
                                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                    item(key = "u_col_row") {
                        when (activeCollectionTab) {
                            0 -> if (hiResTracks.isNotEmpty()) {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    items(hiResTracks.distinctBy { it.album.ifBlank { it.id } }.take(12), key = { "u_hr_${it.id}" }) { trk ->
                                        UnifiedAlbumTile(
                                            album = UnifiedAlbumCardData(
                                                key = "hr_${trk.id}",
                                                title = trk.title,
                                                artist = trk.artist,
                                                badge = if (trk.badge == AudioQualityBadge.DSD) "◆ DSD" else "▲ HR",
                                                color = HiFiColors.AccentDsd,
                                                localTrack = trk
                                            ),
                                            controller = controller,
                                            onClick = { controller.playTrackFromList(trk, hiResTracks) }
                                        )
                                    }
                                }
                            } else {
                                Text("Aún no tienes pistas DSD o Hi-Res locales.", color = HiFiColors.TextMuted, fontFamily = KairoUiFont, fontSize = 11.5.sp)
                            }
                            1 -> if (featuredAlbums.isNotEmpty()) {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    items(featuredAlbums, key = { it.key }) { alb ->
                                        UnifiedAlbumTile(
                                            album = alb,
                                            controller = controller,
                                            onClick = {
                                                when {
                                                    alb.localAlbumName != null -> onOpenLocalAlbum(alb.localAlbumName)
                                                    alb.firstRemoteTrack != null -> controller.playRemoteCatalogTrack(alb.firstRemoteTrack)
                                                }
                                            }
                                        )
                                    }
                                }
                            } else {
                                Text("Agrega carpetas para ver tus álbumes aquí.", color = HiFiColors.TextMuted, fontFamily = KairoUiFont, fontSize = 11.5.sp)
                            }
                            2 -> if (topArtists.isNotEmpty()) {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    items(topArtists, key = { "u_ar_${it.first}" }) { (artistName, repTrack, artistTracks) ->
                                        Column(
                                            modifier = Modifier
                                                .width(84.dp)
                                                .clip(RoundedCornerShape(KairoRadii.Card))
                                                .clickable { controller.playTrackFromList(artistTracks.first(), artistTracks) }
                                                .padding(vertical = 4.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(70.dp)
                                                    .clip(CircleShape)
                                                    .border(1.5.dp, HiFiColors.AccentNowPlaying.copy(alpha = 0.45f), CircleShape)
                                            ) {
                                                TrackArtwork(
                                                    track = repTrack,
                                                    controller = controller,
                                                    size = 70.dp,
                                                    cornerRadius = 35.dp,
                                                    decodePx = 180,
                                                    showObi = false,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            }
                                            Text(
                                                text = artistName,
                                                color = HiFiColors.TextPrimary,
                                                fontFamily = KairoUiFont,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                textAlign = TextAlign.Center
                                            )
                                            Text(
                                                text = "${artistTracks.size} pistas",
                                                color = HiFiColors.TextMuted,
                                                fontFamily = KairoMonoFont,
                                                fontSize = 9.5.sp,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            } else {
                                Text("Sin artistas destacados aún.", color = HiFiColors.TextMuted, fontFamily = KairoUiFont, fontSize = 11.5.sp)
                            }
                            else -> if (recentTracks.isNotEmpty()) {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    items(recentTracks, key = { "u_rec_${it.id}" }) { trk ->
                                        UnifiedAlbumTile(
                                            album = UnifiedAlbumCardData(
                                                key = "rec_${trk.id}",
                                                title = trk.title,
                                                artist = trk.artist,
                                                badge = trk.extension.uppercase(Locale.ROOT).take(4).ifBlank { "LOCAL" },
                                                color = HiFiColors.AccentPcm,
                                                localTrack = trk
                                            ),
                                            controller = controller,
                                            onClick = { controller.playTrackFromList(trk, recentTracks) }
                                        )
                                    }
                                }
                            } else {
                                Text("No hay pistas recientes.", color = HiFiColors.TextMuted, fontFamily = KairoUiFont, fontSize = 11.5.sp)
                            }
                        }
                    }
                }

                // Ritmo 5: En Vivo & Radio
                if (quickRadioStations.isNotEmpty()) {
                    item(key = "u_rad_hdr") {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = if (uiState.radioFavorites.isNotEmpty()) "RADIO FAVORITAS Y EN VIVO" else "EMISORAS EN VIVO",
                            color = HiFiColors.TextMuted,
                            fontFamily = KairoMonoFont,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    item(key = "u_rad_row") {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(quickRadioStations, key = { "u_fav_r_${it.url}" }) { st ->
                                val favBmp by produceState<android.graphics.Bitmap?>(
                                    initialValue = controller.getCachedRadioFavicon(st.favicon),
                                    key1 = st.favicon
                                ) {
                                    val c = controller.getCachedRadioFavicon(st.favicon)
                                    value = c ?: if (st.favicon.isNotBlank()) controller.loadRadioFavicon(st.favicon) else null
                                }
                                Row(
                                    modifier = Modifier
                                        .kairoMaterialSurface(RoundedCornerShape(KairoRadii.Control), HiFiColors.Surface, HiFiColors.AccentError, isControl = true)
                                        .clickable { controller.playRadioStation(st) }
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(HiFiColors.SurfaceElevated),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        val b = favBmp
                                        if (b != null) {
                                            Image(
                                                bitmap = b.asImageBitmap(),
                                                contentDescription = st.name,
                                                contentScale = ContentScale.Crop,
                                                filterQuality = FilterQuality.Medium,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            Icon(Icons.Rounded.Radio, null, tint = HiFiColors.AccentError, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                    Column(modifier = Modifier.widthIn(max = 148.dp)) {
                                        Text(st.name, color = HiFiColors.TextPrimary, fontFamily = KairoActiveFont, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            text = listOf(st.country, st.codec.uppercase(Locale.ROOT)).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "EN VIVO" },
                                            color = HiFiColors.TextMuted,
                                            fontFamily = KairoMonoFont,
                                            fontSize = 9.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item(key = "u_list_hdr") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (activeSource == UnifiedSource.ALL) "TODO EL CATÁLOGO" else activeSource.label.uppercase(Locale.ROOT),
                        color = HiFiColors.TextMuted,
                        fontFamily = KairoMonoFont,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (activeSource == UnifiedSource.CATALOG || activeSource == UnifiedSource.TELEGRAM || activeSource == UnifiedSource.PC) {
                        Text(
                            text = "Abrir fuente →",
                            color = HiFiColors.AccentNowPlaying,
                            fontFamily = KairoMonoFont,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable {
                                when (activeSource) {
                                    UnifiedSource.CATALOG -> onOpenNetworkSubTab(0)
                                    UnifiedSource.PC -> onOpenNetworkSubTab(1)
                                    UnifiedSource.TELEGRAM -> onOpenNetworkSubTab(2)
                                    else -> Unit
                                }
                            }
                        )
                    }
                }
            }

            if (filteredEntries.isEmpty()) {
                item(key = "u_empty") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .kairoMaterialSurface(RoundedCornerShape(KairoRadii.Card), HiFiColors.Surface, HiFiColors.AccentNowPlaying)
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = when (activeSource) {
                                UnifiedSource.CATALOG -> Icons.Rounded.Dns
                                UnifiedSource.PC -> Icons.Rounded.Devices
                                UnifiedSource.RADIO -> Icons.Rounded.Radio
                                else -> Icons.Rounded.LibraryMusic
                            },
                            contentDescription = null,
                            tint = HiFiColors.TextMuted,
                            modifier = Modifier.size(34.dp)
                        )
                        Text("No hay elementos en esta vista", color = HiFiColors.TextSecondary, fontSize = 12.5.sp)
                    }
                }
            } else {
                items(filteredEntries, key = { it.key }) { entry ->
                    UnifiedEntryRow(
                        entry = entry,
                        controller = controller,
                        onClick = {
                            when (entry) {
                                is UnifiedEntry.Local -> controller.playTrackFromList(entry.track, uiState.libraryTracks)
                                is UnifiedEntry.RemotePc -> controller.playRemoteTrackLocally(entry.item, uiState.remoteLibrary)
                                is UnifiedEntry.Catalog -> controller.playRemoteCatalogTrack(entry.track)
                                is UnifiedEntry.Telegram -> {
                                    val match = localIndex.findMatch(entry.item.audio.title, entry.item.audio.performer, entry.item.audio.fileName)
                                    if (match != null) {
                                        controller.playTrackFromList(match, uiState.libraryTracks)
                                        controller.showToast("Desde tu biblioteca: ${match.title}")
                                    } else {
                                        TelegramTdClient.downloadAudioFile(entry.item.audio, { controller.showToast(it) }) { file ->
                                            val cov = TelegramTdClient.ensureCoverFileForPlayback(context, entry.item.audio)
                                            controller.playLocalFileWithMetadata(
                                                file = file,
                                                title = entry.title,
                                                artist = entry.item.audio.performer.ifBlank { "@${entry.item.username}" },
                                                album = entry.item.chatTitle,
                                                coverFile = cov
                                            )
                                            controller.showToast("Reproduciendo ${entry.title}")
                                        }
                                    }
                                }
                                is UnifiedEntry.Radio -> controller.playRadioStation(entry.station)
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ExploreQuickMixCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .kairoMaterialSurface(
                shape = RoundedCornerShape(KairoRadii.Card),
                baseColor = HiFiColors.Surface,
                accentTint = accent,
                elevated = true,
                borderColor = accent.copy(alpha = 0.34f)
            )
            .background(Brush.horizontalGradient(listOf(accent.copy(alpha = 0.16f), Color.Transparent)))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(accent.copy(alpha = 0.20f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = accent, modifier = Modifier.size(18.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = HiFiColors.TextPrimary,
                fontFamily = KairoActiveFont,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                color = HiFiColors.TextSecondary,
                fontFamily = KairoMonoFont,
                fontSize = 9.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun UnifiedAlbumTile(
    album: UnifiedAlbumCardData,
    controller: PlayerController,
    onClick: () -> Unit
) {
    val remoteCover by produceState<android.graphics.Bitmap?>(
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
            .width(126.dp)
            .kairoMaterialSurface(RoundedCornerShape(KairoRadii.Card), HiFiColors.Surface, album.color)
            .clickable { onClick() }
            .padding(7.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(112.dp)
                .clip(RoundedCornerShape(KairoRadii.Artwork))
                .background(HiFiColors.SurfaceElevated),
            contentAlignment = Alignment.Center
        ) {
            when {
                album.localTrack != null -> TrackArtwork(
                    track = album.localTrack,
                    controller = controller,
                    size = 112.dp,
                    cornerRadius = KairoRadii.Artwork,
                    decodePx = 220,
                    showObi = false
                )
                remoteCover != null -> Image(
                    bitmap = remoteCover!!.asImageBitmap(),
                    contentDescription = album.title,
                    contentScale = ContentScale.Crop,
                    filterQuality = FilterQuality.High,
                    modifier = Modifier.fillMaxSize()
                )
                else -> Icon(Icons.Rounded.Album, null, tint = album.color, modifier = Modifier.size(36.dp))
            }
            Text(
                text = album.badge,
                color = HiFiColors.AccentOnFill,
                fontFamily = KairoMonoFont,
                fontSize = 7.5.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(album.color)
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            )
        }
        Text(album.title, color = HiFiColors.TextPrimary, fontFamily = KairoActiveFont, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(album.artist, color = HiFiColors.TextSecondary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun UnifiedEntryRow(
    entry: UnifiedEntry,
    controller: PlayerController,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(KairoRadii.Control))
            .clickable { onClick() }
            .padding(vertical = 6.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        when (entry) {
            is UnifiedEntry.Local -> TrackArtwork(
                track = entry.track,
                controller = controller,
                size = 44.dp,
                cornerRadius = KairoRadii.Artwork,
                decodePx = 128,
                showObi = false
            )
            is UnifiedEntry.Telegram -> {
                val cov by produceState<android.graphics.Bitmap?>(
                    initialValue = TelegramTdClient.getCachedCoverBitmap(entry.item.audio.fileId),
                    key1 = entry.item.audio.fileId,
                    key2 = entry.item.audio.coverThumbPath,
                    key3 = entry.item.audio.localPath
                ) {
                    if (value == null) {
                        value = TelegramTdClient.loadCoverBitmap(entry.item.audio, 180)
                    }
                }
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(KairoRadii.Artwork))
                        .background(entry.badgeColor.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = cov
                    if (bmp != null) {
                        Image(bitmap = bmp.asImageBitmap(), contentDescription = entry.title, contentScale = ContentScale.Crop, filterQuality = FilterQuality.High, modifier = Modifier.fillMaxSize())
                    } else {
                        Icon(Icons.Rounded.PlayArrow, null, tint = entry.badgeColor, modifier = Modifier.size(20.dp))
                    }
                }
            }
            is UnifiedEntry.Catalog -> {
                val covUrl = remoteTrackCoverUrl(entry.track)
                val cov by produceState<android.graphics.Bitmap?>(
                    initialValue = controller.getCachedRemoteCoverUrl(covUrl),
                    key1 = covUrl
                ) {
                    val c = controller.getCachedRemoteCoverUrl(covUrl)
                    value = c
                    if (c == null && !covUrl.isNullOrBlank()) value = controller.loadRemoteCoverUrl(covUrl)
                }
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(KairoRadii.Artwork))
                        .background(entry.badgeColor.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    if (cov != null) {
                        Image(bitmap = cov!!.asImageBitmap(), contentDescription = entry.title, contentScale = ContentScale.Crop, filterQuality = FilterQuality.High, modifier = Modifier.fillMaxSize())
                    } else {
                        Icon(Icons.Rounded.Dns, null, tint = entry.badgeColor, modifier = Modifier.size(20.dp))
                    }
                }
            }
            else -> Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(KairoRadii.Artwork))
                    .background(entry.badgeColor.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = when (entry.source) {
                        UnifiedSource.RADIO -> Icons.Rounded.Radio
                        UnifiedSource.PC -> Icons.Rounded.Devices
                        else -> Icons.Rounded.PlayArrow
                    },
                    contentDescription = null,
                    tint = entry.badgeColor,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.title,
                color = HiFiColors.TextPrimary,
                fontFamily = KairoUiFont,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = entry.subtitle.ifBlank { entry.source.label },
                color = HiFiColors.TextSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = entry.badgeLabel,
            color = if (entry.source == UnifiedSource.RADIO) Color.White else entry.badgeColor,
            fontFamily = KairoMonoFont,
            fontSize = 8.5.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .background(if (entry.source == UnifiedSource.RADIO) HiFiColors.AccentError else entry.badgeColor.copy(alpha = 0.16f))
                .border(0.75.dp, entry.badgeColor.copy(alpha = 0.45f), RoundedCornerShape(4.dp))
                .padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}
