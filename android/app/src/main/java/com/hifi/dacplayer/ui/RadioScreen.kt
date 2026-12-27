package com.hifi.dacplayer.ui

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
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
import com.hifi.dacplayer.ui.theme.KairoActiveFont
import com.hifi.dacplayer.ui.theme.KairoDesignStore
import com.hifi.dacplayer.ui.theme.KairoMonoFont
import com.hifi.dacplayer.ui.theme.KairoRadii
import com.hifi.dacplayer.ui.theme.rememberKairoWindowMetrics
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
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
    val heroStation = uiState.activeRadioStation?.takeIf { uiState.isLiveRadio } ?: uiState.radioStations.firstOrNull()

    val radioMetrics = rememberKairoWindowMetrics()
    val radioTopControls: @Composable () -> Unit = {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.TopCenter
        ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 880.dp)
                .padding(bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Country selector + Add custom URL
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box {
                    OutlinedButton(
                        onClick = { countryMenuExpanded = true },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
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
                Spacer(modifier = Modifier.weight(1f))
                FilledTonalIconButton(
                    onClick = { showAddDialog = true },
                    shape = CircleShape,
                    modifier = Modifier.size(38.dp)
                ) {
                    Icon(Icons.Rounded.Add, "Añadir URL", modifier = Modifier.size(19.dp))
                }
            }

            // Search input cápsula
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
                shape = CircleShape,
                modifier = Modifier.fillMaxWidth()
            )

            // Category chips cápsula
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RADIO_TAGS.forEach { (key, label) ->
                    val selected = uiState.radioTag == key
                    val selBg by animateColorAsState(
                        if (selected) {
                            if (key == "flac") HiFiColors.AccentBitPerfect else HiFiColors.AccentNowPlaying
                        } else HiFiColors.SurfaceElevated,
                        tween(180),
                        label = "radioChipBg"
                    )
                    FilterChip(
                        selected = selected,
                        onClick = { controller.loadRadioStations(tag = key, query = searchText) },
                        label = { Text(label, fontSize = 12.sp, maxLines = 1, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal) },
                        shape = CircleShape,
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = selBg,
                            selectedLabelColor = HiFiColors.AccentOnFill,
                            containerColor = HiFiColors.SurfaceElevated,
                            labelColor = HiFiColors.TextSecondary
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = HiFiColors.BorderSubtle
                        )
                    )
                }
            }

            // BIG Featured Radio Hero Card (logo 136dp + título grande 20sp + escala tuner)
            if (heroStation != null && searchText.isBlank()) {
                val isHeroLive = uiState.isLiveRadio && uiState.activeRadioStation?.url == heroStation.url
                val isHeroFav = heroStation.url in favUrls || heroStation.uuid in favIds
                RadioHeroCard(
                    station = heroStation,
                    isPlaying = isHeroLive && uiState.dsdStatus.isPlaying,
                    isLive = isHeroLive,
                    isFavorite = isHeroFav,
                    controller = controller,
                    onPlayPause = {
                        if (isHeroLive) controller.togglePlayPause()
                        else controller.playRadioStation(heroStation)
                    },
                    onToggleFav = { controller.toggleRadioFavorite(heroStation) }
                )
            }
        }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = if (radioMetrics.isNarrowPhone) 10.dp else 14.dp, vertical = 4.dp)
    ) {
        if (uiState.radioLoading && uiState.radioStations.isEmpty()) {
            Column(modifier = Modifier.fillMaxSize()) {
                radioTopControls()
                Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = HiFiColors.AccentNowPlaying, strokeWidth = 2.5.dp)
                }
            }
        } else if (uiState.radioStations.isEmpty()) {
            Column(modifier = Modifier.fillMaxSize()) {
                radioTopControls()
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
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 168.dp),
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 176.dp)
            ) {
                item(key = "radio_top_hero", span = { GridItemSpan(maxLineSpan) }) {
                    radioTopControls()
                }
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
            containerColor = HiFiColors.Surface,
            shape = RoundedCornerShape(KairoRadii.Dialog),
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
private fun RadioHeroCard(
    station: RadioStation,
    isPlaying: Boolean,
    isLive: Boolean,
    isFavorite: Boolean,
    controller: PlayerController,
    onPlayPause: () -> Unit,
    onToggleFav: () -> Unit
) {
    var favicon by remember(station.favicon) { mutableStateOf(controller.getCachedRadioFavicon(station.favicon)) }
    LaunchedEffect(station.favicon) {
        favicon = controller.getCachedRadioFavicon(station.favicon)
        if (favicon == null && station.favicon.isNotBlank()) {
            favicon = controller.loadRadioFavicon(station.favicon)
        }
    }
    val heroMetrics = rememberKairoWindowMetrics()
    val logoSize = when {
        heroMetrics.isNarrowPhone -> 78.dp
        heroMetrics.isTablet -> 112.dp
        else -> 96.dp
    }
    val ctrlBtnSize = if (heroMetrics.isNarrowPhone) 30.dp else 34.dp
    val ctrlIconSize = if (heroMetrics.isNarrowPhone) 16.dp else 18.dp
    val heroParallax = LocalKairoParallax.current
    val heroPScale = if (KairoDesignStore.config.npParallaxEnabled) KairoDesignStore.config.npParallaxStrength else 0f
    val heroShape = RoundedCornerShape(KairoRadii.Card)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .kairoMaterialSurface(
                shape = heroShape,
                baseColor = HiFiColors.Surface,
                accentTint = HiFiColors.AccentNowPlaying,
                elevated = true,
                borderColor = if (isLive) HiFiColors.AccentNowPlaying.copy(alpha = 0.72f) else HiFiColors.BorderSubtle
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(HiFiColors.AccentNowPlaying.copy(alpha = if (isLive) 0.18f else 0.08f), Color.Transparent)
                    )
                )
                .padding(if (heroMetrics.isNarrowPhone) 11.dp else 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(if (heroMetrics.isNarrowPhone) 10.dp else 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(logoSize)
                        .graphicsLayer {
                            if (heroPScale > 0f) {
                                val p = heroParallax.value
                                translationX = -p.x * 3.dp.toPx() * heroPScale
                                translationY = -p.y * 2.dp.toPx() * heroPScale
                            }
                        }
                        .clip(RoundedCornerShape(KairoRadii.Card))
                        .background(HiFiColors.SurfaceElevated)
                        .border(1.dp, if (isLive) HiFiColors.AccentNowPlaying.copy(alpha = 0.6f) else HiFiColors.BorderSubtle, RoundedCornerShape(KairoRadii.Card))
                        .clickable { onPlayPause() },
                    contentAlignment = Alignment.Center
                ) {
                    if (favicon != null) {
                        Image(
                            bitmap = favicon!!.asImageBitmap(),
                            contentDescription = station.name,
                            contentScale = ContentScale.Fit,
                            filterQuality = androidx.compose.ui.graphics.FilterQuality.High,
                            modifier = Modifier.fillMaxSize().padding(8.dp).clip(RoundedCornerShape(KairoRadii.Artwork))
                        )
                    } else {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(Icons.Rounded.Radio, null, tint = HiFiColors.AccentNowPlaying, modifier = Modifier.size(34.dp))
                            Text(
                                station.name.take(3).uppercase(),
                                color = HiFiColors.TextPrimary,
                                fontFamily = KairoMonoFont,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    if (isLive) {
                        Row(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(5.dp)
                                .clip(CircleShape)
                                .background(HiFiColors.AccentError)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Box(Modifier.size(4.dp).clip(CircleShape).background(Color.White))
                            Text("LIVE", color = Color.White, fontSize = 8.sp, fontWeight = FontWeight.Bold, fontFamily = KairoMonoFont)
                        }
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = station.name,
                        color = HiFiColors.TextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        lineHeight = 20.sp
                    )
                    val meta = buildString {
                        if (station.country.isNotBlank()) append(station.country)
                        if (station.codec.isNotBlank()) {
                            if (isNotEmpty()) append(" · ")
                            append(station.codec.uppercase())
                            if (station.bitrate > 0) append(" ${station.bitrate}k")
                        }
                    }.ifBlank { "Radio en vivo" }
                    Text(
                        text = if (isLive) "EN VIVO · $meta" else meta,
                        color = if (isLive) HiFiColors.AccentNowPlaying else if (station.codec.equals("FLAC", true)) HiFiColors.AccentBitPerfect else HiFiColors.TextSecondary,
                        fontFamily = KairoMonoFont,
                        fontSize = 10.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(if (heroMetrics.isNarrowPhone) 4.dp else 6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(ctrlBtnSize)
                                .clip(CircleShape)
                                .background(HiFiColors.SurfaceElevated)
                                .border(1.dp, HiFiColors.BorderSubtle, CircleShape)
                                .clickable { controller.skipPreviousRadioStation() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.SkipPrevious, "Anterior", tint = HiFiColors.TextPrimary, modifier = Modifier.size(ctrlIconSize))
                        }
                        Button(
                            onClick = onPlayPause,
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = HiFiColors.AccentNowPlaying,
                                contentColor = HiFiColors.AccentOnFill
                            ),
                            contentPadding = PaddingValues(
                                horizontal = if (heroMetrics.isNarrowPhone) 10.dp else 16.dp,
                                vertical = 6.dp
                            ),
                            modifier = Modifier.height(ctrlBtnSize)
                        ) {
                            Icon(if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(if (heroMetrics.isNarrowPhone) 3.dp else 4.dp))
                            Text(if (isPlaying) "Pausa" else "Escuchar", fontSize = if (heroMetrics.isNarrowPhone) 10.5.sp else 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                        Box(
                            modifier = Modifier
                                .size(ctrlBtnSize)
                                .clip(CircleShape)
                                .background(HiFiColors.SurfaceElevated)
                                .border(1.dp, HiFiColors.BorderSubtle, CircleShape)
                                .clickable { controller.skipNextRadioStation() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.SkipNext, "Siguiente", tint = HiFiColors.TextPrimary, modifier = Modifier.size(ctrlIconSize))
                        }
                        Box(
                            modifier = Modifier
                                .size(ctrlBtnSize)
                                .clip(CircleShape)
                                .background(HiFiColors.SurfaceElevated)
                                .border(1.dp, HiFiColors.BorderSubtle, CircleShape)
                                .clickable { onToggleFav() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                "Favorito",
                                tint = if (isFavorite) HiFiColors.AccentNowPlaying else HiFiColors.TextSecondary,
                                modifier = Modifier.size(if (heroMetrics.isNarrowPhone) 14.dp else 16.dp)
                            )
                        }
                    }
                }
            }

            // Compact analog tuner scale
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(25) { i ->
                    Box(
                        modifier = Modifier
                            .width(1.5.dp)
                            .height(if (i == 12) 12.dp else if (i % 4 == 0) 8.dp else 4.dp)
                            .background(if (i == 12) HiFiColors.AccentNowPlaying else HiFiColors.BorderStrong)
                    )
                }
            }
        }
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
        favicon = controller.getCachedRadioFavicon(station.favicon)
        if (favicon == null && station.favicon.isNotBlank()) {
            favicon = controller.loadRadioFavicon(station.favicon)
        }
    }

    val borderCol by animateColorAsState(
        if (isPlaying) HiFiColors.AccentNowPlaying else HiFiColors.BorderSubtle,
        tween(200),
        label = "radioBorder"
    )
    val tileShape = RoundedCornerShape(KairoRadii.Card)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .kairoMaterialSurface(
                shape = tileShape,
                baseColor = HiFiColors.Surface,
                accentTint = if (isPlaying) HiFiColors.AccentNowPlaying else stripeColor,
                borderColor = borderCol
            )
            .clickable { onPlay() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            if (isPlaying) HiFiColors.AccentNowPlaying.copy(alpha = 0.14f) else stripeColor.copy(alpha = 0.10f),
                            Color.Transparent
                        )
                    )
                )
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(KairoRadii.Artwork))
                        .background(HiFiColors.SurfaceElevated)
                        .border(1.dp, HiFiColors.BorderSubtle, RoundedCornerShape(KairoRadii.Artwork)),
                    contentAlignment = Alignment.Center
                ) {
                    if (favicon != null) {
                        Image(
                            bitmap = favicon!!.asImageBitmap(),
                            contentDescription = station.name,
                            contentScale = ContentScale.Fit,
                            filterQuality = androidx.compose.ui.graphics.FilterQuality.High,
                            modifier = Modifier.fillMaxSize().padding(4.dp).clip(RoundedCornerShape(6.dp))
                        )
                    } else {
                        Text(
                            station.name.take(2).uppercase(),
                            color = HiFiColors.TextPrimary,
                            fontFamily = KairoMonoFont,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(HiFiColors.Background.copy(alpha = 0.55f))
                        .clickable { onToggleFav() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = "Favorito",
                        tint = if (isFavorite) HiFiColors.AccentNowPlaying else HiFiColors.TextSecondary,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }

            Text(
                station.name,
                color = HiFiColors.TextPrimary,
                fontFamily = KairoActiveFont,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 16.sp,
                modifier = Modifier.heightIn(min = 32.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val meta = buildString {
                    if (station.codec.isNotBlank()) append(station.codec.uppercase())
                    if (station.bitrate > 0) append(" ${station.bitrate}k")
                }.ifBlank { station.country.ifBlank { "Radio" } }
                val badgeBg = when {
                    isPlaying -> HiFiColors.AccentError
                    station.codec.equals("FLAC", true) -> HiFiColors.AccentBitPerfect
                    else -> HiFiColors.SurfaceElevated
                }
                val badgeFg = when {
                    isPlaying -> Color.White
                    station.codec.equals("FLAC", true) -> HiFiColors.AccentOnFill
                    else -> HiFiColors.TextSecondary
                }
                Text(
                    text = if (isPlaying) "● LIVE" else meta,
                    color = badgeFg,
                    fontFamily = KairoMonoFont,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(badgeBg)
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                )
                if (station.country.isNotBlank()) {
                    Text(
                        station.country.take(10),
                        color = HiFiColors.TextMuted,
                        fontSize = 9.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
