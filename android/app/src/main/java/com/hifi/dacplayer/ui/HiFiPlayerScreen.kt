package com.hifi.dacplayer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderSpecial
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import com.hifi.dacplayer.library.RepeatMode
import com.hifi.dacplayer.library.ShuffleMode
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.rememberModalBottomSheetState
import com.hifi.dacplayer.ui.components.CustomizableSection
import com.hifi.dacplayer.ui.components.MiniPlayerCustomizerMenu
import com.hifi.dacplayer.ui.components.MiniPlayerTechChipsRow
import com.hifi.dacplayer.ui.theme.KairoHapticTokens
import com.hifi.dacplayer.ui.theme.KairoIconView
import com.hifi.dacplayer.ui.theme.KairoIcons
import com.hifi.dacplayer.ui.theme.KairoMonoFont
import com.hifi.dacplayer.ui.theme.KairoMotionTokens
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hifi.dacplayer.library.AudioQualityBadge
import com.hifi.dacplayer.library.LibraryTrack
import com.hifi.dacplayer.nativeaudio.Uac2Capabilities
import com.hifi.dacplayer.ui.theme.HiFiColors
import androidx.compose.runtime.CompositionLocalProvider
import com.hifi.dacplayer.ui.theme.KairoActiveFont
import com.hifi.dacplayer.ui.theme.KairoDesignStore
import com.hifi.dacplayer.ui.theme.KairoRadii
import com.hifi.dacplayer.ui.theme.KairoUiFont
import com.hifi.dacplayer.ui.theme.rememberKairoWindowMetrics
import com.hifi.dacplayer.usb.DacConnectionState
import com.hifi.dacplayer.util.DiagnosticLog
import kotlinx.coroutines.delay

private enum class LibraryTab(private val titleKey: String, private val shortKey: String, val icon: ImageVector) {
    SONGS("tab_library", "tab_songs", Icons.Rounded.MusicNote),
    BROWSE("tab_browse", "tab_browse", Icons.Rounded.LibraryMusic),
    RADIO("tab_radio", "tab_radio", Icons.Rounded.Radio),
    NETWORK("tab_network", "tab_network", Icons.Rounded.Devices),
    AUDIO("tab_audio", "tab_audio", Icons.Rounded.Tune);

    val title: String get() = AppI18n.tr(titleKey)
    val shortLabel: String get() = AppI18n.tr(shortKey)
}

private enum class BrowseCategory(private val labelKey: String) {
    ALBUMS("cat_albums"),
    GENRES("cat_genres"),
    COMPOSERS("cat_composers"),
    QUALITY("cat_quality"),
    PLAYLISTS("cat_playlists"),
    FAVORITES("cat_favorites"),
    TOP_PLAYED("cat_top");

    val label: String get() = AppI18n.tr(labelKey)
}

private sealed interface CollectionView {
    val title: String
    data class Album(val name: String) : CollectionView { override val title: String = name }
    data class Genre(val name: String) : CollectionView { override val title: String = name }
    data class Composer(val name: String) : CollectionView { override val title: String = name }
    data class Quality(val badge: AudioQualityBadge, override val title: String) : CollectionView
    data class Playlist(val playlistId: String, override val title: String) : CollectionView
    data object Favorites : CollectionView { override val title: String get() = AppI18n.tr("cat_favorites") }
    data object MostPlayed : CollectionView { override val title: String get() = AppI18n.tr("cat_top") }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HiFiPlayerScreen(
    controller: PlayerController,
    onPickSingleFile: () -> Unit,
    onPickMusicFolder: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by controller.uiState.collectAsStateWithLifecycle()
    val appCtx = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) { AppI18n.init(appCtx) }
    var activeTab by remember { mutableStateOf(LibraryTab.SONGS) }
    var browseSubTab by remember { mutableStateOf(0) }
    var networkSubTab by remember { mutableStateOf(0) }
    var audioSubTab by remember { mutableStateOf(0) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showSignalInspector by remember { mutableStateOf(false) }
    var showAbxDialog by remember { mutableStateOf(false) }
    var showArchiveDialog by remember { mutableStateOf(false) }
    var bookletTrack by remember { mutableStateOf<LibraryTrack?>(null) }
    var browseCategory by remember { mutableStateOf(BrowseCategory.ALBUMS) }
    var isNowPlayingExpanded by remember { mutableStateOf(false) }
    var isGridMode by remember { mutableStateOf(false) }
    var searchVisible by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var isHeaderCollapsed by remember { mutableStateOf(false) }
    val headerScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y < -12f) isHeaderCollapsed = true
                else if (available.y > 12f) isHeaderCollapsed = false
                return Offset.Zero
            }
        }
    }
    var showConnectDialog by remember { mutableStateOf(false) }
    var selectedCollection by remember { mutableStateOf<CollectionView?>(null) }
    LaunchedEffect(activeTab, selectedCollection) {
        isHeaderCollapsed = false
    }
    var playlistTargetTrack by remember { mutableStateOf<LibraryTrack?>(null) }
    var hasCrashLog by remember { mutableStateOf(DiagnosticLog.hasSavedCrashLog()) }
    val parallaxState = rememberDeviceParallax(enabled = KairoDesignStore.config.npParallaxEnabled)
    val backdropState = rememberKairoBackdropState()

    // Extraer luminancia (siempre, para blindar cristal) y acento dinámico OKLCH (si está activo)
    LaunchedEffect(
        uiState.currentTrack?.id,
        uiState.isControllingRemote,
        uiState.remoteArtwork,
        uiState.dynamicAccentEnabled,
        uiState.isLiveRadio,
        uiState.activeRadioStation?.favicon
    ) {
        val bmp = when {
            uiState.isControllingRemote && uiState.remoteArtwork != null -> uiState.remoteArtwork
            uiState.isLiveRadio -> {
                val url = uiState.activeRadioStation?.favicon.orEmpty()
                if (url.isNotBlank()) controller.getCachedRadioFavicon(url) ?: controller.loadRadioFavicon(url)
                else null
            }
            else -> uiState.currentTrack?.let { controller.loadArtwork(it, 64) }
        }
        HiFiColors.updateDynamicAccentFromBitmap(bmp)
    }

    // Registro local de escucha Hi-Fi (1s tick)
    LaunchedEffect(uiState.isAnythingPlaying) {
        while (uiState.isAnythingPlaying) {
            delay(1000L)
            controller.recordListeningTick()
        }
    }

    // Botón / Gesto Atrás estilo Android & Apple Music
    BackHandler(
        enabled = isNowPlayingExpanded || searchVisible || selectedCollection != null || activeTab != LibraryTab.SONGS
    ) {
        when {
            isNowPlayingExpanded -> isNowPlayingExpanded = false
            searchVisible -> {
                searchVisible = false
                searchQuery = ""
            }
            selectedCollection != null -> selectedCollection = null
            activeTab != LibraryTab.SONGS -> activeTab = LibraryTab.SONGS
        }
    }

    val filteredTracks = remember(
        uiState.libraryTracks,
        searchQuery,
        selectedCollection,
        uiState.playlists,
        uiState.favoriteTrackIds,
        uiState.playStats
    ) {
        val base = when (val col = selectedCollection) {
            null -> uiState.libraryTracks
            is CollectionView.Album -> uiState.libraryTracks.filter {
                it.album.ifBlank { it.folderName } == col.name
            }
            is CollectionView.Genre -> uiState.libraryTracks.filter {
                KairoStudio.normalizeGenre(it.genre) == col.name
            }
            is CollectionView.Composer -> uiState.libraryTracks.filter {
                it.composer.ifBlank { "Sin compositor" } == col.name
            }
            is CollectionView.Quality -> uiState.libraryTracks.filter { it.badge == col.badge }
            is CollectionView.Playlist -> {
                val ids = uiState.playlists.firstOrNull { it.id == col.playlistId }?.trackIds.orEmpty()
                val byId = uiState.libraryTracks.associateBy { it.id }
                ids.mapNotNull { byId[it] }
            }
            CollectionView.Favorites -> uiState.libraryTracks.filter { it.id in uiState.favoriteTrackIds }
            CollectionView.MostPlayed -> uiState.libraryTracks
                .filter { (uiState.playStats[it.id]?.playCount ?: 0) > 0 }
                .sortedByDescending { uiState.playStats[it.id]?.playCount ?: 0 }
        }
        if (searchQuery.isBlank()) base
        else base.filter { trk ->
            trk.title.contains(searchQuery, ignoreCase = true) ||
                trk.artist.contains(searchQuery, ignoreCase = true) ||
                trk.album.contains(searchQuery, ignoreCase = true) ||
                trk.genre.contains(searchQuery, ignoreCase = true) ||
                trk.composer.contains(searchQuery, ignoreCase = true)
        }
    }

    if (uiState.showOnboarding) {
        OnboardingTutorialDialog(
            onFinish = { controller.completeOnboarding() }
        )
    }

    if (showConnectDialog) {
        HiFiConnectDialog(
            uiState = uiState,
            controller = controller,
            onDismiss = { showConnectDialog = false }
        )
    }

    if (showSignalInspector) {
        SignalPathInspectorDialog(
            uiState = uiState,
            onDismiss = { showSignalInspector = false },
            onOpenDac = { activeTab = LibraryTab.AUDIO; audioSubTab = 0 },
            onOpenAbx = { showAbxDialog = true }
        )
    }

    if (showAbxDialog) {
        AbxBlindTestDialog(uiState = uiState, controller = controller, onDismiss = { showAbxDialog = false })
    }

    if (showArchiveDialog) {
        ListeningArchiveDialog(controller = controller, onDismiss = { showArchiveDialog = false })
    }

    if (bookletTrack != null) {
        GatefoldBookletDialog(track = bookletTrack, onDismiss = { bookletTrack = null })
    }

    if (playlistTargetTrack != null) {
        AddToPlaylistDialog(
            track = playlistTargetTrack!!,
            playlists = uiState.playlists,
            onDismiss = { playlistTargetTrack = null },
            onSelectPlaylist = { plId ->
                controller.addTrackToPlaylist(plId, playlistTargetTrack!!.id)
                playlistTargetTrack = null
            },
            onCreatePlaylist = { name ->
                controller.createPlaylist(name, initialTrackId = playlistTargetTrack!!.id)
                playlistTargetTrack = null
            }
        )
    }

    CompositionLocalProvider(
        LocalKairoParallax provides parallaxState,
        LocalKairoBackdrop provides backdropState
    ) {
    Surface(
        modifier = modifier.fillMaxSize(),
        color = HiFiColors.Background
    ) {
        val windowMetrics = rememberKairoWindowMetrics()
        val isTablet = windowMetrics.isTablet
        val activeDesign = KairoDesignStore.config
        Box(modifier = Modifier.fillMaxSize()) {
            if (activeDesign.isLiveGlassBlurActive) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    HiFiColors.AccentNowPlaying.copy(alpha = 0.14f),
                                    Color.Transparent
                                ),
                                center = Offset(220f, 180f),
                                radius = 920f
                            )
                        )
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    HiFiColors.AccentPcm.copy(alpha = 0.08f),
                                    Color.Transparent
                                ),
                                center = Offset(860f, 1520f),
                                radius = 960f
                            )
                        )
                )
            }
            Row(modifier = Modifier.fillMaxSize()) {
                if (isTablet) {
                    TabletSideNavRail(
                        activeTab = activeTab,
                        isDacConnected = uiState.isDacConnected,
                        isEqEnabled = uiState.eqState.enabled,
                        expanded = windowMetrics.isExpandedTablet,
                        compactHeight = windowMetrics.isCompactHeight,
                        onSelectTab = { tab ->
                            selectedCollection = null
                            activeTab = tab
                        }
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                val design = KairoDesignStore.config
                val statusTopDp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
                val hasSubTabs = !uiState.isBrowsingRemoteLibraryFullScreen &&
                    (activeTab == LibraryTab.BROWSE || activeTab == LibraryTab.NETWORK || activeTab == LibraryTab.AUDIO)
                val topContentInset = statusTopDp + 48.dp +
                    (if (searchVisible) 64.dp else 0.dp) +
                    (if (hasCrashLog) 48.dp else 0.dp) +
                    (if (uiState.lastError != null) 44.dp else 0.dp) +
                    (if (hasSubTabs) 46.dp else 0.dp)

                // 1. Contenido principal a pantalla completa que pasa debajo del header con blur real
                CompositionLocalProvider(LocalKairoTopBarInset provides topContentInset) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .kairoBackdropSource(
                            state = backdropState,
                            active = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S &&
                                design.isLiveGlassBlurActive
                        )
                        .nestedScroll(headerScrollConnection)
                ) {
                    if (uiState.isBrowsingRemoteLibraryFullScreen) {
                        RemoteLibraryScreen(
                            uiState = uiState,
                            controller = controller
                        )
                    } else {
                    AnimatedContent(
                        targetState = activeTab,
                        transitionSpec = {
                            val dir = if (targetState.ordinal >= initialState.ordinal) 1 else -1
                            (fadeIn(tween(210)) + slideInHorizontally(tween(220)) { dir * it / 16 }) togetherWith
                                (fadeOut(tween(140)) + slideOutHorizontally(tween(180)) { -dir * it / 20 })
                        },
                        label = "tabTransition"
                    ) { tab ->
                        when (tab) {
                            LibraryTab.RADIO -> {
                                RadioScreen(
                                    uiState = uiState,
                                    controller = controller
                                )
                            }
                            LibraryTab.SONGS -> {
                                val playlistId = (selectedCollection as? CollectionView.Playlist)?.playlistId
                                SongsTabContent(
                                    uiState = uiState,
                                    tracks = filteredTracks,
                                    isGridMode = isGridMode,
                                    onToggleGrid = { isGridMode = !isGridMode },
                                    onAddFolder = onPickMusicFolder,
                                    onPickSingleFile = onPickSingleFile,
                                    onOpenDacTab = {
                                        activeTab = LibraryTab.AUDIO
                                        audioSubTab = 0
                                    },
                                    onRequestAddToPlaylist = { playlistTargetTrack = it },
                                    activePlaylistId = playlistId,
                                    controller = controller
                                )
                            }
                            LibraryTab.BROWSE -> {
                                AnimatedContent(
                                    targetState = browseSubTab.coerceIn(0, 2),
                                    transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                                    label = "browseSubTransition"
                                ) { sub ->
                                    when (sub) {
                                        0 -> UnifiedMusicScreen(
                                            uiState = uiState,
                                            controller = controller,
                                            onOpenLocalAlbum = { albName ->
                                                selectedCollection = CollectionView.Album(albName)
                                                activeTab = LibraryTab.SONGS
                                            },
                                            onOpenNetworkSubTab = { netSub ->
                                                selectedCollection = null
                                                activeTab = LibraryTab.NETWORK
                                                networkSubTab = netSub
                                            }
                                        )
                                        1 -> BrowseTabContent(
                                            uiState = uiState,
                                            category = browseCategory,
                                            onSelectCategory = { browseCategory = it },
                                            controller = controller,
                                            onOpenCollection = { col ->
                                                selectedCollection = col
                                                activeTab = LibraryTab.SONGS
                                            },
                                            onRequestAddToPlaylist = { playlistTargetTrack = it },
                                            onAddFolder = onPickMusicFolder
                                        )
                                        else -> FoldersTabContent(
                                            uiState = uiState,
                                            controller = controller,
                                            onAddFolder = onPickMusicFolder,
                                            onRemoveFolder = { controller.removeMusicFolder(it) },
                                            onRescan = { controller.rescanLibrary() }
                                        )
                                    }
                                }
                            }
                            LibraryTab.NETWORK -> {
                                AnimatedContent(
                                    targetState = networkSubTab.coerceIn(0, 2),
                                    transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                                    label = "networkSubTransition"
                                ) { sub ->
                                    when (sub) {
                                        0 -> RepositoriesScreen(
                                            uiState = uiState,
                                            controller = controller,
                                            onPickMusicFolder = onPickMusicFolder
                                        )
                                        1 -> NetworkConnectTabContent(
                                            uiState = uiState,
                                            controller = controller,
                                            onOpenConnectDialog = { showConnectDialog = true }
                                        )
                                        else -> com.hifi.dacplayer.telegram.mtproto.TelegramClientScreen(
                                            controller = controller
                                        )
                                    }
                                }
                            }
                            LibraryTab.AUDIO -> {
                                AnimatedContent(
                                    targetState = audioSubTab.coerceIn(0, 2),
                                    transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                                    label = "audioSubTransition"
                                ) { sub ->
                                    when (sub) {
                                        0 -> DacHardwareTabContent(
                                            uiState = uiState,
                                            controller = controller
                                        )
                                        1 -> EqualizerScreen(
                                            uiState = uiState,
                                            controller = controller,
                                            modifier = Modifier.padding(bottom = 164.dp)
                                        )
                                        else -> DesignCustomizationScreen(
                                            uiState = uiState,
                                            controller = controller
                                        )
                                    }
                                }
                            }
                        }
                    }
                    }
                }
                }

                // 2. Header superior flotante con blur real GPU y desvanecimiento suave en todas las pestañas
                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .kairoTopHeaderBlur(featherBottomDp = 14.dp)
                        .statusBarsPadding()
                        .padding(bottom = 8.dp)
                ) {
                    TopLibraryBar(
                        title = selectedCollection?.title ?: activeTab.title,
                        isSubFilter = selectedCollection != null,
                        collapsed = isHeaderCollapsed && !searchVisible && design.hideChromeOnScroll,
                        uiState = uiState,
                        hasUpdateAvailable = uiState.updateState.hasUpdate,
                        onOpenAudioDac = { showSignalInspector = true },
                        onOpenSettings = { showSettingsSheet = true },
                        onClearSubFilter = { selectedCollection = null },
                        onToggleSearch = {
                            searchVisible = !searchVisible
                            if (!searchVisible) searchQuery = ""
                        }
                    )

                    AnimatedVisibility(
                        visible = searchVisible,
                        enter = fadeIn(tween(180)) + expandVertically(spring(stiffness = Spring.StiffnessMediumLow)),
                        exit = fadeOut(tween(130)) + shrinkVertically(tween(150))
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text(AppI18n.tr("search_placeholder"), color = HiFiColors.TextMuted, fontSize = 14.sp) },
                            singleLine = true,
                            shape = CircleShape,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = HiFiColors.AccentNowPlaying,
                                unfocusedBorderColor = HiFiColors.BorderSubtle,
                                focusedContainerColor = HiFiColors.SurfaceElevated,
                                unfocusedContainerColor = HiFiColors.SurfaceElevated,
                                focusedTextColor = HiFiColors.TextPrimary,
                                unfocusedTextColor = HiFiColors.TextPrimary
                            ),
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Outlined.Close, contentDescription = "Clear", tint = HiFiColors.TextSecondary)
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                        )
                    }

                    if (hasCrashLog) {
                        CrashLogBanner(
                            onCleared = { hasCrashLog = false }
                        )
                    }

                    if (uiState.lastError != null) {
                        ErrorStrip(
                            message = uiState.lastError!!,
                            onDismiss = { controller.dismissError() }
                        )
                    }

                    val hideSub = isHeaderCollapsed && design.hideChromeOnScroll
                    if (hasSubTabs) {
                        AnimatedVisibility(
                            visible = !hideSub,
                            enter = fadeIn(tween(180)) + expandVertically(tween(180)),
                            exit = fadeOut(tween(120)) + shrinkVertically(tween(150))
                        ) {
                            when (activeTab) {
                                LibraryTab.BROWSE -> KairoSubTabBar(
                                    tabs = listOf(AppI18n.tr("subtab_home"), AppI18n.tr("subtab_explore"), AppI18n.tr("subtab_folders")),
                                    icons = listOf(Icons.Rounded.Home, Icons.Rounded.Explore, Icons.Rounded.Folder),
                                    selectedIndex = browseSubTab.coerceIn(0, 2),
                                    onSelect = { browseSubTab = it }
                                )
                                LibraryTab.NETWORK -> KairoSubTabBar(
                                    tabs = listOf(AppI18n.tr("subtab_repos"), AppI18n.tr("subtab_connect"), "Telegram"),
                                    icons = listOf(Icons.Rounded.Cloud, Icons.Rounded.Devices, Icons.AutoMirrored.Rounded.Send),
                                    selectedIndex = networkSubTab.coerceIn(0, 2),
                                    onSelect = { networkSubTab = it }
                                )
                                LibraryTab.AUDIO -> KairoSubTabBar(
                                    tabs = listOf(AppI18n.tr("subtab_dac"), AppI18n.tr("subtab_eq"), AppI18n.tr("subtab_design")),
                                    icons = listOf(Icons.Rounded.Headphones, Icons.Rounded.Tune, Icons.Rounded.Palette),
                                    selectedIndex = audioSubTab.coerceIn(0, 2),
                                    onSelect = { audioSubTab = it }
                                )
                                else -> Unit
                            }
                        }
                    }
                }

            // 3. Dock inferior Edge-to-Edge: Toast discreto + Cápsula Mini-Player flotante + Tab Bar
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            0.00f to Color.Transparent,
                            0.20f to HiFiColors.Background.copy(alpha = 0.28f),
                            0.52f to HiFiColors.Background.copy(alpha = 0.72f),
                            0.82f to HiFiColors.Background.copy(alpha = 0.94f),
                            1.00f to HiFiColors.Background
                        )
                    )
                    .padding(top = 12.dp)
            ) {
                AnimatedVisibility(
                    visible = uiState.toastMessage != null,
                    enter = fadeIn(tween(180)) + slideInVertically { it / 2 },
                    exit = fadeOut(tween(180)) + slideOutVertically { it / 2 },
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color(0xEB1D1D24),
                        border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.2f)),
                        shadowElevation = 8.dp,
                        modifier = Modifier.padding(bottom = 6.dp, start = 20.dp, end = 20.dp)
                    ) {
                        Text(
                            text = uiState.toastMessage.orEmpty(),
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (isTablet) Modifier.navigationBarsPadding().padding(bottom = 8.dp) else Modifier),
                    contentAlignment = Alignment.Center
                ) {
                    Box(modifier = Modifier.widthIn(max = if (isTablet) 680.dp else 10000.dp).fillMaxWidth()) {
                        KairoFloatingMiniPlayer(
                            uiState = uiState,
                            controller = controller,
                            parallaxState = parallaxState,
                            onExpand = { isNowPlayingExpanded = true },
                            onOpenQueue = { showQueueSheet = true }
                        )
                    }
                }

                if (!isTablet) {
                    KairoBottomNavBar(
                        activeTab = activeTab,
                        isDacConnected = uiState.isDacConnected,
                        isEqEnabled = uiState.eqState.enabled,
                        onSelectTab = { tab ->
                            selectedCollection = null
                            activeTab = tab
                        }
                    )
                }
            }
            }
            }

            if (showQueueSheet) {
                val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                ModalBottomSheet(
                    onDismissRequest = { showQueueSheet = false },
                    sheetState = sheetState,
                    containerColor = HiFiColors.Surface,
                    shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
                ) {
                    Box(modifier = Modifier.fillMaxWidth().fillMaxHeight(0.76f)) {
                        QueueTabContent(uiState = uiState, controller = controller)
                    }
                }
            }

            if (showSettingsSheet) {
                val settingsState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                ModalBottomSheet(
                    onDismissRequest = { showSettingsSheet = false },
                    sheetState = settingsState,
                    containerColor = HiFiColors.Background,
                    shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
                ) {
                    KairoSettingsSheet(
                        uiState = uiState,
                        controller = controller,
                        onDismiss = { showSettingsSheet = false }
                    )
                }
            }

            // 4. Pantalla completa Now Playing con transición spring estilo Apple Music
            AnimatedVisibility(
                visible = isNowPlayingExpanded,
                enter = slideInVertically(
                    initialOffsetY = { it },
                    animationSpec = spring(
                        dampingRatio = 0.88f,
                        stiffness = Spring.StiffnessMediumLow
                    )
                ) + fadeIn(animationSpec = tween(220)),
                exit = slideOutVertically(
                    targetOffsetY = { it },
                    animationSpec = spring(
                        dampingRatio = 0.92f,
                        stiffness = Spring.StiffnessMedium
                    )
                ) + fadeOut(animationSpec = tween(180))
            ) {
                NowPlayingScreen(
                    uiState = uiState,
                    controller = controller,
                    parallaxState = parallaxState,
                    onCollapse = { isNowPlayingExpanded = false },
                    onOpenConnect = { showConnectDialog = true },
                    onOpenQueue = {
                        isNowPlayingExpanded = false
                        showQueueSheet = true
                    },
                    onOpenEq = {
                        isNowPlayingExpanded = false
                        activeTab = LibraryTab.AUDIO
                        audioSubTab = 1
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }

            // 5. Barra vertical flotante estilo Apple Liquid Glass (lateral derecho)
            AnimatedVisibility(
                visible = uiState.showVolumeHud,
                enter = slideInHorizontally(
                    initialOffsetX = { it },
                    animationSpec = spring(
                        dampingRatio = 0.80f,
                        stiffness = Spring.StiffnessMediumLow
                    )
                ) + fadeIn(tween(150)) + scaleIn(initialScale = 0.90f),
                exit = slideOutHorizontally(
                    targetOffsetX = { it },
                    animationSpec = tween(200)
                ) + fadeOut(tween(180)),
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 14.dp)
            ) {
                LiquidGlassVerticalVolumeHud(
                    volumePercent = uiState.volumePercent,
                    volumeDb = uiState.volumeDb,
                    muted = uiState.volumeMuted,
                    modeLabel = uiState.volumeModeLabel,
                    parallaxState = parallaxState,
                    onSetPercent = { controller.setVolumePercent(it, showHud = true) },
                    onToggleMute = { controller.toggleMute(showHud = true) }
                )
            }
        }
    }
    }
}

