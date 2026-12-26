package com.hifi.dacplayer.ui

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hifi.dacplayer.radio.RadioStation
import com.hifi.dacplayer.ui.theme.HiFiColors
import kotlin.math.abs

private val RADIO_COUNTRIES = listOf(
    "Mexico" to "México",
    "United States" to "Estados Unidos",
    "Spain" to "España",
    "Argentina" to "Argentina",
    "Colombia" to "Colombia",
    "United Kingdom" to "Reino Unido",
    "Japan" to "Japón",
    "Germany" to "Alemania",
    "France" to "Francia",
    "Brazil" to "Brasil",
    "ALL" to "Todo el mundo"
)

private val RADIO_TAGS = listOf(
    "favorites" to "Tus estaciones",
    "all" to "Todo",
    "flac" to "FLAC / Hi-Res",
    "pop" to "Pop",
    "rock" to "Rock",
    "80s" to "80s",
    "90s" to "90s",
    "jazz" to "Jazz",
    "classical" to "Clásica",
    "electronic" to "Electrónica",
    "ambient" to "Lo-Fi / Chill",
    "mexican" to "Regional",
    "cumbia" to "Cumbia",
    "salsa" to "Salsa",
    "news" to "Noticias"
)

private val FALLBACK_ACCENT_STRIPES = listOf(
    Color(0xFF8B6B9B),
    Color(0xFF4D8099),
    Color(0xFFA25B5E),
    Color(0xFF4E8C6F),
    Color(0xFFB58A4A),
    Color(0xFF6B77A8)
)

@Composable
fun RadioScreen(
    uiState: PlayerUiState,
    controller: PlayerController,
    modifier: Modifier = Modifier
) {
    var searchText by remember { mutableStateOf(uiState.radioQuery) }
    var countryMenuExpanded by remember { mutableStateOf(false) }
    var showAddDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (uiState.radioStations.isEmpty() && !uiState.radioLoading) {
            controller.loadRadioStations()
        }
    }

    val favUrls = remember(uiState.radioFavorites) { uiState.radioFavorites.map { it.url }.toSet() }
    val favIds = remember(uiState.radioFavorites) { uiState.radioFavorites.map { it.uuid }.toSet() }
    val activeCountryLabel = RADIO_COUNTRIES.firstOrNull { it.first == uiState.radioCountry }?.second ?: uiState.radioCountry

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header + Country selector + Add custom URL
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                "Radio",
                color = HiFiColors.TextPrimary,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            Box {
                OutlinedButton(
                    onClick = { countryMenuExpanded = true },
                    shape = RoundedCornerShape(4.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    border = BorderStroke(1.dp, HiFiColors.BorderStrong)
                ) {
                    Text(activeCountryLabel, color = HiFiColors.TextPrimary, fontSize = 12.sp, maxLines = 1)
                    Icon(Icons.Rounded.ArrowDropDown, null, tint = HiFiColors.TextSecondary, modifier = Modifier.size(18.dp))
                }
                DropdownMenu(
                    expanded = countryMenuExpanded,
                    onDismissRequest = { countryMenuExpanded = false }
                ) {
                    RADIO_COUNTRIES.forEach { (key, label) ->
                        DropdownMenuItem(
                            text = { Text(label) },
                            onClick = {
                                countryMenuExpanded = false
                                controller.loadRadioStations(country = key, tag = if (uiState.radioTag == "favorites") "all" else uiState.radioTag, query = searchText)
                            }
                        )
                    }
                }
            }
            FilledTonalIconButton(
                onClick = { showAddDialog = true },
                modifier = Modifier.size(36.dp)
            ) {
                Icon(Icons.Rounded.Add, "Añadir URL", modifier = Modifier.size(18.dp))
            }
        }

        // Search input
        OutlinedTextField(
            value = searchText,
            onValueChange = {
                searchText = it
                controller.loadRadioStations(query = it)
            },
            placeholder = { Text("Buscar estaciones...", fontSize = 13.sp) },
            leadingIcon = { Icon(Icons.Rounded.Search, null, modifier = Modifier.size(18.dp)) },
            trailingIcon = {
                if (searchText.isNotEmpty()) {
                    IconButton(onClick = {
                        searchText = ""
                        controller.loadRadioStations(query = "")
                    }) {
                        Icon(Icons.Rounded.Close, "Limpiar", modifier = Modifier.size(16.dp))
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(4.dp),
            modifier = Modifier.fillMaxWidth()
        )

        // Category chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            RADIO_TAGS.forEach { (key, label) ->
                val selected = uiState.radioTag == key
                FilterChip(
                    selected = selected,
                    onClick = { controller.loadRadioStations(tag = key, query = searchText) },
                    label = { Text(label, fontSize = 11.5.sp, maxLines = 1) },
                    shape = RoundedCornerShape(4.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = if (key == "flac") HiFiColors.AccentBitPerfect else HiFiColors.AccentNowPlaying,
                        selectedLabelColor = HiFiColors.AccentOnFill
                    )
                )
            }
        }

        if (uiState.radioLoading && uiState.radioStations.isEmpty()) {
            Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = HiFiColors.AccentNowPlaying, strokeWidth = 2.5.dp)
            }
        } else if (uiState.radioStations.isEmpty()) {
            Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Radio, null, tint = HiFiColors.TextMuted, modifier = Modifier.size(40.dp))
                    Text(
                        if (uiState.radioTag == "favorites") "Aún no tienes estaciones favoritas" else "No se encontraron estaciones",
                        color = HiFiColors.TextSecondary,
                        fontSize = 13.sp
                    )
                    if (uiState.radioTag != "favorites") {
                        OutlinedButton(onClick = { controller.loadRadioStations() }) {
                            Text("Reintentar", fontSize = 12.sp)
                        }
                    }
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.fillMaxWidth().weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 164.dp)
            ) {
                items(uiState.radioStations, key = { "${it.uuid}_${it.url}" }) { station ->
                    val isFav = station.url in favUrls || station.uuid in favIds
                    val isLive = uiState.isLiveRadio && uiState.activeRadioStation?.url == station.url
                    RadioStationTile(
                        station = station,
                        isFavorite = isFav,
                        isPlaying = isLive,
                        controller = controller,
                        onPlay = { controller.playRadioStation(station) },
                        onToggleFav = { controller.toggleRadioFavorite(station) }
                    )
                }
            }
        }
    }

    if (showAddDialog) {
        var nameInput by remember { mutableStateOf("") }
        var urlInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            containerColor = Color(0xFF16161F),
            title = { Text("Añadir radio por URL", color = HiFiColors.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        label = { Text("Nombre") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it },
                        label = { Text("URL del stream (http/https/.m3u/.pls)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        controller.addCustomRadioStation(nameInput, urlInput)
                        showAddDialog = false
                    }
                ) { Text("Guardar") }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text("Cancelar") }
            }
        )
    }
}