@Composable
private fun LiquidGlassVerticalVolumeHud(
    volumePercent: Int,
    volumeDb: Double,
    muted: Boolean,
    modeLabel: String,
    parallaxState: State<Offset>,
    onSetPercent: (Int) -> Unit,
    onToggleMute: () -> Unit
) {
    var isDragging by remember { mutableStateOf(false) }

    val capsuleWidth by animateDpAsState(
        targetValue = if (isDragging) 64.dp else 56.dp,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "glassWidth"
    )
    val targetFraction = if (muted || volumePercent <= 0) 0f else (volumePercent / 100f).coerceIn(0f, 1f)
    val animatedFill by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMedium),
        label = "liquidFill"
    )
    val iconScale by animateFloatAsState(
        targetValue = if (isDragging) 1.12f else 1.0f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium),
        label = "volIconScale"
    )

    val isHwDac = modeLabel.startsWith("HW")
    val isSw64 = modeLabel.startsWith("SW")
    val shortBadge = when {
        isHwDac -> "HW"
        isSw64 -> "64B"
        else -> "SYS"
    }
    val badgeColor = when {
        isHwDac -> HiFiColors.AccentBitPerfect
        isSw64 -> HiFiColors.AccentPcm
        else -> Color.White.copy(alpha = 0.85f)
    }
    val dbText = when {
        muted || volumePercent <= 0 -> "MUTE"
        volumeDb > -0.15 -> "0.0dB"
        else -> String.format("%.1fdB", volumeDb)
    }

    val shape = RoundedCornerShape(32.dp)

    val liquidTopColor = if (isHwDac) {
        HiFiColors.AccentBitPerfect.copy(alpha = 0.56f)
    } else {
        Color.White.copy(alpha = 0.56f)
    }
    val liquidBottomColor = if (isHwDac) {
        Color.White.copy(alpha = 0.30f)
    } else {
        Color.White.copy(alpha = 0.24f)
    }

    Box(
        modifier = Modifier
            .graphicsLayer {
                val p = parallaxState.value
                translationX = p.x * 4.dp.toPx()
                translationY = p.y * 4.dp.toPx()
            }
            .width(capsuleWidth)
            .height(232.dp)
            .shadow(22.dp, shape, clip = false)
            .clip(shape)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    val pct = ((1f - (offset.y / h)) * 100f).toInt().coerceIn(0, 100)
                    onSetPercent(pct)
                }
            }
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { isDragging = true },
                    onDragEnd = { isDragging = false },
                    onDragCancel = { isDragging = false },
                    onVerticalDrag = { change, _ ->
                        change.consume()
                        val h = size.height.toFloat().coerceAtLeast(1f)
                        val pct = ((1f - (change.position.y / h)) * 100f).toInt().coerceIn(0, 100)
                        onSetPercent(pct)
                    }
                )
            }
    ) {
        // Capa 1: Fondo Tactile Neo-Hardware
        Box(
            modifier = Modifier
                .matchParentSize()
                .liquidGlassBackdrop(cornerRadius = 32.dp)
        )

        // Capa 2: Relleno líquido vertical desde la base
        if (animatedFill > 0.005f) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .fillMaxHeight(animatedFill)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(liquidTopColor, liquidBottomColor)
                        )
                    )
            )
        }

        // Capa 3: Borde especular mecanizado
        Box(
            modifier = Modifier
                .matchParentSize()
                .liquidGlassSpecularRim(cornerRadius = 32.dp)
        )

        // Lectura superior minimalista (Modo + % + dB)
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 12.dp, start = 4.dp, end = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = shortBadge,
                color = badgeColor,
                fontSize = 8.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = if (muted || volumePercent <= 0) "0%" else "$volumePercent%",
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            Text(
                text = dbText,
                color = Color.White.copy(alpha = 0.68f),
                fontSize = 8.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1
            )
        }

        // Botón inferior de Mute / Speaker
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 12.dp)
                .size(34.dp)
                .clip(CircleShape)
                .clickable { onToggleMute() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (muted || volumePercent == 0) {
                    Icons.AutoMirrored.Rounded.VolumeOff
                } else {
                    Icons.AutoMirrored.Rounded.VolumeUp
                },
                contentDescription = "Mute",
                tint = if (muted) HiFiColors.AccentError else Color.White,
                modifier = Modifier
                    .size(20.dp)
                    .scale(iconScale)
            )
        }
    }
}

// ════════════════════════════════════════════════════════════════════════════
// Barra superior y Tabs OLED
// ════════════════════════════════════════════════════════════════════════════

@Composable
private fun TopLibraryBar(
    title: String,
    isSubFilter: Boolean,
    collapsed: Boolean,
    uiState: PlayerUiState,
    hasUpdateAvailable: Boolean,
    onOpenAudioDac: () -> Unit,
    onOpenSettings: () -> Unit,
    onClearSubFilter: () -> Unit,
    onToggleSearch: () -> Unit
) {
    val titleSize by animateFloatAsState(
        targetValue = if (collapsed) 18f else 25f,
        animationSpec = tween(200),
        label = "headerTitleSize"
    )
    val topPad by animateDpAsState(
        targetValue = if (collapsed) 2.dp else 7.dp,
        animationSpec = tween(200),
        label = "headerTopPad"
    )
    val bottomPad by animateDpAsState(
        targetValue = if (collapsed) 2.dp else 4.dp,
        animationSpec = tween(200),
        label = "headerBottomPad"
    )
    val topMetrics = rememberKairoWindowMetrics()
    Column(modifier = Modifier.fillMaxWidth()) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = if (topMetrics.isNarrowPhone) 12.dp else 16.dp,
                end = if (topMetrics.isNarrowPhone) 6.dp else 10.dp,
                top = topPad,
                bottom = bottomPad
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isSubFilter) {
            IconButton(onClick = onClearSubFilter) {
                Icon(Icons.Outlined.Close, contentDescription = "Back", tint = HiFiColors.TextPrimary)
            }
        }
        Text(
            text = title,
            fontSize = titleSize.sp,
            fontFamily = KairoActiveFont,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.5).sp,
            color = HiFiColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        // Signal LED Pill con glifo geométrico redundante (WCAG 1.4.1 / deuteranopía)
        val dsd = uiState.dsdStatus
        val isRealDsd = !uiState.usingSystemOutput && dsd.isActive && !dsd.isPcmContainer &&
            (dsd.dsdSampleRate >= 2_822_400 || dsd.dsdLabel.startsWith("DSD", ignoreCase = true))
        val activeRate = when {
            isRealDsd && dsd.dsdSampleRate > 0 -> dsd.dsdSampleRate
            dsd.pcmSampleRate > 0 -> dsd.pcmSampleRate
            uiState.engineStats.targetSampleRate > 0 -> uiState.engineStats.targetSampleRate
            else -> uiState.currentTrack?.sampleRate ?: 0
        }
        val rateShort = when {
            activeRate <= 0 -> ""
            activeRate % 1000 == 0 -> "${activeRate / 1000}k"
            else -> String.format(java.util.Locale.US, "%.1fk", activeRate / 1000.0)
        }
        val targetLedColor: Color
        val ledGlyph: String
        val ledLabel: String
        when {
            uiState.isLiveRadio -> {
                targetLedColor = HiFiColors.AccentError
                ledGlyph = "●"
                ledLabel = "LIVE"
            }
            isRealDsd -> {
                targetLedColor = HiFiColors.AccentDsd
                ledGlyph = "◆"
                ledLabel = dsd.dsdLabel.ifBlank { "DSD" }
            }
            uiState.isDacConnected && !uiState.usingSystemOutput -> {
                targetLedColor = HiFiColors.AccentBitPerfect
                ledGlyph = "■"
                ledLabel = if (rateShort.isNotEmpty()) "BP $rateShort" else "BP PCM"
            }
            uiState.isAnythingPlaying -> {
                val codecTag = when {
                    uiState.systemOutput.isBluetooth -> "BT"
                    dsd.container.isNotBlank() -> dsd.container.uppercase(java.util.Locale.US)
                    !uiState.currentTrack?.extension.isNullOrBlank() -> uiState.currentTrack!!.extension.uppercase(java.util.Locale.US)
                    else -> "PCM"
                }
                targetLedColor = HiFiColors.AccentPcm
                ledGlyph = "●"
                ledLabel = if (rateShort.isNotEmpty()) "$codecTag $rateShort" else codecTag
            }
            else -> {
                targetLedColor = HiFiColors.TextMuted
                ledGlyph = "○"
                ledLabel = "PCM"
            }
        }
        val ledColor by animateColorAsState(targetLedColor, tween(260), label = "ledColor")
        val pillAlpha by animateFloatAsState(
            if (!uiState.isAnythingPlaying && !uiState.isDacConnected) 0.65f else 1f,
            tween(220),
            label = "pillAlpha"
        )
        val ledPillShape = if (KairoDesignStore.config.cornerRadiusDp <= 4f) RoundedCornerShape(KairoRadii.Control) else CircleShape
        Row(
            modifier = Modifier
                .graphicsLayer { alpha = pillAlpha }
                .kairoMaterialSurface(
                    shape = ledPillShape,
                    baseColor = HiFiColors.SurfaceElevated,
                    accentTint = ledColor,
                    borderColor = ledColor.copy(alpha = 0.55f),
                    isControl = true
                )
                .clickable { onOpenAudioDac() }
                .padding(horizontal = 9.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = ledGlyph,
                color = ledColor,
                fontSize = 8.5.sp,
                lineHeight = 10.sp
            )
            Text(
                text = ledLabel,
                color = HiFiColors.TextPrimary,
                fontFamily = KairoMonoFont,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                style = TextStyle(fontFeatureSettings = "tnum")
            )
        }
        Spacer(Modifier.width(2.dp))
        IconButton(onClick = onToggleSearch, modifier = Modifier.size(40.dp)) {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = "Search",
                tint = HiFiColors.TextPrimary,
                modifier = Modifier.size(21.dp)
            )
        }
        IconButton(onClick = onOpenSettings, modifier = Modifier.size(40.dp)) {
            Box(contentAlignment = Alignment.TopEnd) {
                Icon(
                    imageVector = Icons.Outlined.Settings,
                    contentDescription = AppI18n.tr("settings_title"),
                    tint = HiFiColors.TextPrimary,
                    modifier = Modifier.size(21.dp)
                )
                if (hasUpdateAvailable) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(HiFiColors.AccentNowPlaying)
                    )
                }
            }
        }
    }
    }
}

@Composable
private fun KairoSubTabBar(
    tabs: List<String>,
    selectedIndex: Int,
    icons: List<androidx.compose.ui.graphics.vector.ImageVector> = emptyList(),
    onSelect: (Int) -> Unit
) {
    val subShape = if (KairoDesignStore.config.isStudio) RoundedCornerShape(KairoRadii.Control) else CircleShape
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .kairoMaterialSurface(
                shape = subShape,
                baseColor = HiFiColors.SurfaceContainer,
                accentTint = HiFiColors.AccentNowPlaying,
                borderColor = HiFiColors.BorderSubtle,
                isControl = true
            )
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        tabs.forEachIndexed { idx, label ->
            val sel = idx == selectedIndex
            val bg by animateColorAsState(
                if (sel) HiFiColors.AccentNowPlaying else Color.Transparent,
                tween(180),
                label = "subTabBg"
            )
            val fg by animateColorAsState(
                if (sel) HiFiColors.AccentOnFill else HiFiColors.TextSecondary,
                tween(180),
                label = "subTabFg"
            )
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(subShape)
                    .background(bg)
                    .clickable { onSelect(idx) }
                    .padding(horizontal = 6.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                icons.getOrNull(idx)?.let { ic ->
                    Icon(
                        imageVector = ic,
                        contentDescription = null,
                        tint = fg,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                }
                Text(
                    text = label,
                    color = fg,
                    fontFamily = KairoUiFont,
                    fontSize = 12.sp,
                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun NetworkConnectTabContent(
    uiState: PlayerUiState,
    controller: PlayerController,
    onOpenConnectDialog: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val localIps = remember(uiState.localIp, com.hifi.dacplayer.connect.OfflineDirectConnectManager.groupOwnerIp) {
        controller.getLocalIpAddresses()
    }
    var pendingP2pAction by remember { mutableStateOf<String?>(null) }
    val p2pPermLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val ok = grants.values.any { it }
        if (ok) {
            when (pendingP2pAction) {
                "discover" -> com.hifi.dacplayer.connect.OfflineDirectConnectManager.startDiscovery { controller.showToast(it) }
                "group" -> com.hifi.dacplayer.connect.OfflineDirectConnectManager.createOfflineGroup { controller.showToast(it) }
            }
        } else {
            controller.showToast("Permiso requerido para buscar dispositivos sin internet")
        }
        pendingP2pAction = null
    }
    val launchP2pWithPerm: (String) -> Unit = { action ->
        val needed = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            arrayOf(android.Manifest.permission.NEARBY_WIFI_DEVICES)
        } else {
            arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION)
        }
        val granted = needed.all { perm ->
            androidx.core.content.ContextCompat.checkSelfPermission(context, perm) == android.content.pm.PackageManager.PERMISSION_GRANTED
        }
        if (granted) {
            when (action) {
                "discover" -> com.hifi.dacplayer.connect.OfflineDirectConnectManager.startDiscovery { controller.showToast(it) }
                "group" -> com.hifi.dacplayer.connect.OfflineDirectConnectManager.createOfflineGroup { controller.showToast(it) }
            }
        } else {
            pendingP2pAction = action
            p2pPermLauncher.launch(needed)
        }
    }

    val netMetrics = rememberKairoWindowMetrics()
    val topInset = LocalKairoTopBarInset.current
    val netHPad = if (netMetrics.isNarrowPhone) 12.dp else 16.dp
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = netMetrics.contentMaxWidth)
            .fillMaxHeight()
            .verticalScroll(rememberScrollState())
            .padding(start = netHPad, end = netHPad, top = topInset + 12.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = HiFiColors.Surface),
            border = BorderStroke(1.dp, HiFiColors.BorderSubtle),
            shape = RoundedCornerShape(KairoRadii.Card)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "HIFI CONNECT LAN",
                    color = HiFiColors.AccentNowPlaying,
                    fontFamily = KairoMonoFont,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                if (localIps.isNotEmpty()) {
                    localIps.forEach { (label, ip) ->
                        Text(
                            "$label: $ip",
                            color = HiFiColors.TextPrimary,
                            fontFamily = KairoMonoFont,
                            fontSize = 11.5.sp
                        )
                    }
                } else {
                    Text(
                        "IP local: ${uiState.localIp.ifBlank { "Wi-Fi desconectado" }}",
                        color = HiFiColors.TextPrimary,
                        fontFamily = KairoMonoFont,
                        fontSize = 12.sp
                    )
                }
                if (uiState.connectPin.isNotBlank()) {
                    Text(
                        "PIN: ${uiState.connectPin}",
                        color = HiFiColors.AccentBitPerfect,
                        fontFamily = KairoMonoFont,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Button(
                    onClick = onOpenConnectDialog,
                    shape = RoundedCornerShape(KairoRadii.Control),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = HiFiColors.AccentNowPlaying,
                        contentColor = HiFiColors.AccentOnFill
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Devices, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Gestionar dispositivos y emparejar", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Conexión directa sin internet ni router (Wi-Fi Direct P2P / Hotspot / LAN offline)
        val direct = com.hifi.dacplayer.connect.OfflineDirectConnectManager
        Card(
            colors = CardDefaults.cardColors(containerColor = HiFiColors.Surface),
            border = BorderStroke(
                1.dp,
                if (direct.isConnected) HiFiColors.AccentBitPerfect.copy(alpha = 0.55f) else HiFiColors.BorderSubtle
            ),
            shape = RoundedCornerShape(KairoRadii.Card)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "SIN INTERNET (WI-FI DIRECT / HOTSPOT)",
                    color = if (direct.isConnected) HiFiColors.AccentBitPerfect else HiFiColors.AccentNowPlaying,
                    fontFamily = KairoMonoFont,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    direct.statusText,
                    color = if (direct.isConnected) HiFiColors.AccentBitPerfect else HiFiColors.TextSecondary,
                    fontSize = 11.5.sp
                )
                Text(
                    "Conecta dos teléfonos por Wi-Fi Direct o comparte zona Wi-Fi (Hotspot) con tu PC sin necesitar internet.",
                    color = HiFiColors.TextMuted,
                    fontSize = 10.5.sp
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { launchP2pWithPerm("discover") },
                        shape = RoundedCornerShape(KairoRadii.Control),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = HiFiColors.AccentNowPlaying,
                            contentColor = HiFiColors.AccentOnFill
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Buscar Directo", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { launchP2pWithPerm("group") },
                        shape = RoundedCornerShape(KairoRadii.Control),
                        border = BorderStroke(1.dp, HiFiColors.BorderStrong),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Crear grupo", color = HiFiColors.TextPrimary, fontSize = 11.5.sp, maxLines = 1)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { controller.scanOfflineConnect() },
                        shape = RoundedCornerShape(KairoRadii.Control),
                        border = BorderStroke(1.dp, HiFiColors.AccentBitPerfect.copy(alpha = 0.55f)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Escanear Hotspot / LAN", color = HiFiColors.AccentBitPerfect, fontSize = 11.sp, maxLines = 1)
                    }
                    if (direct.isConnected) {
                        OutlinedButton(
                            onClick = { direct.disconnect { controller.showToast(it) } },
                            shape = RoundedCornerShape(KairoRadii.Control),
                            border = BorderStroke(1.dp, HiFiColors.AccentError.copy(alpha = 0.6f))
                        ) {
                            Text("Desconectar", color = HiFiColors.AccentError, fontSize = 11.sp, maxLines = 1)
                        }
                    }
                }
                if (direct.p2pPeers.isNotEmpty()) {
                    Text(
                        "DISPOSITIVOS CERCANOS (${direct.p2pPeers.size})",
                        color = HiFiColors.TextMuted,
                        fontFamily = KairoMonoFont,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                    direct.p2pPeers.forEach { p ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(KairoRadii.Control))
                                .background(HiFiColors.SurfaceElevated)
                                .border(1.dp, HiFiColors.BorderSubtle, RoundedCornerShape(KairoRadii.Control))
                                .clickable { direct.connectToPeer(p.deviceAddress, p.deviceName) { controller.showToast(it) } }
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(p.deviceName, color = HiFiColors.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(p.statusLabel, color = HiFiColors.TextSecondary, fontSize = 10.sp)
                            }
                            Text("CONECTAR", color = HiFiColors.AccentNowPlaying, fontFamily = KairoMonoFont, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
        val activePeer = uiState.activeRemotePeer
        if (activePeer != null) {
            Card(
                colors = CardDefaults.cardColors(containerColor = HiFiColors.SurfaceElevated),
                border = BorderStroke(1.dp, HiFiColors.AccentBitPerfect.copy(alpha = 0.5f)),
                shape = RoundedCornerShape(KairoRadii.Card)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("CONECTADO: ${activePeer.deviceName}", color = HiFiColors.AccentBitPerfect, fontFamily = KairoMonoFont, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    OutlinedButton(
                        onClick = { controller.openRemoteLibraryFullScreen(activePeer) },
                        shape = RoundedCornerShape(KairoRadii.Control),
                        border = BorderStroke(1.dp, HiFiColors.AccentBitPerfect.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Explorar biblioteca de ${activePeer.deviceName}", color = HiFiColors.AccentBitPerfect, fontSize = 12.sp)
                    }
                }
            }
        }
        if (uiState.connectPeers.isNotEmpty()) {
            Text("DETECTADOS EN LAN (${uiState.connectPeers.size})", color = HiFiColors.TextMuted, fontFamily = KairoMonoFont, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
            uiState.connectPeers.forEach { peer ->
                Surface(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(KairoRadii.Card)).clickable { onOpenConnectDialog() },
                    color = HiFiColors.Surface,
                    border = BorderStroke(1.dp, HiFiColors.BorderSubtle),
                    shape = RoundedCornerShape(KairoRadii.Card)
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(peer.deviceName, color = HiFiColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text("${peer.ip}:${peer.port}", color = HiFiColors.TextSecondary, fontFamily = KairoMonoFont, fontSize = 10.5.sp)
                        }
                        Text("CONECTAR", color = HiFiColors.AccentNowPlaying, fontFamily = KairoMonoFont, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        Spacer(Modifier.height(164.dp))
    }
    }
}

@Composable
private fun IconTabStrip(
    activeTab: LibraryTab,
    isDacConnected: Boolean,
    onSelectTab: (LibraryTab) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceAround
        ) {
            LibraryTab.entries.forEach { tab ->
                val selected = tab == activeTab
                val iconTint = when {
                    tab == LibraryTab.AUDIO && isDacConnected -> HiFiColors.AccentBitPerfect
                    selected -> HiFiColors.TextPrimary
                    else -> HiFiColors.TextMuted
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onSelectTab(tab) }
                        .padding(top = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = tab.title,
                        tint = iconTint,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.55f)
                            .height(2.5.dp)
                            .background(
                                if (selected) HiFiColors.AccentNowPlaying else Color.Transparent,
                                RoundedCornerShape(2.dp)
                            )
                    )
                }
            }
        }
        HorizontalDivider(color = HiFiColors.BorderSubtle, thickness = 0.5.dp)
    }
}

// ════════════════════════════════════════════════════════════════════════════
// Tab 1: All Songs (Lista compacta estilo captura + opción Cuadrícula)
// ════════════════════════════════════════════════════════════════════════════

@Composable
private fun SongsTabContent(
    uiState: PlayerUiState,
    tracks: List<LibraryTrack>,
    isGridMode: Boolean,
    onToggleGrid: () -> Unit,
    onAddFolder: () -> Unit,
    onPickSingleFile: () -> Unit,
    onOpenDacTab: () -> Unit,
    onRequestAddToPlaylist: (LibraryTrack) -> Unit,
    activePlaylistId: String?,
    controller: PlayerController
) {
    var sortMode by remember { mutableStateOf("DEFAULT") }
    val displayTracks = remember(tracks, sortMode) {
        when (sortMode) {
            "TITLE" -> tracks.sortedBy { it.title.lowercase() }
            "ARTIST" -> tracks.sortedBy { it.artist.lowercase() }
            "DURATION" -> tracks.sortedByDescending { it.durationMs }
            "QUALITY" -> tracks.sortedWith(compareBy<LibraryTrack> { it.badge.ordinal }.thenByDescending { it.sampleRate })
            else -> tracks
        }
    }
    val design = KairoDesignStore.config
    val songsHeader: @Composable () -> Unit = {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Barra expresiva: [Reproducir todo] [Aleatorio]  · N pistas  · [Grid/List]
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { controller.playAll(displayTracks) },
                    enabled = displayTracks.isNotEmpty(),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = HiFiColors.AccentNowPlaying,
                        contentColor = HiFiColors.AccentOnFill
                    ),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    modifier = Modifier.height(38.dp)
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = AppI18n.tr("play_all"),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }

                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(HiFiColors.SurfaceElevated)
                        .border(1.dp, HiFiColors.BorderSubtle, CircleShape)
                        .clickable(enabled = displayTracks.isNotEmpty()) {
                            val shuf = displayTracks.shuffled()
                            if (shuf.isNotEmpty()) controller.playTrackFromList(shuf.first(), shuf)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shuffle,
                        contentDescription = "Shuffle",
                        tint = HiFiColors.TextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Text(
                    text = AppI18n.trf("songs_count", tracks.size),
                    color = HiFiColors.TextMuted,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                IconButton(
                    onClick = onAddFolder,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CreateNewFolder,
                        contentDescription = "Agregar carpeta",
                        tint = HiFiColors.TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }

                IconButton(
                    onClick = onToggleGrid,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = if (isGridMode) Icons.AutoMirrored.Outlined.ViewList else Icons.Outlined.GridView,
                        contentDescription = "Cambiar vista lista o cuadrícula",
                        tint = HiFiColors.TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            if (tracks.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 4.dp)
                        .padding(bottom = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        "DEFAULT" to AppI18n.tr("sort_default"),
                        "TITLE" to AppI18n.tr("sort_title"),
                        "ARTIST" to AppI18n.tr("sort_artist"),
                        "DURATION" to AppI18n.tr("sort_duration"),
                        "QUALITY" to AppI18n.tr("sort_quality")
                    ).forEach { (key, lbl) ->
                        val sel = sortMode == key
                        val chipBg by animateColorAsState(
                            if (sel) HiFiColors.AccentNowPlaying else HiFiColors.Surface,
                            tween(180),
                            label = "sortChipBg"
                        )
                        val chipFg by animateColorAsState(
                            if (sel) HiFiColors.AccentOnFill else HiFiColors.TextSecondary,
                            tween(180),
                            label = "sortChipFg"
                        )
                        Surface(
                            onClick = { sortMode = key },
                            color = chipBg,
                            shape = CircleShape,
                            border = BorderStroke(1.dp, if (sel) HiFiColors.AccentNowPlaying else HiFiColors.BorderSubtle)
                        ) {
                            Text(
                                text = lbl,
                                color = chipFg,
                                fontSize = 11.sp,
                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    val topInset = LocalKairoTopBarInset.current
    Column(modifier = Modifier.fillMaxSize()) {
        if (uiState.isScanningLibrary) {
            Box(modifier = Modifier.padding(top = topInset)) { songsHeader() }
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = HiFiColors.AccentNowPlaying)
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(AppI18n.tr("scanning_folders"), color = HiFiColors.TextSecondary, fontSize = 13.sp)
                }
            }
        } else if (tracks.isEmpty()) {
            Box(modifier = Modifier.padding(top = topInset)) { songsHeader() }
            EmptyLibraryPlaceholder(
                onAddFolder = onAddFolder,
                onPickSingleFile = onPickSingleFile
            )
        } else if (isGridMode) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 156.dp),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = topInset + 2.dp, bottom = 176.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                item(key = "songs_top_controls", span = { GridItemSpan(maxLineSpan) }) {
                    songsHeader()
                }
                items(displayTracks, key = { it.id }, contentType = { "song_grid" }) { track ->
                    val isPlaying = uiState.currentTrack?.id == track.id
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(KairoRadii.Card))
                            .clickable { controller.playTrackFromList(track, displayTracks) }
                            .padding(4.dp)
                    ) {
                        TrackArtwork(
                            track = track,
                            controller = controller,
                            size = 160.dp,
                            cornerRadius = KairoRadii.Artwork,
                            decodePx = 256,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = track.title,
                            color = if (isPlaying) HiFiColors.AccentNowPlaying else HiFiColors.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = track.artist,
                                color = HiFiColors.TextSecondary,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (design.showQualityBadges) {
                                Spacer(modifier = Modifier.width(4.dp))
                                QualityBadge(track.badge)
                            }
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = topInset, bottom = 176.dp)
            ) {
                item(key = "songs_top_controls") {
                    songsHeader()
                }
                items(displayTracks, key = { it.id }, contentType = { "song_row" }) { track ->
                    SongRowItem(
                        track = track,
                        isCurrent = uiState.currentTrack?.id == track.id,
                        isActivelyPlaying = uiState.currentTrack?.id == track.id && uiState.isAnythingPlaying,
                        isFavorite = track.id in uiState.favoriteTrackIds,
                        controller = controller,
                        onPlay = { controller.playTrackFromList(track, displayTracks) },
                        onPlayNext = { controller.playNextInQueue(track) },
                        onAddToQueue = { controller.addToQueue(track) },
                        onToggleFavorite = { controller.toggleFavorite(track.id) },
                        onAddToPlaylist = { onRequestAddToPlaylist(track) },
                        onRemoveFromPlaylist = activePlaylistId?.let { plId ->
                            { controller.removeTrackFromPlaylist(plId, track.id) }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniPlayingBars(color: Color, modifier: Modifier = Modifier) {
    val inf = rememberInfiniteTransition(label = "eqBars")
    val b1 by inf.animateFloat(
        initialValue = 0.25f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(420, easing = FastOutSlowInEasing), androidx.compose.animation.core.RepeatMode.Reverse),
        label = "eqB1"
    )
    val b2 by inf.animateFloat(
        initialValue = 0.85f, targetValue = 0.2f,
        animationSpec = infiniteRepeatable(tween(520, easing = FastOutSlowInEasing), androidx.compose.animation.core.RepeatMode.Reverse),
        label = "eqB2"
    )
    val b3 by inf.animateFloat(
        initialValue = 0.35f, targetValue = 0.95f,
        animationSpec = infiniteRepeatable(tween(370, easing = FastOutSlowInEasing), androidx.compose.animation.core.RepeatMode.Reverse),
        label = "eqB3"
    )
    Row(
        modifier = modifier.height(14.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        listOf(b1, b2, b3).forEach { frac ->
            Box(
                modifier = Modifier
                    .width(2.5.dp)
                    .fillMaxHeight(frac.coerceIn(0.2f, 1f))
                    .clip(CircleShape)
                    .background(color)
            )
        }
    }
}

@Composable
private fun SongRowItem(
    track: LibraryTrack,
    isCurrent: Boolean,
    isActivelyPlaying: Boolean,
    isFavorite: Boolean,
    controller: PlayerController,
    onPlay: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onToggleFavorite: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onRemoveFromPlaylist: (() -> Unit)? = null
) {
    var menuExpanded by remember { mutableStateOf(false) }

    val swipeState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.StartToEnd) {
                onAddToQueue()
            }
            false
        }
    )

    SwipeToDismissBox(
        state = swipeState,
        enableDismissFromStartToEnd = true,
        enableDismissFromEndToStart = false,
        backgroundContent = {
            val isSwiping = swipeState.dismissDirection == SwipeToDismissBoxValue.StartToEnd ||
                swipeState.targetValue == SwipeToDismissBoxValue.StartToEnd
            if (isSwiping) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(HiFiColors.AccentBitPerfect.copy(alpha = 0.24f))
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                        contentDescription = AppI18n.tr("swipe_queue"),
                        tint = HiFiColors.AccentBitPerfect,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = AppI18n.tr("swipe_queue"),
                        color = HiFiColors.AccentBitPerfect,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            } else {
                Box(modifier = Modifier.fillMaxSize())
            }
        }
    ) {
    val design = KairoDesignStore.config
    val rowPadV = when (design.listDensity) {
        "compact" -> 4.dp
        "spacious" -> 11.dp
        else -> 7.dp
    }
    val artSize = when (design.listDensity) {
        "compact" -> 40.dp
        "spacious" -> 52.dp
        else -> 46.dp
    }
    val rowBg by animateColorAsState(
        if (isCurrent) HiFiColors.AccentNowPlaying.copy(alpha = 0.13f) else Color.Transparent,
        tween(200),
        label = "songRowBg"
    )
    val swipeMaskBg = if (swipeState.dismissDirection == SwipeToDismissBoxValue.StartToEnd) {
        HiFiColors.Background.copy(alpha = 0.88f)
    } else {
        Color.Transparent
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(swipeMaskBg)
    ) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(KairoRadii.Card))
            .background(rowBg)
            .clickable(onClick = onPlay)
            .padding(start = 8.dp, end = 4.dp, top = rowPadV, bottom = rowPadV),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(contentAlignment = Alignment.Center) {
            TrackArtwork(
                track = track,
                controller = controller,
                size = artSize,
                cornerRadius = KairoRadii.Artwork,
                decodePx = 128,
                showObi = false
            )
            if (isActivelyPlaying && design.showPlayingEqBars) {
                Box(
                    modifier = Modifier
                        .size(artSize)
                        .clip(RoundedCornerShape(KairoRadii.Artwork))
                        .background(Color.Black.copy(alpha = 0.48f)),
                    contentAlignment = Alignment.Center
                ) {
                    MiniPlayingBars(color = HiFiColors.AccentNowPlaying)
                }
            }
        }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    color = if (isCurrent) HiFiColors.AccentNowPlaying else HiFiColors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = track.artist,
                        color = if (isCurrent) HiFiColors.AccentNowPlaying.copy(alpha = 0.8f) else HiFiColors.TextSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (design.showQualityBadges) {
                        Spacer(modifier = Modifier.width(6.dp))
                        QualityBadge(track.badge)
                    }
                    if (isFavorite) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Rounded.Favorite,
                            contentDescription = "Favorite",
                            tint = HiFiColors.AccentNowPlaying,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
            }

            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        imageVector = Icons.Outlined.MoreVert,
                        contentDescription = "Track options",
                        tint = HiFiColors.TextMuted,
                        modifier = Modifier.size(20.dp)
                    )
                }
                if (menuExpanded) {
                DropdownMenu(
                    expanded = true,
                    onDismissRequest = { menuExpanded = false },
                    containerColor = HiFiColors.SurfaceElevated
                ) {
                    DropdownMenuItem(
                        text = { Text(AppI18n.tr("menu_play_next"), color = HiFiColors.TextPrimary) },
                        leadingIcon = { Icon(Icons.Rounded.PlayArrow, null, tint = HiFiColors.TextSecondary) },
                        onClick = {
                            menuExpanded = false
                            onPlayNext()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(AppI18n.tr("menu_add_queue"), color = HiFiColors.TextPrimary) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null, tint = HiFiColors.TextSecondary) },
                        onClick = {
                            menuExpanded = false
                            onAddToQueue()
                        }
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                if (isFavorite) AppI18n.tr("menu_remove_fav") else AppI18n.tr("menu_add_fav"),
                                color = HiFiColors.TextPrimary
                            )
                        },
                        leadingIcon = {
                            Icon(
                                if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                null,
                                tint = if (isFavorite) HiFiColors.AccentNowPlaying else HiFiColors.TextSecondary
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onToggleFavorite()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(AppI18n.tr("menu_add_playlist"), color = HiFiColors.TextPrimary) },
                        leadingIcon = { Icon(Icons.Rounded.LibraryMusic, null, tint = HiFiColors.TextSecondary) },
                        onClick = {
                            menuExpanded = false
                            onAddToPlaylist()
                        }
                    )
                    if (onRemoveFromPlaylist != null) {
                        DropdownMenuItem(
                            text = { Text(AppI18n.tr("menu_remove_playlist"), color = HiFiColors.AccentError) },
                            leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null, tint = HiFiColors.AccentError) },
                            onClick = {
                                menuExpanded = false
                                onRemoveFromPlaylist()
                            }
                        )
                    }
                }
            }
        }
    }
    }
    }
}