@Composable
private fun RadioStationTile(
    station: RadioStation,
    isFavorite: Boolean,
    isPlaying: Boolean,
    controller: PlayerController,
    onPlay: () -> Unit,
    onToggleFav: () -> Unit
) {
    val stripeColor = remember(station.name) { FALLBACK_ACCENT_STRIPES[abs(station.name.hashCode()) % FALLBACK_ACCENT_STRIPES.size] }
    var favicon by remember(station.favicon) { mutableStateOf(controller.getCachedRadioFavicon(station.favicon)) }
    LaunchedEffect(station.favicon) {
        if (favicon == null && station.favicon.isNotBlank()) {
            favicon = controller.loadRadioFavicon(station.favicon)
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.92f)
            .clip(RoundedCornerShape(4.dp))
            .clickable { onPlay() },
        shape = RoundedCornerShape(4.dp),
        color = HiFiColors.SurfaceElevated,
        border = BorderStroke(
            width = if (isPlaying) 1.5.dp else 1.dp,
            color = if (isPlaying) HiFiColors.AccentNowPlaying else HiFiColors.BorderSubtle
        )
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Neo-Hardware 3dp left vertical identification stripe
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxHeight()
                    .width(3.dp)
                    .background(if (isPlaying) HiFiColors.AccentNowPlaying else stripeColor)
            )
            if (favicon != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = 32.dp, start = 12.dp, end = 10.dp, top = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        bitmap = favicon!!.asImageBitmap(),
                        contentDescription = station.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(2.dp))
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 10.dp, end = 8.dp, top = 14.dp, bottom = 30.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        station.name,
                        color = HiFiColors.TextPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        lineHeight = 14.sp
                    )
                }
            }

            // Live dot / codec pill top-left
            if (isPlaying) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 7.dp, top = 6.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(HiFiColors.AccentError)
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Box(modifier = Modifier.size(5.dp).clip(CircleShape).background(HiFiColors.TextPrimary))
                    Text("LIVE", color = HiFiColors.TextPrimary, fontSize = 10.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                }
            } else if (station.codec.equals("FLAC", ignoreCase = true)) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 7.dp, top = 6.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(HiFiColors.AccentBitPerfect)
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Text("FLAC", color = HiFiColors.AccentOnFill, fontSize = 10.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                }
            }

            // Favorite heart top-right
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(26.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(HiFiColors.Background.copy(alpha = 0.7f))
                    .clickable { onToggleFav() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = "Favorito",
                    tint = if (isFavorite) HiFiColors.AccentNowPlaying else HiFiColors.TextSecondary,
                    modifier = Modifier.size(14.dp)
                )
            }

            // Bottom matte label strip
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(HiFiColors.Surface)
                    .padding(start = 8.dp, end = 6.dp, top = 4.dp, bottom = 5.dp)
            ) {
                Text(
                    station.name,
                    color = HiFiColors.TextPrimary,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val meta = buildString {
                    if (station.codec.isNotBlank()) append(station.codec.uppercase())
                    if (station.bitrate > 0) append(" ${station.bitrate}k")
                }.ifBlank { station.country }
                if (meta.isNotBlank()) {
                    Text(
                        meta,
                        color = HiFiColors.TextSecondary,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