// ════════════════════════════════════════════════════════════════════════════
// Tab 2: Browse (Albums · Genres · Quality · Playlists · Favorites · Top Played)
// ════════════════════════════════════════════════════════════════════════════

@Composable
private fun BrowseTabContent(
    uiState: PlayerUiState,
    category: BrowseCategory,
    onSelectCategory: (BrowseCategory) -> Unit,
    controller: PlayerController,
    onOpenCollection: (CollectionView) -> Unit,
    onRequestAddToPlaylist: (LibraryTrack) -> Unit,
    onAddFolder: () -> Unit
) {
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }

    if (showCreatePlaylistDialog) {
        AlertDialog(
            onDismissRequest = { showCreatePlaylistDialog = false },
            containerColor = HiFiColors.SurfaceElevated,
            title = { Text(AppI18n.tr("new_playlist"), color = HiFiColors.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = newPlaylistName,
                    onValueChange = { newPlaylistName = it },
                    placeholder = { Text(AppI18n.tr("playlist_name_hint"), color = HiFiColors.TextMuted) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = HiFiColors.AccentNowPlaying,
                        unfocusedBorderColor = HiFiColors.BorderSubtle,
                        focusedTextColor = HiFiColors.TextPrimary,
                        unfocusedTextColor = HiFiColors.TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        controller.createPlaylist(newPlaylistName)
                        newPlaylistName = ""
                        showCreatePlaylistDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = HiFiColors.AccentNowPlaying)
                ) {
                    Text(AppI18n.tr("common_create"), fontFamily = FontFamily.Monospace)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreatePlaylistDialog = false }) {
                    Text(AppI18n.tr("common_cancel"), color = HiFiColors.TextSecondary)
                }
            }
        )
    }

    val topInset = LocalKairoTopBarInset.current
    Column(modifier = Modifier.fillMaxSize().padding(top = topInset)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            BrowseCategory.entries.forEach { cat ->
                val selected = cat == category
                FilterChip(
                    selected = selected,
                    onClick = { onSelectCategory(cat) },
                    shape = CircleShape,
                    label = {
                        Text(
                            text = cat.label,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = HiFiColors.AccentNowPlaying,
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

        when (category) {
            BrowseCategory.ALBUMS -> {
                AlbumsTabContent(
                    tracks = uiState.libraryTracks,
                    controller = controller,
                    onOpenAlbum = { albumName -> onOpenCollection(CollectionView.Album(albumName)) },
                    onAddFolder = onAddFolder
                )
            }

            BrowseCategory.COMPOSERS -> {
                val composers = remember(uiState.libraryTracks) {
                    uiState.libraryTracks
                        .groupBy { it.composer.ifBlank { "Sin compositor" } }
                        .entries
                        .sortedByDescending { it.value.size }
                }
                if (composers.isEmpty()) {
                    EmptyLibraryPlaceholder(onAddFolder = onAddFolder, onPickSingleFile = onAddFolder)
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 156.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(composers, key = { it.key }) { (compName, compTracks) ->
                            val rep = compTracks.first()
                            Surface(
                                onClick = { onOpenCollection(CollectionView.Composer(compName)) },
                                color = HiFiColors.Surface,
                                border = BorderStroke(1.dp, HiFiColors.BorderSubtle),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    TrackArtwork(track = rep, controller = controller, size = 46.dp, cornerRadius = 4.dp)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(compName, color = HiFiColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(AppI18n.trf("tracks_count", compTracks.size), color = HiFiColors.TextSecondary, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            BrowseCategory.GENRES -> {
                val genres = remember(uiState.libraryTracks) {
                    uiState.libraryTracks
                        .groupBy { KairoStudio.normalizeGenre(it.genre) }
                        .entries
                        .sortedByDescending { it.value.size }
                }
                if (genres.isEmpty()) {
                    EmptyLibraryPlaceholder(onAddFolder = onAddFolder, onPickSingleFile = onAddFolder)
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 156.dp),
                        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 156.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(genres, key = { it.key }) { (genreName, genreTracks) ->
                            val rep = genreTracks.first()
                            Column(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color(0xFF17191E))
                                    .border(1.dp, Color(0xFF24272F), RoundedCornerShape(4.dp))
                                    .clickable { onOpenCollection(CollectionView.Genre(genreName)) }
                                    .padding(8.dp)
                            ) {
                                TrackArtwork(
                                    track = rep,
                                    controller = controller,
                                    size = 160.dp,
                                    cornerRadius = 2.dp,
                                    decodePx = 320,
                                    showObi = false,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(1f)
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = genreName,
                                    color = HiFiColors.TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = AppI18n.trf("tracks_count", genreTracks.size),
                                    color = HiFiColors.TextSecondary,
                                    fontSize = 11.sp,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            BrowseCategory.QUALITY -> {
                val tiers = remember(uiState.libraryTracks) {
                    listOf(
                        Triple(AudioQualityBadge.DSD, "DSD & SACD ISO", HiFiColors.AccentDsd),
                        Triple(AudioQualityBadge.HR, "Hi-Res Lossless (≥88.2 kHz)", HiFiColors.AccentBitPerfect),
                        Triple(AudioQualityBadge.SQ, "CD Lossless (FLAC / WAV)", HiFiColors.AccentPcm),
                        Triple(AudioQualityBadge.STD, "Standard Audio (MP3 / AAC)", HiFiColors.TextSecondary)
                    )
                }
                LazyColumn(
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 156.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(tiers, key = { it.first.name }) { (badge, title, accent) ->
                        val tierTracks = uiState.libraryTracks.filter { it.badge == badge }
                        SmartFolderCard(
                            title = title,
                            subtitle = AppI18n.trf("tracks_count", tierTracks.size),
                            icon = Icons.Rounded.HighQuality,
                            accent = accent,
                            onClick = {
                                if (tierTracks.isNotEmpty()) {
                                    onOpenCollection(CollectionView.Quality(badge, title))
                                }
                            },
                            onPlayAll = if (tierTracks.isNotEmpty()) {
                                { controller.playAll(tierTracks) }
                            } else null
                        )
                    }
                }
            }

            BrowseCategory.PLAYLISTS -> {
                LazyColumn(
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 156.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    item {
                        Button(
                            onClick = { showCreatePlaylistDialog = true },
                            colors = ButtonDefaults.buttonColors(containerColor = HiFiColors.AccentNowPlaying),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(AppI18n.tr("new_playlist_btn"), fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                        }
                    }

                    if (uiState.playlists.isEmpty()) {
                        item {
                            Text(
                                text = AppI18n.tr("no_playlists"),
                                color = HiFiColors.TextMuted,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(top = 12.dp, start = 4.dp)
                            )
                        }
                    } else {
                        items(uiState.playlists, key = { it.id }) { pl ->
                            val plTracks = remember(pl.trackIds, uiState.libraryTracks) {
                                val byId = uiState.libraryTracks.associateBy { it.id }
                                pl.trackIds.mapNotNull { byId[it] }
                            }
                            SmartFolderCard(
                                title = pl.name,
                                subtitle = AppI18n.trf("tracks_count", plTracks.size),
                                icon = Icons.Rounded.LibraryMusic,
                                accent = HiFiColors.AccentNowPlaying,
                                onClick = { onOpenCollection(CollectionView.Playlist(pl.id, pl.name)) },
                                onPlayAll = if (plTracks.isNotEmpty()) {
                                    { controller.playAll(plTracks) }
                                } else null,
                                onDelete = { controller.deletePlaylist(pl.id) }
                            )
                        }
                    }
                }
            }

            BrowseCategory.FAVORITES -> {
                val favTracks = remember(uiState.libraryTracks, uiState.favoriteTrackIds) {
                    uiState.libraryTracks.filter { it.id in uiState.favoriteTrackIds }
                }
                LazyColumn(
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 156.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    item {
                        SmartFolderCard(
                            title = AppI18n.tr("favorites_title"),
                            subtitle = AppI18n.trf("favorites_sub", favTracks.size),
                            icon = Icons.Rounded.Favorite,
                            accent = HiFiColors.AccentNowPlaying,
                            onClick = { onOpenCollection(CollectionView.Favorites) },
                            onPlayAll = if (favTracks.isNotEmpty()) {
                                { controller.playAll(favTracks) }
                            } else null
                        )
                    }
                    items(favTracks, key = { "fav_${it.id}" }) { track ->
                        SongRowItem(
                            track = track,
                            isCurrent = uiState.currentTrack?.id == track.id,
                            isActivelyPlaying = uiState.currentTrack?.id == track.id && uiState.isAnythingPlaying,
                            isFavorite = true,
                            controller = controller,
                            onPlay = { controller.playTrackFromList(track, favTracks) },
                            onPlayNext = { controller.playNextInQueue(track) },
                            onAddToQueue = { controller.addToQueue(track) },
                            onToggleFavorite = { controller.toggleFavorite(track.id) },
                            onAddToPlaylist = { onRequestAddToPlaylist(track) }
                        )
                    }
                }
            }

            BrowseCategory.TOP_PLAYED -> {
                val topTracks = remember(uiState.libraryTracks, uiState.playStats) {
                    uiState.libraryTracks
                        .filter { (uiState.playStats[it.id]?.playCount ?: 0) > 0 }
                        .sortedByDescending { uiState.playStats[it.id]?.playCount ?: 0 }
                }
                LazyColumn(
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 156.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    item {
                        SmartFolderCard(
                            title = AppI18n.tr("top_played_title"),
                            subtitle = AppI18n.trf("top_played_sub", topTracks.size),
                            icon = Icons.Rounded.Whatshot,
                            accent = HiFiColors.AccentDsd,
                            onClick = { onOpenCollection(CollectionView.MostPlayed) },
                            onPlayAll = if (topTracks.isNotEmpty()) {
                                { controller.playAll(topTracks) }
                            } else null
                        )
                    }
                    items(topTracks, key = { "top_${it.id}" }) { track ->
                        val count = uiState.playStats[track.id]?.playCount ?: 0
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { controller.playTrackFromList(track, topTracks) }
                                .padding(vertical = 6.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TrackArtwork(track = track, controller = controller, size = 44.dp, cornerRadius = 6.dp, decodePx = 128)
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(track.title, color = HiFiColors.TextPrimary, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(track.artist, color = HiFiColors.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(
                                text = "${count}x",
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = HiFiColors.AccentBitPerfect
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SmartFolderCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    onPlayAll: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onClick() },
        colors = CardDefaults.cardColors(containerColor = HiFiColors.Surface),
        border = BorderStroke(0.5.dp, HiFiColors.BorderSubtle),
        shape = RoundedCornerShape(14.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, null, tint = accent, modifier = Modifier.size(22.dp))
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = HiFiColors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    color = HiFiColors.TextSecondary,
                    fontSize = 12.sp
                )
            }
            if (onPlayAll != null) {
                IconButton(onClick = onPlayAll) {
                    Icon(
                        Icons.Outlined.PlayCircleOutline,
                        contentDescription = "Play All",
                        tint = HiFiColors.TextPrimary
                    )
                }
            }
            if (onDelete != null) {
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Outlined.DeleteOutline,
                        contentDescription = "Delete Playlist",
                        tint = HiFiColors.TextMuted
                    )
                }
            }
        }
    }
}

@Composable
private fun AddToPlaylistDialog(
    track: LibraryTrack,
    playlists: List<com.hifi.dacplayer.library.UserPlaylist>,
    onDismiss: () -> Unit,
    onSelectPlaylist: (String) -> Unit,
    onCreatePlaylist: (String) -> Unit
) {
    var newName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = HiFiColors.SurfaceElevated,
        title = {
            Text(
                text = AppI18n.trf("add_track_to_playlist", track.title),
                color = HiFiColors.TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (playlists.isEmpty()) {
                    Text(AppI18n.tr("no_playlists_dialog"), color = HiFiColors.TextSecondary, fontSize = 12.sp)
                } else {
                    playlists.forEach { pl ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(HiFiColors.Surface)
                                .clickable { onSelectPlaylist(pl.id) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.LibraryMusic, null, tint = HiFiColors.AccentNowPlaying, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(pl.name, color = HiFiColors.TextPrimary, fontSize = 14.sp, modifier = Modifier.weight(1f))
                            Text("${pl.trackIds.size}", color = HiFiColors.TextMuted, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                        }
                    }
                }
                HorizontalDivider(color = HiFiColors.BorderSubtle, thickness = 0.5.dp)
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    placeholder = { Text(AppI18n.tr("new_playlist_name_hint"), color = HiFiColors.TextMuted, fontSize = 13.sp) },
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
            if (newName.isNotBlank()) {
                Button(
                    onClick = { onCreatePlaylist(newName) },
                    colors = ButtonDefaults.buttonColors(containerColor = HiFiColors.AccentNowPlaying)
                ) {
                    Text(AppI18n.tr("create_and_add"), fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(AppI18n.tr("common_close"), color = HiFiColors.TextSecondary)
            }
        }
    )
}

// ════════════════════════════════════════════════════════════════════════════
// Tab 2: Albums
// ════════════════════════════════════════════════════════════════════════════

@Composable
private fun AlbumsTabContent(
    tracks: List<LibraryTrack>,
    controller: PlayerController,
    onOpenAlbum: (String) -> Unit,
    onAddFolder: () -> Unit
) {
    val albums = remember(tracks) {
        tracks.groupBy { it.album.ifBlank { it.folderName } }.entries.sortedBy { it.key.lowercase() }
    }

    if (albums.isEmpty()) {
        EmptyLibraryPlaceholder(onAddFolder = onAddFolder, onPickSingleFile = onAddFolder)
        return
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 156.dp),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 156.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items(albums, key = { it.key }, contentType = { "album_card" }) { (albumName, albumTracks) ->
            val rep = albumTracks.first()
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xFF17191E))
                    .border(1.dp, Color(0xFF24272F), RoundedCornerShape(4.dp))
                    .clickable { onOpenAlbum(albumName) }
                    .padding(8.dp)
            ) {
                TrackArtwork(
                    track = rep,
                    controller = controller,
                    size = 160.dp,
                    cornerRadius = 2.dp,
                    decodePx = 320,
                    showObi = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = albumName,
                    color = HiFiColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = rep.artist,
                        color = HiFiColors.TextSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    QualityBadge(rep.badge)
                }
            }
        }
    }
}

// ════════════════════════════════════════════════════════════════════════════
// Tab 3: Saved Music Folders
// ════════════════════════════════════════════════════════════════════════════

@Composable
private fun FoldersTabContent(
    uiState: PlayerUiState,
    controller: PlayerController,
    onAddFolder: () -> Unit,
    onRemoveFolder: (android.net.Uri) -> Unit,
    onRescan: () -> Unit
) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var pickingForKey by remember { mutableStateOf<String?>(null) }
    var coverVersion by remember { mutableStateOf(0) }
    val coversDir = remember(ctx) { java.io.File(ctx.filesDir, "folder_covers").apply { mkdirs() } }

    val imagePicker = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.GetContent()
    ) { uri ->
        val key = pickingForKey
        pickingForKey = null
        if (uri != null && key != null) {
            runCatching {
                val outFile = java.io.File(coversDir, "${key.hashCode().toUInt().toString(16)}.jpg")
                ctx.contentResolver.openInputStream(uri)?.use { inp ->
                    outFile.outputStream().use { out -> inp.copyTo(out) }
                }
                coverVersion++
            }
        }
    }

    val topInset = LocalKairoTopBarInset.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 16.dp, end = 16.dp, top = topInset + 12.dp, bottom = 16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = onAddFolder,
                colors = ButtonDefaults.buttonColors(containerColor = HiFiColors.AccentNowPlaying),
                shape = RoundedCornerShape(4.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Outlined.CreateNewFolder, null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(AppI18n.tr("add_folder_btn"), fontFamily = FontFamily.Monospace, fontSize = 12.sp)
            }
            OutlinedButton(
                onClick = onRescan,
                shape = RoundedCornerShape(4.dp),
                border = BorderStroke(1.dp, HiFiColors.BorderSubtle)
            ) {
                Icon(Icons.Outlined.Refresh, null, tint = HiFiColors.TextPrimary, modifier = Modifier.size(18.dp))
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        if (uiState.savedFolders.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = AppI18n.tr("no_folders_msg"),
                    color = HiFiColors.TextMuted,
                    fontSize = 13.sp
                )
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 156.dp)
            ) {
                items(uiState.savedFolders, key = { it.treeUri.toString() }) { folder ->
                    val fKey = folder.treeUri.toString()
                    val customBmp = remember(fKey, coverVersion) {
                        val f = java.io.File(coversDir, "${fKey.hashCode().toUInt().toString(16)}.jpg")
                        if (f.exists()) runCatching { android.graphics.BitmapFactory.decodeFile(f.absolutePath) }.getOrNull() else null
                    }
                    val repTrack = remember(uiState.libraryTracks, folder.displayName) {
                        uiState.libraryTracks.firstOrNull { it.folderName == folder.displayName }
                    }
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF17191E)),
                        border = BorderStroke(1.dp, HiFiColors.BorderSubtle),
                        shape = RoundedCornerShape(KairoRadii.Card)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(HiFiColors.SurfaceElevated)
                                    .border(1.dp, HiFiColors.BorderSubtle, RoundedCornerShape(3.dp))
                                    .clickable {
                                        pickingForKey = fKey
                                        imagePicker.launch("image/*")
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                if (customBmp != null) {
                                    Image(
                                        bitmap = customBmp.asImageBitmap(),
                                        contentDescription = folder.displayName,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else if (repTrack != null) {
                                    TrackArtwork(track = repTrack, controller = controller, size = 48.dp, cornerRadius = 3.dp, decodePx = 128, showObi = false)
                                } else {
                                    Icon(Icons.Outlined.Folder, null, tint = HiFiColors.AccentDsd)
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = folder.displayName,
                                    color = HiFiColors.TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = AppI18n.tr("folder_tap_img"),
                                    color = HiFiColors.TextMuted,
                                    fontSize = 10.5.sp,
                                    maxLines = 1
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(Color(0xFF22252C))
                                    .border(1.dp, Color(0xFF333742), RoundedCornerShape(3.dp))
                                    .clickable {
                                        pickingForKey = fKey
                                        imagePicker.launch("image/*")
                                    }
                                    .padding(horizontal = 8.dp, vertical = 5.dp)
                            ) {
                                Text("IMG", color = HiFiColors.TextPrimary, fontFamily = FontFamily.Monospace, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                            IconButton(onClick = { onRemoveFolder(folder.treeUri) }) {
                                Icon(Icons.Outlined.DeleteOutline, "Remove", tint = HiFiColors.TextMuted)
                            }
                        }
                    }
                }
            }
        }
    }
}

// ════════════════════════════════════════════════════════════════════════════
// Tab 4: Playback Queue
// ════════════════════════════════════════════════════════════════════════════

@Composable
private fun QueueTabContent(
    uiState: PlayerUiState,
    controller: PlayerController
) {
    if (uiState.isControllingRemote) {
        var remoteQueueQuery by remember { mutableStateOf("") }
        val rQueue = uiState.remoteSnapshot?.queue.orEmpty()
        val curIdx = rQueue.indexOfFirst { it.isCurrent }.coerceAtLeast(0)
        val ordered = if (rQueue.isNotEmpty()) rQueue.drop(curIdx) + rQueue.take(curIdx) else emptyList()
        val qNorm = remoteQueueQuery.trim().lowercase()
        val filtered = if (qNorm.isEmpty()) ordered else ordered.filter {
            it.title.lowercase().contains(qNorm) ||
                it.artist.lowercase().contains(qNorm) ||
                it.album.lowercase().contains(qNorm)
        }
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = AppI18n.trf("queue_remote_header", uiState.activeRemotePeer?.deviceName?.uppercase() ?: "PC", filtered.size, rQueue.size),
                    color = HiFiColors.AccentBitPerfect,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            OutlinedTextField(
                value = remoteQueueQuery,
                onValueChange = { remoteQueueQuery = it },
                placeholder = { Text(AppI18n.tr("queue_remote_search"), color = HiFiColors.TextMuted, fontSize = 13.sp) },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, tint = HiFiColors.TextSecondary, modifier = Modifier.size(18.dp)) },
                trailingIcon = {
                    if (remoteQueueQuery.isNotEmpty()) {
                        IconButton(onClick = { remoteQueueQuery = "" }) {
                            Icon(Icons.Outlined.Close, contentDescription = "Limpiar", tint = HiFiColors.TextSecondary, modifier = Modifier.size(18.dp))
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = HiFiColors.AccentBitPerfect,
                    unfocusedBorderColor = HiFiColors.BorderSubtle,
                    focusedContainerColor = HiFiColors.Surface,
                    unfocusedContainerColor = HiFiColors.Surface,
                    focusedTextColor = HiFiColors.TextPrimary,
                    unfocusedTextColor = HiFiColors.TextPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .padding(bottom = 10.dp)
            )
            if (filtered.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        if (qNorm.isNotEmpty()) "Sin coincidencias para \"$remoteQueueQuery\"" else "Remote queue is empty.",
                        color = HiFiColors.TextMuted,
                        fontSize = 13.sp
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 156.dp)
                ) {
                    itemsIndexed(filtered, key = { i, item -> "rq_${i}_${item.index}_${item.trackId}" }) { _, item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (item.isCurrent) HiFiColors.AccentBitPerfect.copy(alpha = 0.12f) else Color.Transparent)
                                .clickable { controller.jumpRemoteQueueIndex(item.index) }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RemoteQueueArtwork(trackId = item.trackId, controller = controller, size = 44.dp)
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.title,
                                    color = if (item.isCurrent) HiFiColors.AccentBitPerfect else HiFiColors.TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = if (item.isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = item.artist,
                                    color = HiFiColors.TextSecondary,
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (item.quality.isNotBlank()) {
                                Text(
                                    text = item.quality,
                                    color = HiFiColors.TextMuted,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }
                }
            }
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = AppI18n.trf("queue_title_count", uiState.queue.size),
                color = HiFiColors.TextSecondary,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp
            )
            if (uiState.queue.isNotEmpty()) {
                Text(
                    text = AppI18n.tr("common_clear"),
                    color = HiFiColors.AccentNowPlaying,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    modifier = Modifier
                        .clickable { controller.clearQueue() }
                        .padding(6.dp)
                )
            }
        }

        if (uiState.cueAlbum != null) {
            val cue = uiState.cueAlbum
            Column(modifier = Modifier.fillMaxSize()) {
                Text(
                    text = "CUE SHEET · ${cue.albumTitle.uppercase()} (${cue.tracks.size})",
                    color = HiFiColors.AccentBitPerfect,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                )
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 156.dp)
                ) {
                    itemsIndexed(cue.tracks, key = { i, tr -> "cue_${i}_${tr.trackNumber}" }) { idx, tr ->
                        val isCur = idx == cue.activeTrackIndex
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (isCur) HiFiColors.AccentBitPerfect.copy(alpha = 0.12f) else Color.Transparent)
                                .clickable { controller.selectCueTrack(idx) }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = String.format("%02d", tr.trackNumber),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = if (isCur) HiFiColors.AccentBitPerfect else HiFiColors.TextMuted
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(tr.title, color = if (isCur) HiFiColors.AccentBitPerfect else HiFiColors.TextPrimary, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(tr.performer, color = HiFiColors.TextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
            return
        }

        if (uiState.queue.isEmpty() && uiState.upNextQueue.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(AppI18n.tr("queue_empty"), color = HiFiColors.TextMuted, fontSize = 13.sp)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 156.dp)
            ) {
                val q = uiState.queue
                val upNext = uiState.upNextQueue
                val curIdx = uiState.queueIndex
                val curTrack = q.getOrNull(curIdx)
                val upcoming = if (curIdx in q.indices) q.mapIndexed { i, t -> i to t }.drop(curIdx + 1) else q.mapIndexed { i, t -> i to t }

                if (curTrack != null) {
                    item(key = "qt_hdr_cur") {
                        Text(AppI18n.tr("queue_now_playing"), color = HiFiColors.AccentNowPlaying, fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
                    }
                    item(key = "qt_cur_${curTrack.id}") {
                        Row(
                            modifier = Modifier.fillMaxWidth().background(HiFiColors.AccentNowPlaying.copy(alpha = 0.10f)).padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TrackArtwork(track = curTrack, controller = controller, size = 40.dp, decodePx = 128)
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(curTrack.title, color = HiFiColors.AccentNowPlaying, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(curTrack.artist, color = HiFiColors.TextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                if (upNext.isNotEmpty()) {
                    item(key = "qt_hdr_upnext") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(AppI18n.trf("queue_in_queue", upNext.size), color = HiFiColors.AccentBitPerfect, fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Text(AppI18n.tr("common_clear"), color = HiFiColors.AccentNowPlaying, fontFamily = FontFamily.Monospace, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { controller.clearUpNext() }.padding(4.dp))
                        }
                    }
                    itemsIndexed(upNext, key = { idx, trk -> "un_${trk.id}_$idx" }) { idx, track ->
                        var dragging by remember { mutableStateOf(false) }
                        var dragAcc by remember { mutableStateOf(0f) }
                        var curDragIdx by remember(idx) { mutableStateOf(idx) }
                        val latestLast = androidx.compose.runtime.rememberUpdatedState(upNext.lastIndex)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    translationY = if (dragging) dragAcc.coerceIn(-48f, 48f) else 0f
                                    scaleX = if (dragging) 1.02f else 1f
                                    scaleY = if (dragging) 1.02f else 1f
                                }
                                .background(if (dragging) HiFiColors.AccentNowPlaying.copy(alpha = 0.20f) else HiFiColors.AccentBitPerfect.copy(alpha = 0.08f))
                                .clickable { controller.playUpNextIndex(idx) }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "≡",
                                color = if (dragging) HiFiColors.AccentNowPlaying else HiFiColors.TextMuted,
                                fontSize = 20.sp,
                                modifier = Modifier
                                    .pointerInput(track.id) {
                                        val stepPx = 56.dp.toPx()
                                        detectVerticalDragGestures(
                                            onDragStart = { dragging = true; dragAcc = 0f },
                                            onDragEnd = { dragging = false; dragAcc = 0f },
                                            onDragCancel = { dragging = false; dragAcc = 0f },
                                            onVerticalDrag = { change, amount ->
                                                change.consume()
                                                dragAcc += amount
                                                val ci = curDragIdx
                                                if (dragAcc >= stepPx && ci < latestLast.value) {
                                                    controller.moveUpNext(ci, ci + 1)
                                                    dragAcc -= stepPx
                                                } else if (dragAcc <= -stepPx && ci > 0) {
                                                    controller.moveUpNext(ci, ci - 1)
                                                    dragAcc += stepPx
                                                }
                                            }
                                        )
                                    }
                                    .padding(end = 12.dp, top = 8.dp, bottom = 8.dp)
                            )
                            TrackArtwork(track = track, controller = controller, size = 40.dp, decodePx = 128, showObi = false)
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(track.title, color = HiFiColors.TextPrimary, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(track.artist, color = HiFiColors.TextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(onClick = { controller.removeFromUpNext(idx) }) {
                                Icon(Icons.Outlined.Close, "Remove", tint = HiFiColors.TextMuted, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
                if (upcoming.isNotEmpty()) {
                    item(key = "qt_hdr_ctx") {
                        Text("${AppI18n.tr("queue_up_next")} (${upcoming.size}) · ≡", color = HiFiColors.TextSecondary, fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                    }
                    itemsIndexed(upcoming, key = { i, (origIdx, trk) -> "ctx_${trk.id}_${origIdx}_$i" }) { _, (origIdx, track) ->
                        var dragging by remember { mutableStateOf(false) }
                        var dragAcc by remember { mutableStateOf(0f) }
                        var curDragIdx by remember(origIdx) { mutableStateOf(origIdx) }
                        val minIdx = androidx.compose.runtime.rememberUpdatedState((curIdx + 1).coerceAtLeast(0))
                        val maxIdx = androidx.compose.runtime.rememberUpdatedState(q.lastIndex)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    translationY = if (dragging) dragAcc.coerceIn(-48f, 48f) else 0f
                                    scaleX = if (dragging) 1.02f else 1f
                                    scaleY = if (dragging) 1.02f else 1f
                                }
                                .background(if (dragging) HiFiColors.AccentNowPlaying.copy(alpha = 0.18f) else Color.Transparent)
                                .clickable { controller.playQueueIndex(origIdx) }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "≡",
                                color = if (dragging) HiFiColors.AccentNowPlaying else HiFiColors.TextMuted,
                                fontSize = 20.sp,
                                modifier = Modifier
                                    .pointerInput(track.id) {
                                        val stepPx = 56.dp.toPx()
                                        detectVerticalDragGestures(
                                            onDragStart = { dragging = true; dragAcc = 0f },
                                            onDragEnd = { dragging = false; dragAcc = 0f },
                                            onDragCancel = { dragging = false; dragAcc = 0f },
                                            onVerticalDrag = { change, amount ->
                                                change.consume()
                                                dragAcc += amount
                                                val ci = curDragIdx
                                                if (dragAcc >= stepPx && ci < maxIdx.value) {
                                                    controller.moveInQueue(ci, ci + 1)
                                                    dragAcc -= stepPx
                                                } else if (dragAcc <= -stepPx && ci > minIdx.value) {
                                                    controller.moveInQueue(ci, ci - 1)
                                                    dragAcc += stepPx
                                                }
                                            }
                                        )
                                    }
                                    .padding(end = 12.dp, top = 8.dp, bottom = 8.dp)
                            )
                            TrackArtwork(track = track, controller = controller, size = 40.dp, decodePx = 128, showObi = false)
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(track.title, color = HiFiColors.TextPrimary, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(track.artist, color = HiFiColors.TextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(onClick = { controller.removeFromQueue(origIdx) }) {
                                Icon(Icons.Outlined.Close, "Remove", tint = HiFiColors.TextMuted, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

// ════════════════════════════════════════════════════════════════════════════
// Tab 5: DAC Hardware, DSP Telemetry & Diagnostic Log
// ════════════════════════════════════════════════════════════════════════════

@Composable
private fun DacHardwareTabContent(
    uiState: PlayerUiState,
    controller: PlayerController
) {
    val conn = uiState.connectionState
    val stats by controller.liveEngineStats.collectAsStateWithLifecycle()

    val dacMetrics = rememberKairoWindowMetrics()
    val topInset = LocalKairoTopBarInset.current
    val dacHPad = if (dacMetrics.isNarrowPhone) 12.dp else 16.dp
    val cardShape = RoundedCornerShape(KairoRadii.Card)
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = dacMetrics.contentMaxWidth)
            .fillMaxHeight()
            .verticalScroll(rememberScrollState())
            .padding(start = dacHPad, end = dacHPad, top = topInset + 10.dp, bottom = 168.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Estado de salida actual (Audio & Hardware exclusivamente)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .kairoMaterialSurface(
                    shape = cardShape,
                    baseColor = HiFiColors.Surface,
                    accentTint = if (uiState.isDacConnected) HiFiColors.AccentBitPerfect else HiFiColors.AccentPcm,
                    borderColor = if (uiState.isDacConnected) HiFiColors.AccentBitPerfect.copy(alpha = 0.45f)
                    else HiFiColors.AccentPcm.copy(alpha = 0.4f)
                )
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                when (conn) {
                    is DacConnectionState.Connected -> {
                        val info = conn.info
                        val caps = info.uac2Capabilities
                        Text(AppI18n.tr("dac_usb_exclusive"), color = HiFiColors.AccentBitPerfect, fontFamily = KairoMonoFont, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(info.productName, color = HiFiColors.TextPrimary, fontFamily = KairoUiFont, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Text("${info.manufacturerName} · ${info.formattedVidPid} · ${info.uacVersionString}", color = HiFiColors.TextSecondary, fontFamily = KairoUiFont, fontSize = 12.sp)
                        Spacer(modifier = Modifier.height(12.dp))
                        if (caps != null) {
                            TelemetryRow("Max Rate", caps.formattedMaxSampleRate)
                            TelemetryRow("Max Depth", "${caps.maxBitDepth}-bit / ${caps.maxChannels}ch")
                            TelemetryRow("DSD Native Raw", if (caps.supportsDsd) "SUPPORTED (DSD_U32_BE)" else "DoP v1.1")
                            TelemetryRow("Rates (kHz)", caps.allSampleRates.joinToString(" · ") { Uac2Capabilities.formatSampleRate(it).replace(" kHz", "") })
                        }
                    }
                    else -> {
                        Text(uiState.systemOutput.badge, color = HiFiColors.AccentPcm, fontFamily = KairoMonoFont, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(uiState.systemOutput.deviceName, color = HiFiColors.TextPrimary, fontFamily = KairoUiFont, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Text(AppI18n.tr("dac_connect_hint"), color = HiFiColors.TextSecondary, fontFamily = KairoUiFont, fontSize = 12.sp)
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { controller.rescanUsb() },
                        shape = RoundedCornerShape(KairoRadii.Control),
                        border = BorderStroke(1.dp, HiFiColors.BorderSubtle)
                    ) {
                        Icon(Icons.Outlined.Refresh, null, tint = HiFiColors.TextPrimary, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(AppI18n.tr("dac_scan_usb"), fontFamily = KairoMonoFont, fontSize = 11.sp, color = HiFiColors.TextPrimary)
                    }
                    if (uiState.isDacConnected) {
                        OutlinedButton(
                            onClick = {
                                if (stats.testToneActive) controller.stopPlayback() else controller.startTestTone()
                            },
                            shape = RoundedCornerShape(KairoRadii.Control),
                            border = BorderStroke(1.dp, HiFiColors.AccentPcm.copy(alpha = 0.5f))
                        ) {
                            Icon(Icons.Outlined.GraphicEq, null, tint = HiFiColors.AccentPcm, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                if (stats.testToneActive) "STOP 440 Hz" else "TEST 440 Hz",
                                fontFamily = KairoMonoFont,
                                fontSize = 11.sp,
                                color = HiFiColors.AccentPcm
                            )
                        }
                    }
                }
            }
        }

        // Telemetría viva del motor USB isócrono
        if (stats.running) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .kairoMaterialSurface(
                        shape = cardShape,
                        baseColor = HiFiColors.Surface,
                        accentTint = HiFiColors.AccentBitPerfect,
                        borderColor = HiFiColors.BorderSubtle
                    )
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(AppI18n.tr("dac_live_engine"), color = HiFiColors.TextSecondary, fontFamily = KairoMonoFont, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(10.dp))
                    LinearProgressIndicator(
                        progress = { stats.bufferFillRatio.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                        color = HiFiColors.AccentBitPerfect,
                        trackColor = HiFiColors.SurfaceElevated
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    TelemetryRow("RingBuffer", "${(stats.bufferFillRatio * 100f).toInt()}%")
                    TelemetryRow("USB Endpoint", "IF#${stats.activeInterface} alt=${stats.activeAltSetting} EP 0x${String.format("%02X", stats.endpointAddress)}")
                    TelemetryRow("DAC Clock (FB)", "${stats.feedbackRateHz} Hz")
                    TelemetryRow("URBs / XRuns", "${stats.urbsCompleted} / ${stats.underrunEvents}")
                }
            }
        }

        // Tope seguro de volumen al conectar USB DAC
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .kairoMaterialSurface(
                    shape = cardShape,
                    baseColor = HiFiColors.Surface,
                    accentTint = HiFiColors.AccentNowPlaying,
                    borderColor = HiFiColors.BorderSubtle
                )
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("TOPE SEGURO USB DAC (${uiState.safeVolumeCapPct}%)", color = HiFiColors.AccentNowPlaying, fontFamily = KairoMonoFont, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Text("Limita el volumen al conectar un DAC para proteger audífonos e IEMs.", color = HiFiColors.TextSecondary, fontFamily = KairoUiFont, fontSize = 11.sp)
                    }
                    Switch(
                        checked = uiState.safeVolumeCapEnabled,
                        onCheckedChange = { controller.setSafeVolumeCap(it, uiState.safeVolumeCapPct) }
                    )
                }
                if (uiState.safeVolumeCapEnabled) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(35, 50, 65, 80).forEach { pct ->
                            val sel = uiState.safeVolumeCapPct == pct
                            Box(
                                modifier = Modifier.clip(CircleShape).background(if (sel) HiFiColors.AccentNowPlaying else HiFiColors.SurfaceElevated).clickable { controller.setSafeVolumeCap(true, pct) }.padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text("$pct%", color = if (sel) HiFiColors.AccentOnFill else HiFiColors.TextSecondary, fontFamily = KairoMonoFont, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        // Android 14+ Hybrid USB Bit-Perfect Card (Opt-in alongside usbdevfs)
        HybridUsbApi34Card(uiState = uiState, controller = controller)
    }
    }
}

@Composable
private fun KairoSettingsSheet(
    uiState: PlayerUiState,
    controller: PlayerController,
    onDismiss: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.86f)
            .padding(horizontal = 16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = AppI18n.tr("settings_title"),
                    color = HiFiColors.TextPrimary,
                    fontFamily = KairoActiveFont,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = AppI18n.tr("settings_sub"),
                    color = HiFiColors.TextSecondary,
                    fontFamily = KairoUiFont,
                    fontSize = 11.5.sp
                )
            }
            IconButton(onClick = onDismiss) {
                Icon(Icons.Outlined.Close, contentDescription = AppI18n.tr("common_close"), tint = HiFiColors.TextPrimary)
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Actualizaciones de la app (separado en Ajustes)
            AppUpdateCard(uiState = uiState, controller = controller)

            // 2. Idioma instantáneo (EN / ES / PT / FR)
            AppLanguageSettingsCard()

            // 3. Escucha prolongada, estilo de letras, bandas Obi, acento dinámico OKLCH y tutorial
            LongListeningControlsCard(uiState = uiState, controller = controller)

            // 4. Bot de Telegram (control remoto por comandos y notificaciones — intacto)
            com.hifi.dacplayer.telegram.TelegramBotCard(
                onToast = { msg -> controller.showToast(msg) }
            )

            // 5. Last.fm Scrobbling
            LastFmScrobblerCard(uiState = uiState, controller = controller)

            // 6. Log de diagnóstico
            CopyDiagnosticLogButton()
        }
    }
}

@Composable
private fun AppLanguageSettingsCard() {
    val context = androidx.compose.ui.platform.LocalContext.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .kairoMaterialSurface(
                shape = RoundedCornerShape(KairoRadii.Card),
                baseColor = HiFiColors.Surface,
                accentTint = HiFiColors.AccentNowPlaying,
                borderColor = HiFiColors.BorderSubtle
            )
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = AppI18n.tr("lang_title"),
                color = HiFiColors.AccentNowPlaying,
                fontFamily = KairoMonoFont,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = AppI18n.tr("lang_sub"),
                color = HiFiColors.TextSecondary,
                fontFamily = KairoUiFont,
                fontSize = 11.sp
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AppLanguage.entries.forEach { lang ->
                    val active = AppI18n.currentLang == lang
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(KairoRadii.Control))
                            .background(if (active) HiFiColors.AccentNowPlaying else HiFiColors.SurfaceElevated)
                            .border(1.dp, if (active) HiFiColors.AccentNowPlaying else HiFiColors.BorderSubtle, RoundedCornerShape(KairoRadii.Control))
                            .clickable { AppI18n.setLanguage(context, lang) }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = lang.label,
                            color = if (active) HiFiColors.AccentOnFill else HiFiColors.TextSecondary,
                            fontFamily = KairoUiFont,
                            fontSize = 11.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HybridUsbApi34Card(uiState: PlayerUiState, controller: PlayerController) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .kairoMaterialSurface(
                shape = RoundedCornerShape(KairoRadii.Card),
                baseColor = HiFiColors.Surface,
                accentTint = if (uiState.hybridUsbApi34Enabled) HiFiColors.AccentBitPerfect else HiFiColors.AccentNowPlaying,
                borderColor = if (uiState.hybridUsbApi34Enabled) HiFiColors.AccentBitPerfect.copy(alpha = 0.45f)
                else HiFiColors.BorderSubtle
            )
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "USB HÍBRIDO (ANDROID 14+ API 34)",
                        color = HiFiColors.AccentBitPerfect,
                        fontFamily = KairoMonoFont,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Opt-in MIXER_BEHAVIOR_BIT_PERFECT para convivir con notificaciones. usbdevfs sigue activo para DSD nativo.",
                        color = HiFiColors.TextSecondary,
                        fontFamily = KairoUiFont,
                        fontSize = 11.sp
                    )
                }
                Switch(
                    checked = uiState.hybridUsbApi34Enabled,
                    onCheckedChange = { controller.setHybridUsbApi34Enabled(it) }
                )
            }
            if (uiState.hybridUsbApi34Detail.isNotBlank()) {
                Text(
                    uiState.hybridUsbApi34Detail,
                    color = if (uiState.hybridUsbApi34Supported) HiFiColors.AccentBitPerfect else HiFiColors.TextSecondary,
                    fontFamily = KairoUiFont,
                    fontSize = 11.sp
                )
            }
            OutlinedButton(
                onClick = { controller.probeHybridUsbApi34() },
                shape = RoundedCornerShape(KairoRadii.Control),
                border = BorderStroke(1.dp, HiFiColors.BorderSubtle)
            ) {
                Text("COMPROBAR SOPORTE API 34+", fontFamily = KairoMonoFont, fontSize = 10.sp, color = HiFiColors.TextPrimary)
            }
        }
    }
}

@Composable
private fun AppUpdateCard(uiState: PlayerUiState, controller: PlayerController) {
    val upd = uiState.updateState
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .kairoMaterialSurface(
                shape = RoundedCornerShape(KairoRadii.Card),
                baseColor = HiFiColors.Surface,
                accentTint = HiFiColors.AccentNowPlaying,
                borderColor = if (upd.hasUpdate) HiFiColors.AccentNowPlaying.copy(alpha = 0.6f) else HiFiColors.BorderSubtle
            )
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "ACTUALIZACIONES DE KAIRO",
                    color = HiFiColors.AccentNowPlaying,
                    fontFamily = KairoMonoFont,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "v${upd.currentVersion}",
                    color = HiFiColors.TextSecondary,
                    fontFamily = KairoMonoFont,
                    fontSize = 11.sp
                )
            }
            Text(
                upd.error.ifBlank { upd.statusMessage },
                color = if (upd.error.isNotBlank()) HiFiColors.AccentErrorInk else HiFiColors.TextSecondary,
                fontFamily = KairoUiFont,
                fontSize = 11.5.sp
            )
            if (upd.expectedSha256.isNotBlank()) {
                Text(
                    "SHA-256: ${upd.expectedSha256.take(16)}…",
                    color = HiFiColors.TextMuted,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp
                )
            }
            if (upd.downloading) {
                LinearProgressIndicator(
                    progress = { upd.downloadProgress.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                    color = HiFiColors.AccentNowPlaying,
                    trackColor = HiFiColors.SurfaceElevated
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { controller.checkForAppUpdate() },
                    enabled = !upd.checking && !upd.downloading,
                    shape = RoundedCornerShape(KairoRadii.Control),
                    border = BorderStroke(1.dp, HiFiColors.BorderSubtle)
                ) {
                    Text(
                        if (upd.checking) "BUSCANDO…" else "BUSCAR ACTUALIZACIÓN",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        color = HiFiColors.TextPrimary
                    )
                }
                if (upd.hasUpdate || upd.downloadedFilePath.isNotBlank()) {
                    Button(
                        onClick = { controller.downloadAndInstallUpdate() },
                        enabled = !upd.downloading,
                        shape = RoundedCornerShape(KairoRadii.Control),
                        colors = ButtonDefaults.buttonColors(containerColor = HiFiColors.AccentNowPlaying)
                    ) {
                        Text(
                            if (upd.downloadedFilePath.isNotBlank()) "INSTALAR APK" else "ACTUALIZAR A v${upd.latestVersion}",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            color = HiFiColors.AccentOnFill
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LongListeningControlsCard(uiState: PlayerUiState, controller: PlayerController) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .kairoMaterialSurface(
                shape = RoundedCornerShape(KairoRadii.Card),
                baseColor = HiFiColors.Surface,
                accentTint = HiFiColors.AccentNowPlaying,
                borderColor = HiFiColors.BorderSubtle
            )
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(AppI18n.tr("sleep_hdr"), color = HiFiColors.AccentNowPlaying, fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    val subtitle = when {
                        uiState.sleepTimerEndOfTrack -> AppI18n.tr("sleep_end_track_status")
                        uiState.sleepTimerRemainingSec > 0 -> AppI18n.trf("sleep_in_min", (uiState.sleepTimerRemainingSec + 59) / 60)
                        else -> AppI18n.tr("sleep_idle")
                    }
                    Text(subtitle, color = HiFiColors.TextSecondary, fontSize = 11.sp)
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(0 to AppI18n.tr("common_off"), 15 to "15m", 30 to "30m", 45 to "45m", 60 to "60m", -1 to AppI18n.tr("sleep_end_track_chip")).forEach { (mins, label) ->
                    val active = (mins == -1 && uiState.sleepTimerEndOfTrack) ||
                        (mins == 0 && !uiState.sleepTimerEndOfTrack && uiState.sleepTimerRemainingSec <= 0)
                    Surface(
                        onClick = { controller.setSleepTimer(mins) },
                        color = if (active) HiFiColors.AccentNowPlaying else HiFiColors.SurfaceElevated,
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, if (active) HiFiColors.AccentNowPlaying else HiFiColors.BorderSubtle)
                    ) {
                        Text(
                            text = label,
                            color = if (active) HiFiColors.AccentOnFill else HiFiColors.TextPrimary,
                            fontFamily = KairoMonoFont,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(AppI18n.tr("smart_rewind_title"), color = HiFiColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text(AppI18n.tr("smart_rewind_sub"), color = HiFiColors.TextSecondary, fontSize = 10.sp)
                }
                Switch(
                    checked = uiState.smartRewindEnabled,
                    onCheckedChange = { controller.setSmartRewindEnabled(it) }
                )
            }
            HorizontalDivider(color = HiFiColors.BorderSubtle)
            Text(AppI18n.tr("visual_hdr"), color = HiFiColors.AccentNowPlaying, fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(AppI18n.tr("lyrics_style_title"), color = HiFiColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text(AppI18n.tr("lyrics_style_sub"), color = HiFiColors.TextSecondary, fontSize = 10.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("dynamic" to AppI18n.tr("lyrics_style_dynamic"), "basic" to AppI18n.tr("lyrics_style_basic")).forEach { (key, lbl) ->
                        val active = uiState.lyricsStyle == key
                        Surface(
                            onClick = { controller.setLyricsStyle(key) },
                            color = if (active) HiFiColors.AccentNowPlaying else HiFiColors.SurfaceElevated,
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, if (active) HiFiColors.AccentNowPlaying else HiFiColors.BorderSubtle)
                        ) {
                            Text(
                                text = lbl,
                                color = if (active) HiFiColors.AccentOnFill else HiFiColors.TextPrimary,
                                fontFamily = KairoMonoFont,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(AppI18n.tr("obi_title"), color = HiFiColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text(AppI18n.tr("obi_sub"), color = HiFiColors.TextSecondary, fontSize = 10.5.sp)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        "masters" to AppI18n.tr("obi_mode_masters"),
                        "all" to AppI18n.tr("obi_mode_all"),
                        "off" to AppI18n.tr("obi_mode_off")
                    ).forEach { (key, lbl) ->
                        val active = uiState.obiMode == key
                        Surface(
                            onClick = { controller.setObiMode(key) },
                            color = if (active) HiFiColors.AccentNowPlaying else HiFiColors.SurfaceElevated,
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(1.dp, if (active) HiFiColors.AccentNowPlaying else HiFiColors.BorderSubtle),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = lbl.uppercase(),
                                color = if (active) HiFiColors.AccentOnFill else HiFiColors.TextSecondary,
                                fontFamily = KairoMonoFont,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 7.dp),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(AppI18n.tr("dyn_accent_title"), color = HiFiColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text(AppI18n.tr("dyn_accent_sub"), color = HiFiColors.TextSecondary, fontSize = 10.5.sp)
                }
                Switch(
                    checked = uiState.dynamicAccentEnabled,
                    onCheckedChange = { controller.setDynamicAccentEnabled(it) }
                )
            }
            OutlinedButton(
                onClick = { controller.reopenOnboarding() },
                border = BorderStroke(1.dp, HiFiColors.BorderSubtle),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(AppI18n.tr("view_onboarding"), fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = HiFiColors.TextSecondary)
            }
        }
    }
}

@Composable
private fun OnboardingTutorialDialog(onFinish: () -> Unit) {
    val steps = listOf(
        Triple(AppI18n.tr("ob_step1_tag"), AppI18n.tr("ob_step1_title"), AppI18n.tr("ob_step1_desc")) to Icons.Rounded.GraphicEq,
        Triple(AppI18n.tr("ob_step2_tag"), AppI18n.tr("ob_step2_title"), AppI18n.tr("ob_step2_desc")) to Icons.Rounded.LibraryMusic,
        Triple(AppI18n.tr("ob_step3_tag"), AppI18n.tr("ob_step3_title"), AppI18n.tr("ob_step3_desc")) to Icons.Rounded.Radio,
        Triple(AppI18n.tr("ob_step4_tag"), AppI18n.tr("ob_step4_title"), AppI18n.tr("ob_step4_desc")) to Icons.Rounded.Palette,
        Triple(AppI18n.tr("ob_step5_tag"), AppI18n.tr("ob_step5_title"), AppI18n.tr("ob_step5_desc")) to Icons.Rounded.Devices,
        Triple(AppI18n.tr("ob_step6_tag"), AppI18n.tr("ob_step6_title"), AppI18n.tr("ob_step6_desc")) to Icons.Rounded.Dns,
        Triple(AppI18n.tr("ob_step7_tag"), AppI18n.tr("ob_step7_title"), AppI18n.tr("ob_step7_desc")) to Icons.Rounded.AutoAwesome
    )
    var stepIndex by remember { mutableIntStateOf(0) }
    val (meta, stepIcon) = steps[stepIndex]
    val (tag, title, desc) = meta

    AlertDialog(
        onDismissRequest = onFinish,
        containerColor = HiFiColors.SurfaceElevated,
        shape = RoundedCornerShape(KairoRadii.Dialog),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(tag, color = HiFiColors.AccentNowPlaying, fontFamily = KairoMonoFont, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Text(
                        AppI18n.tr("common_skip"),
                        color = HiFiColors.TextSecondary,
                        fontFamily = KairoMonoFont,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { onFinish() }.padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(HiFiColors.AccentNowPlaying.copy(alpha = 0.18f))
                            .border(1.dp, HiFiColors.AccentNowPlaying.copy(alpha = 0.45f), RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(stepIcon, contentDescription = null, tint = HiFiColors.AccentNowPlaying, modifier = Modifier.size(20.dp))
                    }
                    Text(
                        text = title,
                        color = HiFiColors.TextPrimary,
                        fontFamily = KairoActiveFont,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 20.sp,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(desc, color = HiFiColors.TextSecondary, fontSize = 13.sp, lineHeight = 19.sp)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    steps.indices.forEach { i ->
                        Box(
                            modifier = Modifier
                                .width(if (i == stepIndex) 20.dp else 7.dp)
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(if (i == stepIndex) HiFiColors.AccentNowPlaying else HiFiColors.BorderStrong)
                                .clickable { stepIndex = i }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (stepIndex < steps.lastIndex) stepIndex++ else onFinish()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = HiFiColors.AccentNowPlaying,
                    contentColor = HiFiColors.AccentOnFill
                ),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(
                    if (stepIndex == steps.lastIndex) AppI18n.tr("common_start") else AppI18n.tr("common_next"),
                    fontFamily = KairoMonoFont,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            if (stepIndex > 0) {
                TextButton(onClick = { stepIndex-- }) {
                    Text(AppI18n.tr("common_back"), color = HiFiColors.TextSecondary, fontFamily = KairoMonoFont, fontSize = 11.sp)
                }
            }
        }
    )
}

@Composable
private fun LastFmScrobblerCard(uiState: PlayerUiState, controller: PlayerController) {
    val lfm = uiState.lastFmStatus
    var apiKey by remember(lfm.apiKey) { mutableStateOf(lfm.apiKey) }
    var apiSecret by remember { mutableStateOf("") }
    var username by remember(lfm.username) { mutableStateOf(lfm.username) }
    var password by remember { mutableStateOf("") }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .kairoMaterialSurface(
                shape = RoundedCornerShape(KairoRadii.Card),
                baseColor = HiFiColors.Surface,
                accentTint = if (lfm.authenticated && lfm.enabled) HiFiColors.AccentBitPerfect else HiFiColors.AccentNowPlaying,
                borderColor = if (lfm.authenticated && lfm.enabled) HiFiColors.AccentBitPerfect.copy(alpha = 0.4f) else HiFiColors.BorderSubtle
            )
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(AppI18n.tr("lastfm_hdr"), color = HiFiColors.AccentNowPlaying, fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text(
                        text = if (lfm.authenticated) AppI18n.trf("lastfm_connected_as", lfm.username, lfm.scrobbledCount) else AppI18n.tr("lastfm_connect_sub"),
                        color = HiFiColors.TextSecondary,
                        fontSize = 12.sp
                    )
                }
                if (lfm.authenticated) {
                    TextButton(onClick = { controller.setLastFmEnabled(!lfm.enabled) }) {
                        Text(if (lfm.enabled) "ON" else "OFF", color = if (lfm.enabled) HiFiColors.AccentBitPerfect else HiFiColors.TextMuted, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                    }
                }
            }
            OutlinedTextField(value = apiKey, onValueChange = { apiKey = it }, placeholder = { Text("Last.fm API Key", fontSize = 12.sp) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = apiSecret, onValueChange = { apiSecret = it }, placeholder = { Text("Last.fm API Secret", fontSize = 12.sp) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = username, onValueChange = { username = it }, placeholder = { Text(AppI18n.tr("lastfm_user_hint"), fontSize = 12.sp) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = password, onValueChange = { password = it }, placeholder = { Text(AppI18n.tr("lastfm_pass_hint"), fontSize = 12.sp) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Button(
                onClick = { controller.authenticateLastFm(apiKey.trim(), apiSecret.trim(), username.trim(), password) },
                colors = ButtonDefaults.buttonColors(containerColor = HiFiColors.AccentNowPlaying, contentColor = HiFiColors.AccentOnFill),
                shape = RoundedCornerShape(KairoRadii.Control),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(AppI18n.tr("lastfm_connect"), fontFamily = KairoMonoFont, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

// ════════════════════════════════════════════════════════════════════════════
// Mini-Reproductor flotante KAIRO + Barra de navegación inferior
// ════════════════════════════════════════════════════════════════════════════

@Composable
private fun KairoFloatingMiniPlayer(
    uiState: PlayerUiState,
    controller: PlayerController,
    parallaxState: State<Offset>,
    onExpand: () -> Unit,
    onOpenQueue: () -> Unit
) {
    val isRemote = uiState.isControllingRemote
    val snap = uiState.remoteSnapshot
    val track = uiState.currentTrack
    val dsd = uiState.dsdStatus
    val activeIsoTrack = uiState.sacdAlbum?.tracks?.getOrNull(uiState.sacdAlbum.activeTrackIndex)

    val isPlayingNow = if (isRemote) snap?.isPlaying == true else dsd.isPlaying
    val isLiveRadio = !isRemote && uiState.isLiveRadio
    val activeRadio = uiState.activeRadioStation
    val title = when {
        isRemote -> snap?.title?.ifBlank { uiState.activeRemotePeer?.deviceName } ?: "HiFi Connect"
        isLiveRadio -> activeRadio?.name?.ifBlank { track?.title } ?: track?.title ?: "Radio en vivo"
        else -> activeIsoTrack?.title ?: track?.title ?: AppI18n.tr("np_not_playing")
    }
    val subtitle = when {
        isRemote -> "CONNECT · ${uiState.activeRemotePeer?.deviceName ?: "PC"} · ${snap?.artist.orEmpty()}"
        isLiveRadio -> buildString {
            if (!activeRadio?.country.isNullOrBlank()) append(activeRadio!!.country)
            if (!activeRadio?.codec.isNullOrBlank()) {
                if (isNotEmpty()) append(" · ")
                append(activeRadio!!.codec.uppercase(java.util.Locale.US))
                if (activeRadio.bitrate > 0) append(" ${activeRadio.bitrate}k")
            }
        }.ifBlank { track?.artist?.ifBlank { "Radio en vivo" } ?: "Radio en vivo" }
        activeIsoTrack != null -> uiState.sacdAlbum?.albumArtist?.ifBlank { "SACD ISO" } ?: "SACD ISO"
        track != null -> track.artist
        uiState.isDacConnected -> "USB DAC Ready"
        uiState.systemOutput.deviceName == "Phone Speaker" -> AppI18n.tr("output_phone_speaker")
        else -> uiState.systemOutput.deviceName
    }
    val localPosSec by controller.playbackPositionSec.collectAsStateWithLifecycle()
    val liveProgress = when {
        isRemote -> if ((snap?.durationMs ?: 0L) > 0L) ((snap?.positionMs ?: 0L).toFloat() / snap!!.durationMs.toFloat()).coerceIn(0f, 1f) else 0f
        dsd.durationSeconds > 0.0 -> (localPosSec / dsd.durationSeconds).toFloat().coerceIn(0f, 1f)
        else -> 0f
    }

    val view = androidx.compose.ui.platform.LocalView.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val design = KairoDesignStore.config
    val miniCfg = design.miniPlayerSection
    val isCompactLayout = miniCfg.layoutStyle == "compact"
    val showChipsRow = !isCompactLayout && !isLiveRadio && !isRemote && (track != null || dsd.isActive) && (
        miniCfg.layoutStyle == "telemetry" || miniCfg.showChipFormat || miniCfg.showChipBitDepth || miniCfg.showChipSampleRate || miniCfg.showChipDac
    )
    val formatChipText = when {
        dsd.isActive && dsd.container.isNotBlank() -> dsd.container.uppercase(java.util.Locale.US)
        track != null && track.extension.isNotBlank() -> track.extension.uppercase(java.util.Locale.US)
        else -> null
    }
    val bitDepthChipText = when {
        dsd.isActive && dsd.nativeDsd -> "1-bit"
        dsd.isActive && dsd.pcmBitsPerSample > 0 -> "${dsd.pcmBitsPerSample}-bit"
        else -> null
    }
    val sampleRateChipText = when {
        dsd.isActive && dsd.nativeDsd && dsd.dsdLabel.isNotBlank() -> dsd.dsdLabel
        dsd.isActive && dsd.pcmSampleRate > 0 -> Uac2Capabilities.formatSampleRate(dsd.pcmSampleRate)
        track != null && track.sampleRate > 0 -> Uac2Capabilities.formatSampleRate(track.sampleRate)
        else -> null
    }
    val dacChipText = if (uiState.isDacConnected && !uiState.usingSystemOutput) "USB DAC" else "INT"
    val pillShape = RoundedCornerShape(if (design.isStudio) KairoRadii.Card else 24.dp)
    val dynAccent = HiFiColors.AccentNowPlaying
    val playCorner by animateDpAsState(
        targetValue = when {
            design.isStudio || design.npPlayStyle == "block" -> KairoRadii.Control
            design.npPlayStyle == "circle" -> 20.dp
            else -> if (isPlayingNow) 12.dp else 20.dp
        },
        animationSpec = KairoMotionTokens.snappyDp(),
        label = "miniPlayCorner"
    )
    // Solo agenda el Choreographer cuando realmente suena radio en vivo (GPU-7)
    val liveDotAlpha = if (isLiveRadio) {
        val pulseInf = rememberInfiniteTransition(label = "miniLivePulse")
        pulseInf.animateFloat(
            initialValue = 0.4f, targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(750, easing = FastOutSlowInEasing), androidx.compose.animation.core.RepeatMode.Reverse),
            label = "miniLiveAlpha"
        ).value
    } else 1f
    val radioFavUrl = if (isLiveRadio) uiState.activeRadioStation?.favicon.orEmpty() else ""
    val radioFavicon by androidx.compose.runtime.produceState<android.graphics.Bitmap?>(
        initialValue = if (radioFavUrl.isNotBlank()) controller.getCachedRadioFavicon(radioFavUrl) else null,
        key1 = radioFavUrl
    ) {
        value = if (radioFavUrl.isNotBlank()) controller.getCachedRadioFavicon(radioFavUrl) else null
        if (radioFavUrl.isNotBlank() && value == null) {
            value = controller.loadRadioFavicon(radioFavUrl)
        }
    }

    val miniPScale = if (design.npParallaxEnabled) design.npParallaxStrength else 0f
    CustomizableSection(
        sectionTitle = "Mini-Player",
        sectionSubtitle = "Mantén presionado para personalizar en vivo",
        onClick = onExpand,
        onReset = { KairoDesignStore.resetMiniPlayerSection(ctx) },
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 3.dp)
            .graphicsLayer {
                if (miniPScale > 0f) {
                    val p = parallaxState.value
                    translationX = -p.x * 2.5.dp.toPx() * miniPScale
                    translationY = -p.y * 1.2.dp.toPx() * miniPScale
                }
            },
        menuContent = { _ ->
            MiniPlayerCustomizerMenu(
                cfg = miniCfg,
                onUpdate = { transform ->
                    KairoDesignStore.updateMiniPlayerSection(ctx, transform)
                }
            )
        }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(14.dp, pillShape, clip = false)
                .kairoMaterialSurface(
                    shape = pillShape,
                    baseColor = HiFiColors.MiniPlayerBg,
                    accentTint = dynAccent,
                    elevated = true,
                    borderColor = if (uiState.isDacConnected && !uiState.usingSystemOutput) HiFiColors.AccentBitPerfect.copy(alpha = 0.48f) else HiFiColors.BorderSubtle,
                    useLiveBackdropBlur = true
                )
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = 10.dp,
                            end = 6.dp,
                            top = if (isCompactLayout) 5.dp else 6.dp,
                            bottom = if ((!isLiveRadio && miniCfg.showSeekbar) || showChipsRow) 2.dp else if (isCompactLayout) 5.dp else 6.dp
                        ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AnimatedContent(
                        targetState = if (isLiveRadio) "rad_${uiState.activeRadioStation?.uuid}" else if (isRemote) "rem_${snap?.title}" else (track?.id ?: "none"),
                        transitionSpec = { fadeIn(KairoMotionTokens.FadeIn) togetherWith fadeOut(KairoMotionTokens.FadeOut) },
                        label = "miniArtFade"
                    ) { _ ->
                        if (isLiveRadio) {
                            Box(
                                modifier = Modifier
                                    .size(if (isCompactLayout) 38.dp else 42.dp)
                                    .clip(RoundedCornerShape(KairoRadii.Artwork))
                                    .background(HiFiColors.SurfaceElevated)
                                    .border(1.dp, HiFiColors.BorderSubtle, RoundedCornerShape(KairoRadii.Artwork)),
                                contentAlignment = Alignment.Center
                            ) {
                                if (radioFavicon != null) {
                                    val rImg = remember(radioFavicon) { radioFavicon!!.asImageBitmap() }
                                    Image(
                                        bitmap = rImg,
                                        contentDescription = title,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize().padding(3.dp)
                                    )
                                } else {
                                    KairoIconView(icon = KairoIcons.Radio, tint = HiFiColors.AccentError, modifier = Modifier.size(22.dp))
                                }
                            }
                        } else if (isRemote && uiState.remoteArtwork != null) {
                            val remoteImg = remember(uiState.remoteArtwork) { uiState.remoteArtwork.asImageBitmap() }
                            Image(
                                bitmap = remoteImg,
                                contentDescription = title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(if (isCompactLayout) 38.dp else 42.dp)
                                    .clip(RoundedCornerShape(KairoRadii.Artwork))
                                    .border(1.dp, HiFiColors.BorderSubtle, RoundedCornerShape(KairoRadii.Artwork))
                            )
                        } else {
                            TrackArtwork(
                                track = track,
                                controller = controller,
                                size = if (isCompactLayout) 38.dp else 42.dp,
                                cornerRadius = KairoRadii.Artwork,
                                decodePx = 128,
                                showObi = false
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    AnimatedContent(
                        targetState = title to subtitle,
                        transitionSpec = { fadeIn(KairoMotionTokens.FadeIn) togetherWith fadeOut(KairoMotionTokens.FadeOut) },
                        modifier = Modifier.weight(1f),
                        label = "miniTitleFade"
                    ) { (t, s) ->
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = t,
                                color = HiFiColors.TextPrimary,
                                fontFamily = KairoActiveFont,
                                fontSize = if (isCompactLayout) 13.sp else 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                if (isLiveRadio) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .graphicsLayer { alpha = liveDotAlpha }
                                            .clip(CircleShape)
                                            .background(HiFiColors.AccentError)
                                    )
                                }
                                Text(
                                    text = if (isLiveRadio) "EN VIVO · $s" else s,
                                    color = when {
                                        isLiveRadio -> HiFiColors.TextSecondary
                                        isRemote -> HiFiColors.AccentBitPerfect
                                        else -> HiFiColors.TextSecondary
                                    },
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Asymmetric connected transport group (Prev | Wide Primary Play Pill | Next)
                    val sideEnabledPrev = isLiveRadio || isRemote || uiState.hasPrevInQueue || uiState.sacdAlbum != null
                    val sideEnabledNext = isLiveRadio || isRemote || uiState.hasNextInQueue || uiState.sacdAlbum != null
                    val prevShape = if (design.isStudio) RoundedCornerShape(KairoRadii.Control) else RoundedCornerShape(topStart = 18.dp, bottomStart = 18.dp, topEnd = 7.dp, bottomEnd = 7.dp)
                    val nextShape = if (design.isStudio) RoundedCornerShape(KairoRadii.Control) else RoundedCornerShape(topStart = 7.dp, bottomStart = 7.dp, topEnd = 18.dp, bottomEnd = 18.dp)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (miniCfg.showPrevNext) {
                            Box(
                                modifier = Modifier
                                    .size(width = 32.dp, height = 36.dp)
                                    .clip(prevShape)
                                    .background(HiFiColors.SurfaceContainer)
                                    .clickable(enabled = sideEnabledPrev) {
                                        KairoHapticTokens.tick(view)
                                        controller.skipPrevious()
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                KairoIconView(
                                    icon = KairoIcons.SkipPrevious,
                                    tint = if (sideEnabledPrev) HiFiColors.TextPrimary else HiFiColors.TextMuted,
                                    contentDescriptionOverride = if (isLiveRadio) "Estación anterior" else "Pista anterior",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .width(if (design.isStudio) 40.dp else 46.dp)
                                .height(38.dp)
                                .clip(RoundedCornerShape(playCorner))
                                .background(dynAccent)
                                .clickable(enabled = isRemote || dsd.isActive || track != null) {
                                    KairoHapticTokens.tick(view)
                                    controller.togglePlayPause()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            KairoIconView(
                                icon = if (isPlayingNow) KairoIcons.Pause else KairoIcons.Play,
                                tint = HiFiColors.AccentOnFill,
                                contentDescriptionOverride = "Reproducir o pausar",
                                modifier = Modifier.size(21.dp)
                            )
                        }

                        if (miniCfg.showPrevNext) {
                            Box(
                                modifier = Modifier
                                    .size(width = 32.dp, height = 36.dp)
                                    .clip(nextShape)
                                    .background(HiFiColors.SurfaceContainer)
                                    .clickable(enabled = sideEnabledNext) {
                                        KairoHapticTokens.tick(view)
                                        controller.skipNext()
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                KairoIconView(
                                    icon = KairoIcons.SkipNext,
                                    tint = if (sideEnabledNext) HiFiColors.TextPrimary else HiFiColors.TextMuted,
                                    contentDescriptionOverride = if (isLiveRadio) "Siguiente estación" else "Siguiente pista",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    if (miniCfg.showQueue) {
                        Spacer(modifier = Modifier.width(2.dp))
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .clickable {
                                    KairoHapticTokens.tick(view)
                                    onOpenQueue()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            KairoIconView(
                                icon = KairoIcons.Queue,
                                tint = HiFiColors.TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                // Chips técnicos modulares configurables por pulsación larga
                AnimatedVisibility(
                    visible = showChipsRow && miniCfg.layoutStyle != "compact",
                    enter = fadeIn(KairoMotionTokens.FadeIn) + expandVertically(KairoMotionTokens.snappySpec()),
                    exit = fadeOut(KairoMotionTokens.FadeOut) + shrinkVertically(KairoMotionTokens.snappySpec())
                ) {
                    MiniPlayerTechChipsRow(
                        cfg = miniCfg,
                        formatText = formatChipText,
                        bitDepthText = bitDepthChipText,
                        sampleRateText = sampleRateChipText,
                        dacLabel = dacChipText,
                        isDsd = dsd.isActive && dsd.nativeDsd,
                        isBitPerfect = uiState.isDacConnected && !uiState.usingSystemOutput,
                        modifier = Modifier.padding(
                            start = 12.dp,
                            end = 12.dp,
                            top = 2.dp,
                            bottom = if (!isLiveRadio && miniCfg.showSeekbar) 1.dp else 6.dp
                        )
                    )
                }

                // Barra de progreso interactiva (toca o arrastra para adelantar/retroceder; oculta en Radio)
                AnimatedVisibility(
                    visible = !isLiveRadio && miniCfg.showSeekbar,
                    enter = fadeIn(KairoMotionTokens.FadeIn) + expandVertically(KairoMotionTokens.snappySpec()),
                    exit = fadeOut(KairoMotionTokens.FadeOut) + shrinkVertically(KairoMotionTokens.snappySpec())
                ) {
                    MiniPlayerProgressBar(
                        controller = controller,
                        isRemote = isRemote,
                        remotePosMs = snap?.positionMs ?: 0L,
                        remoteDurMs = snap?.durationMs ?: 0L,
                        localDurationSec = dsd.durationSeconds,
                        accentColor = if (isRemote) HiFiColors.AccentBitPerfect else dynAccent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniPlayerProgressBar(
    controller: PlayerController,
    isRemote: Boolean,
    remotePosMs: Long,
    remoteDurMs: Long,
    localDurationSec: Double,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val localPosSec by controller.playbackPositionSec.collectAsStateWithLifecycle()
    val totalDurSec = if (isRemote) (remoteDurMs / 1000.0).coerceAtLeast(0.0) else localDurationSec.coerceAtLeast(0.0)
    val liveProgress = if (isRemote) {
        if (remoteDurMs > 0L) (remotePosMs.toFloat() / remoteDurMs.toFloat()).coerceIn(0f, 1f) else 0f
    } else if (localDurationSec > 0.0) {
        (localPosSec / localDurationSec).toFloat().coerceIn(0f, 1f)
    } else 0f

    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFrac by remember { mutableFloatStateOf(0f) }
    val displayProgress = if (isScrubbing) scrubFrac else liveProgress
    val canSeek = totalDurSec > 0.0

    Box(
        modifier = modifier
            .height(22.dp)
            .pointerInput(canSeek, totalDurSec) {
                if (!canSeek) return@pointerInput
                detectTapGestures { offset ->
                    val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                    controller.seekTo(frac * totalDurSec)
                }
            }
            .pointerInput(canSeek, totalDurSec) {
                if (!canSeek) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        isScrubbing = true
                        scrubFrac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        scrubFrac = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                    },
                    onDragEnd = {
                        isScrubbing = false
                        controller.seekTo(scrubFrac * totalDurSec)
                    },
                    onDragCancel = { isScrubbing = false }
                )
            },
        contentAlignment = Alignment.CenterStart
    ) {
        val barBaseH = (KairoDesignStore.config.npSeekbarThicknessDp * 0.68f).coerceIn(2.2f, 6.5f)
        LinearProgressIndicator(
            progress = { displayProgress },
            modifier = Modifier
                .fillMaxWidth()
                .height(if (isScrubbing) (barBaseH + 1.5f).dp else barBaseH.dp)
                .clip(CircleShape),
            color = accentColor,
            trackColor = Color.White.copy(alpha = 0.14f)
        )
    }
}

@Composable
private fun KairoBottomNavBar(
    activeTab: LibraryTab,
    isDacConnected: Boolean,
    isEqEnabled: Boolean,
    onSelectTab: (LibraryTab) -> Unit
) {
    val design = KairoDesignStore.config
    val isDocked = design.navBarStyle == "docked"
    val isMinimal = design.navBarStyle == "minimal"
    val capsuleShape = when {
        isDocked -> RoundedCornerShape(0.dp)
        design.cornerRadiusDp <= 4f -> RoundedCornerShape(KairoRadii.Card)
        else -> RoundedCornerShape(28.dp)
    }
    val navBg = when {
        isMinimal -> Color.Transparent
        isDocked -> HiFiColors.Surface
        else -> HiFiColors.SurfaceElevated.copy(alpha = 0.97f)
    }
    val navParallax = LocalKairoParallax.current
    val navPScale = if (design.npParallaxEnabled) design.npParallaxStrength else 0f
    val navMetrics = rememberKairoWindowMetrics()
    val isNarrowNav = navMetrics.isNarrowPhone
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (isDocked) Modifier.background(navBg) else Modifier)
            .navigationBarsPadding()
            .padding(
                horizontal = when {
                    isDocked -> 0.dp
                    isNarrowNav -> 8.dp
                    else -> 14.dp
                },
                vertical = if (isDocked) 0.dp else 5.dp
            ),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    if (!isDocked && !isMinimal && navPScale > 0f) {
                        translationX = -navParallax.value.x * 1.8.dp.toPx() * navPScale
                    }
                }
                .then(if (!isDocked && !isMinimal) Modifier.shadow(14.dp, capsuleShape, clip = false) else Modifier)
                .then(
                    if (isMinimal) Modifier
                    else Modifier.kairoMaterialSurface(
                        shape = capsuleShape,
                        baseColor = navBg,
                        accentTint = HiFiColors.AccentNowPlaying,
                        elevated = true,
                        borderColor = HiFiColors.BorderSubtle,
                        useLiveBackdropBlur = true
                    )
                )
                .padding(horizontal = if (isNarrowNav) 4.dp else 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LibraryTab.entries.forEach { tab ->
                val selected = tab == activeTab
                val pillBg by animateColorAsState(
                    if (selected) HiFiColors.SecondaryContainer else Color.Transparent,
                    tween(180),
                    label = "navPillBg"
                )
                val iconTint by animateColorAsState(
                    when {
                        selected -> HiFiColors.TextOnSecondaryContainer
                        tab == LibraryTab.AUDIO && isDacConnected -> HiFiColors.AccentBitPerfect
                        tab == LibraryTab.AUDIO && isEqEnabled -> HiFiColors.AccentNowPlaying.copy(alpha = 0.72f)
                        else -> HiFiColors.TextMuted
                    },
                    tween(180),
                    label = "navIconTint"
                )
                val iconScale by animateFloatAsState(
                    targetValue = if (selected) 1.06f else 1f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMedium
                    ),
                    label = "navIconScale"
                )
                val slotShape = if (design.cornerRadiusDp <= 4f) RoundedCornerShape(KairoRadii.Control) else CircleShape

                when (design.navLabelMode) {
                    "always" -> {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(slotShape)
                                .background(pillBg)
                                .clickable { onSelectTab(tab) }
                                .padding(horizontal = 2.dp, vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Box(contentAlignment = Alignment.TopEnd) {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = tab.shortLabel,
                                    tint = iconTint,
                                    modifier = Modifier.size(20.dp).scale(iconScale)
                                )
                                if (!selected && tab == LibraryTab.AUDIO && (isDacConnected || isEqEnabled)) {
                                    Box(
                                        modifier = Modifier
                                            .size(5.dp)
                                            .clip(CircleShape)
                                            .background(if (isDacConnected) HiFiColors.AccentBitPerfect else HiFiColors.AccentNowPlaying)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = tab.shortLabel,
                                color = if (selected) HiFiColors.TextOnSecondaryContainer else HiFiColors.TextMuted,
                                fontFamily = KairoUiFont,
                                fontSize = 9.5.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    "icons_only" -> {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(slotShape)
                                .background(pillBg)
                                .clickable { onSelectTab(tab) },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(contentAlignment = Alignment.TopEnd) {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = tab.shortLabel,
                                    tint = iconTint,
                                    modifier = Modifier.size(22.dp).scale(iconScale)
                                )
                                if (!selected && tab == LibraryTab.AUDIO && (isDacConnected || isEqEnabled)) {
                                    Box(
                                        modifier = Modifier
                                            .size(5.dp)
                                            .clip(CircleShape)
                                            .background(if (isDacConnected) HiFiColors.AccentBitPerfect else HiFiColors.AccentNowPlaying)
                                    )
                                }
                            }
                        }
                    }

                    else -> {
                        // active_only: ancho equitativo ponderado para evitar aplastar el 5to destino
                        Row(
                            modifier = Modifier
                                .weight(if (selected) 1.55f else 1f)
                                .heightIn(min = 48.dp)
                                .clip(slotShape)
                                .background(pillBg)
                                .clickable { onSelectTab(tab) }
                                .padding(horizontal = if (isNarrowNav) 4.dp else 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Box(contentAlignment = Alignment.TopEnd) {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = tab.shortLabel,
                                    tint = iconTint,
                                    modifier = Modifier.size(21.dp).scale(iconScale)
                                )
                                if (!selected && tab == LibraryTab.AUDIO && (isDacConnected || isEqEnabled)) {
                                    Box(
                                        modifier = Modifier
                                            .size(5.dp)
                                            .clip(CircleShape)
                                            .background(if (isDacConnected) HiFiColors.AccentBitPerfect else HiFiColors.AccentNowPlaying)
                                    )
                                }
                            }
                            AnimatedVisibility(
                                visible = selected,
                                enter = fadeIn(tween(180)) + expandHorizontally(
                                    spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
                                ),
                                exit = fadeOut(tween(110)) + shrinkHorizontally(tween(150))
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = tab.shortLabel,
                                        color = HiFiColors.TextOnSecondaryContainer,
                                        fontFamily = KairoUiFont,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TabletSideNavRail(
    activeTab: LibraryTab,
    isDacConnected: Boolean,
    isEqEnabled: Boolean,
    expanded: Boolean = false,
    compactHeight: Boolean = false,
    onSelectTab: (LibraryTab) -> Unit
) {
    val design = KairoDesignStore.config
    val railWidth = if (expanded) 174.dp else 80.dp
    val itemHeight = if (compactHeight) 46.dp else 54.dp
    val isFloatingRail = !design.isStudio
    Row(
        modifier = Modifier
            .fillMaxHeight()
            .width(railWidth)
            .statusBarsPadding()
            .navigationBarsPadding()
            .then(if (isFloatingRail) Modifier.padding(start = 10.dp, top = 8.dp, bottom = 8.dp) else Modifier)
            .kairoMaterialSurface(
                shape = RoundedCornerShape(if (isFloatingRail) KairoRadii.Container else 0.dp),
                baseColor = HiFiColors.SurfaceContainerLow,
                accentTint = HiFiColors.AccentNowPlaying,
                borderColor = if (isFloatingRail) Color.Transparent else HiFiColors.BorderSubtle
            )
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = if (isFloatingRail) 8.dp else 0.dp, vertical = if (compactHeight) 8.dp else 12.dp),
            verticalArrangement = Arrangement.spacedBy(if (compactHeight) 2.dp else 4.dp),
            horizontalAlignment = if (expanded) Alignment.Start else Alignment.CenterHorizontally
        ) {
            if (expanded) {
                Text(
                    text = "KAIRO",
                    color = HiFiColors.AccentNowPlaying,
                    fontFamily = KairoMonoFont,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.sp,
                    modifier = Modifier.padding(start = 12.dp, bottom = 10.dp, top = 4.dp)
                )
            }
            LibraryTab.entries.forEach { tab ->
                val selected = tab == activeTab
                val tint = when {
                    selected -> if (isFloatingRail) HiFiColors.TextOnSecondaryContainer else HiFiColors.AccentNowPlaying
                    tab == LibraryTab.AUDIO && isDacConnected -> HiFiColors.AccentBitPerfect
                    tab == LibraryTab.AUDIO && isEqEnabled -> HiFiColors.AccentNowPlaying.copy(alpha = 0.75f)
                    else -> HiFiColors.TextMuted
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(itemHeight)
                        .clip(RoundedCornerShape(if (isFloatingRail) KairoRadii.Pill else 0.dp))
                        .background(if (selected && isFloatingRail) HiFiColors.SecondaryContainer else Color.Transparent)
                        .clickable { onSelectTab(tab) },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!isFloatingRail) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .fillMaxHeight(0.62f)
                                .background(if (selected) HiFiColors.AccentNowPlaying else Color.Transparent)
                        )
                    }
                    if (expanded) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.title,
                                tint = tint,
                                modifier = Modifier.size(21.dp)
                            )
                            Text(
                                text = tab.shortLabel,
                                color = tint,
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.shortLabel,
                                tint = tint,
                                modifier = Modifier.size(22.dp)
                            )
                            if (!compactHeight) {
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = tab.shortLabel,
                                    color = tint,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
        if (!isFloatingRail) {
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .fillMaxHeight()
                    .background(HiFiColors.BorderSubtle)
            )
        }
    }
}

// ════════════════════════════════════════════════════════════════════════════
// Componentes auxiliares
// ════════════════════════════════════════════════════════════════════════════

@Composable
private fun OutputMiniPill(uiState: PlayerUiState, onClick: () -> Unit) {
    val (label, color, icon) = when (val conn = uiState.connectionState) {
        is DacConnectionState.Connected -> Triple(conn.info.productName.take(12), HiFiColors.AccentBitPerfect, Icons.Rounded.Usb)
        else -> Triple(
            if (uiState.systemOutput.isBluetooth) "BT" else "SYS",
            HiFiColors.AccentPcm,
            if (uiState.systemOutput.isBluetooth) Icons.Rounded.BluetoothAudio else Icons.Rounded.Headphones
        )
    }

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(Color(0xFF16181D))
            .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(4.dp))
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = color, modifier = Modifier.size(13.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text(label, color = color, fontSize = 10.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun EmptyLibraryPlaceholder(
    onAddFolder: () -> Unit,
    onPickSingleFile: () -> Unit
) {
    val isStudio = KairoDesignStore.config.isStudio
    val badgeColor = HiFiColors.SecondaryContainer
    val strokeColor = if (isStudio) HiFiColors.BorderStrong else Color.Transparent
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        // Expressive 12-lobe Cookie/Sunny polygon badge (circle in Studio Pro)
        Box(modifier = Modifier.size(92.dp), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val r = size.minDimension * 0.5f
                val cx = size.width * 0.5f
                val cy = size.height * 0.5f
                val path = androidx.compose.ui.graphics.Path()
                val pts = 96
                for (i in 0..pts) {
                    val a = (i.toDouble() / pts) * Math.PI * 2.0
                    val wave = if (isStudio) 0.0 else 0.075 * kotlin.math.cos(a * 12.0)
                    val rad = (r * (0.86 + wave)).toFloat()
                    val x = cx + rad * kotlin.math.cos(a).toFloat()
                    val y = cy + rad * kotlin.math.sin(a).toFloat()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
                drawPath(path, color = badgeColor)
                if (strokeColor != Color.Transparent) {
                    drawPath(path, color = strokeColor, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx()))
                }
            }
            Icon(
                imageVector = Icons.Rounded.LibraryMusic,
                contentDescription = null,
                tint = HiFiColors.AccentNowPlaying,
                modifier = Modifier.size(36.dp)
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(AppI18n.tr("empty_lib_title"), color = HiFiColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            AppI18n.tr("empty_lib_sub"),
            color = HiFiColors.TextSecondary,
            fontSize = 12.5.sp
        )
        Spacer(modifier = Modifier.height(22.dp))
        Button(
            onClick = onAddFolder,
            colors = ButtonDefaults.buttonColors(containerColor = HiFiColors.AccentNowPlaying, contentColor = HiFiColors.AccentOnFill),
            shape = CircleShape
        ) {
            Icon(Icons.Outlined.CreateNewFolder, null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(AppI18n.tr("empty_lib_add_folder"), fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedButton(
            onClick = onPickSingleFile,
            shape = CircleShape,
            border = BorderStroke(if (KairoDesignStore.config.tonalContainment) 0.dp else 1.dp, HiFiColors.BorderSubtle)
        ) {
            Icon(Icons.Rounded.AudioFile, null, tint = HiFiColors.TextSecondary, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(AppI18n.tr("empty_lib_open_file"), fontSize = 12.sp, color = HiFiColors.TextSecondary)
        }
    }
}

@Composable
private fun CrashLogBanner(onCleared: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0x33FF453A))
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Outlined.ErrorOutline, null, tint = HiFiColors.AccentError, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = if (copied) "Crash log copied!" else "Previous crash log saved",
            color = HiFiColors.TextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = AppI18n.tr("common_copy"),
            color = HiFiColors.AccentNowPlaying,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            modifier = Modifier
                .clickable {
                    val report = DiagnosticLog.readSavedCrashLog() ?: DiagnosticLog.buildFullReport()
                    clipboard.setText(AnnotatedString(report))
                    copied = true
                }
                .padding(horizontal = 8.dp, vertical = 4.dp)
        )
        Text(
            text = AppI18n.tr("common_clear"),
            color = HiFiColors.TextSecondary,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            modifier = Modifier
                .clickable {
                    DiagnosticLog.clearSavedCrashLog()
                    onCleared()
                }
                .padding(horizontal = 6.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun ErrorStrip(message: String, onDismiss: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(HiFiColors.AccentError.copy(alpha = 0.16f))
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Outlined.ErrorOutline, null, tint = HiFiColors.AccentError, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(message, color = HiFiColors.TextPrimary, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Text(
            "OK",
            color = HiFiColors.AccentError,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            modifier = Modifier.clickable { onDismiss() }.padding(6.dp)
        )
    }
}

@Composable
private fun TelemetryRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = HiFiColors.TextMuted)
        Spacer(modifier = Modifier.width(12.dp))
        Text(value, fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = HiFiColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun CopyDiagnosticLogButton() {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(2500L)
            copied = false
        }
    }

    OutlinedButton(
        onClick = {
            clipboard.setText(AnnotatedString(DiagnosticLog.buildFullReport()))
            copied = true
        },
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, if (copied) HiFiColors.AccentBitPerfect else HiFiColors.BorderSubtle)
    ) {
        Icon(
            Icons.Outlined.ContentCopy,
            null,
            modifier = Modifier.size(16.dp),
            tint = if (copied) HiFiColors.AccentBitPerfect else HiFiColors.TextSecondary
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = if (copied) "DIAGNOSTIC LOG COPIED!" else "COPY DIAGNOSTIC LOG (USB + C++)",
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            color = if (copied) HiFiColors.AccentBitPerfect else HiFiColors.TextSecondary
        )
    }
}
