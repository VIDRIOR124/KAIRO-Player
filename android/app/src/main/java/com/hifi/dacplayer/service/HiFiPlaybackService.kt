package com.hifi.dacplayer.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.support.v4.media.MediaBrowserCompat
import android.support.v4.media.MediaDescriptionCompat
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.core.app.NotificationCompat
import androidx.media.MediaBrowserServiceCompat
import androidx.media.app.NotificationCompat.MediaStyle
import com.hifi.dacplayer.HiFiSessionRegistry
import com.hifi.dacplayer.MainActivity
import com.hifi.dacplayer.R
import com.hifi.dacplayer.library.LibraryTrack
import com.hifi.dacplayer.library.RepeatMode
import com.hifi.dacplayer.library.ShuffleMode
import com.hifi.dacplayer.ui.AppI18n

/**
 * ════════════════════════════════════════════════════════════════════════════
 * HiFiPlaybackService — Foreground Service + MediaBrowserServiceCompat (Android Auto)
 *                       + MediaSessionCompat + LockScreen Controls
 * ════════════════════════════════════════════════════════════════════════════
 *
 * Mantiene el proceso activo con PARTIAL_WAKE_LOCK para el bus USB OTG y
 * expone una `MediaSessionCompat` + `MediaBrowserServiceCompat` para que
 * los controles y la biblioteca funcionen en Android Auto, pantalla de bloqueo,
 * centro de control (HyperOS/Android) y botones AVRCP Bluetooth.
 */
class HiFiPlaybackService : MediaBrowserServiceCompat() {

    companion object {
        private const val CHANNEL_ID = "hifi_dac_playback_media_v2"
        private const val NOTIFICATION_ID = 1001

        private const val ACTION_START_OR_UPDATE = "com.hifi.dacplayer.action.SERVICE_START"
        private const val ACTION_STOP = "com.hifi.dacplayer.action.SERVICE_STOP"
        private const val ACTION_TOGGLE_PLAY = "com.hifi.dacplayer.action.TOGGLE_PLAY"
        private const val ACTION_PREV = "com.hifi.dacplayer.action.PREV"
        private const val ACTION_NEXT = "com.hifi.dacplayer.action.NEXT"
        private const val ACTION_SHUFFLE = "com.hifi.dacplayer.action.SHUFFLE"
        private const val ACTION_REPEAT = "com.hifi.dacplayer.action.REPEAT"

        private const val EXTRA_TITLE = "extra_title"
        private const val EXTRA_ARTIST = "extra_artist"
        private const val EXTRA_ALBUM = "extra_album"
        private const val EXTRA_SUBTITLE = "extra_subtitle"
        private const val EXTRA_IS_PLAYING = "extra_is_playing"
        private const val EXTRA_POSITION_MS = "extra_position_ms"
        private const val EXTRA_DURATION_MS = "extra_duration_ms"

        // Android Auto MediaBrowser tree IDs
        private const val ROOT_ID = "hifi_root"
        private const val TAB_SONGS = "tab_songs"
        private const val TAB_ALBUMS = "tab_albums"
        private const val TAB_PLAYLISTS = "tab_playlists"
        private const val TAB_FAVORITES = "tab_favorites"
        private const val TAB_QUEUE = "tab_queue"
        private const val PREFIX_ALBUM = "album:"
        private const val PREFIX_PLAYLIST = "playlist:"
        private const val PREFIX_TRACK = "track:"
        private const val PREFIX_ALBUM_TRACK = "album_track:"
        private const val PREFIX_PL_TRACK = "pl_track:"
        private const val PREFIX_FAV_TRACK = "fav_track:"
        private const val PREFIX_QUEUE_IDX = "queue_idx:"

        // Android Auto content style extras
        private const val CONTENT_STYLE_SUPPORTED = "android.media.browse.CONTENT_STYLE_SUPPORTED"
        private const val CONTENT_STYLE_PLAYABLE_HINT = "android.media.browse.CONTENT_STYLE_PLAYABLE_HINT"
        private const val CONTENT_STYLE_BROWSABLE_HINT = "android.media.browse.CONTENT_STYLE_BROWSABLE_HINT"
        private const val CONTENT_STYLE_LIST_ITEM_HINT_VALUE = 1
        private const val SEARCH_SUPPORTED = "android.media.browse.SEARCH_SUPPORTED"

        // Guardar carátula en memoria para no saturar Binder IPC con TransactionTooLargeException
        @Volatile
        private var currentArtwork: Bitmap? = null

        fun startOrUpdate(
            context: Context,
            title: String,
            subtitle: String,
            artist: String = "KAIRO",
            album: String = "",
            isPlaying: Boolean = true,
            positionMs: Long = 0L,
            durationMs: Long = 0L,
            artwork: Bitmap? = currentArtwork
        ) {
            currentArtwork = artwork
            val intent = Intent(context, HiFiPlaybackService::class.java).apply {
                action = ACTION_START_OR_UPDATE
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_ARTIST, artist)
                putExtra(EXTRA_ALBUM, album)
                putExtra(EXTRA_SUBTITLE, subtitle)
                putExtra(EXTRA_IS_PLAYING, isPlaying)
                putExtra(EXTRA_POSITION_MS, positionMs.coerceAtLeast(0L))
                putExtra(EXTRA_DURATION_MS, durationMs.coerceAtLeast(0L))
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                runCatching { context.startForegroundService(intent) }
                    .onFailure { runCatching { context.startService(intent) } }
            } else {
                runCatching { context.startService(intent) }
            }
        }

        fun stop(context: Context) {
            currentArtwork = null
            val intent = Intent(context, HiFiPlaybackService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.startService(intent) }
        }
    }

    private var wakeLock: PowerManager.WakeLock? = null
    private var mediaSession: MediaSessionCompat? = null

    override fun onCreate() {
        super.onCreate()
        AppI18n.init(applicationContext)
        createNotificationChannel()
        initMediaSession()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                mediaSession?.isActive = false
                releaseWakeLock()
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                    } else {
                        @Suppress("DEPRECATION")
                        stopForeground(true)
                    }
                }
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE_PLAY -> {
                HiFiSessionRegistry.controllerOrNull?.togglePlayPause()
                return START_STICKY
            }
            ACTION_PREV -> {
                HiFiSessionRegistry.controllerOrNull?.skipPrevious()
                return START_STICKY
            }
            ACTION_NEXT -> {
                HiFiSessionRegistry.controllerOrNull?.skipNext()
                return START_STICKY
            }
            ACTION_SHUFFLE -> {
                HiFiSessionRegistry.controllerOrNull?.cycleShuffleMode()
                return START_STICKY
            }
            ACTION_REPEAT -> {
                HiFiSessionRegistry.controllerOrNull?.cycleRepeatMode()
                return START_STICKY
            }
            else -> {
                val title = intent?.getStringExtra(EXTRA_TITLE) ?: "KAIRO"
                val artist = intent?.getStringExtra(EXTRA_ARTIST)?.ifBlank { "KAIRO" } ?: "KAIRO"
                val album = intent?.getStringExtra(EXTRA_ALBUM).orEmpty()
                val subtitle = intent?.getStringExtra(EXTRA_SUBTITLE) ?: "USB Exclusive Bit-Perfect"
                val isPlaying = intent?.getBooleanExtra(EXTRA_IS_PLAYING, true) ?: true
                val positionMs = intent?.getLongExtra(EXTRA_POSITION_MS, 0L) ?: 0L
                val durationMs = intent?.getLongExtra(EXTRA_DURATION_MS, 0L) ?: 0L

                // WakeLock solo mientras hay reproducción activa (nunca retenido en pausa)
                if (isPlaying) {
                    acquireWakeLock()
                } else {
                    releaseWakeLock()
                }
                updateMediaSession(
                    title = title,
                    artist = artist,
                    album = album,
                    isPlaying = isPlaying,
                    positionMs = positionMs,
                    durationMs = durationMs
                )
                val notification = buildMediaNotification(
                    title = title,
                    artist = artist,
                    subtitle = subtitle,
                    isPlaying = isPlaying
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                    )
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        releaseWakeLock()
        mediaSession?.isActive = false
        mediaSession?.release()
        mediaSession = null
        super.onDestroy()
    }

    // ════════════════════════════════════════════════════════════════════
    // Android Auto — MediaBrowserServiceCompat Tree
    // ════════════════════════════════════════════════════════════════════

    override fun onGetRoot(
        clientPackageName: String,
        clientUid: Int,
        rootHints: Bundle?
    ): BrowserRoot {
        // Asegura que el controlador y la biblioteca en caché estén cargados aunque la Activity no esté abierta
        HiFiSessionRegistry.getOrCreate(applicationContext)
        val extras = Bundle().apply {
            putBoolean(CONTENT_STYLE_SUPPORTED, true)
            putBoolean(SEARCH_SUPPORTED, true)
            putInt(CONTENT_STYLE_BROWSABLE_HINT, CONTENT_STYLE_LIST_ITEM_HINT_VALUE)
            putInt(CONTENT_STYLE_PLAYABLE_HINT, CONTENT_STYLE_LIST_ITEM_HINT_VALUE)
        }
        return BrowserRoot(ROOT_ID, extras)
    }

    override fun onLoadChildren(
        parentId: String,
        result: Result<MutableList<MediaBrowserCompat.MediaItem>>
    ) {
        val controller = HiFiSessionRegistry.getOrCreate(applicationContext).second
        val state = controller.uiState.value
        val items = mutableListOf<MediaBrowserCompat.MediaItem>()

        when {
            parentId == ROOT_ID -> {
                items.add(browsableItem(TAB_SONGS, AppI18n.tr("tab_songs"), "${state.libraryTracks.size} tracks"))
                items.add(browsableItem(TAB_ALBUMS, AppI18n.tr("cat_albums")))
                items.add(browsableItem(TAB_PLAYLISTS, AppI18n.tr("cat_playlists"), "${state.playlists.size}"))
                items.add(browsableItem(TAB_FAVORITES, AppI18n.tr("cat_favorites"), "${state.favoriteTrackIds.size}"))
                if (state.queue.isNotEmpty()) {
                    items.add(browsableItem(TAB_QUEUE, AppI18n.tr("tab_queue"), "${state.queue.size}"))
                }
            }

            parentId == TAB_SONGS -> {
                state.libraryTracks.take(400).forEach { tr ->
                    items.add(playableTrackItem("$PREFIX_TRACK${tr.id}", tr))
                }
            }

            parentId == TAB_ALBUMS -> {
                val albums = state.libraryTracks
                    .groupBy { it.album.ifBlank { it.folderName } }
                    .entries
                    .sortedBy { it.key.lowercase() }
                albums.take(250).forEach { (albumName, tracks) ->
                    val artist = tracks.firstOrNull()?.artist.orEmpty()
                    items.add(browsableItem("$PREFIX_ALBUM$albumName", albumName, "$artist · ${tracks.size}"))
                }
            }

            parentId.startsWith(PREFIX_ALBUM) -> {
                val albumName = parentId.removePrefix(PREFIX_ALBUM)
                val tracks = state.libraryTracks.filter { it.album.ifBlank { it.folderName } == albumName }
                tracks.forEach { tr ->
                    items.add(playableTrackItem("$PREFIX_ALBUM_TRACK$albumName|${tr.id}", tr))
                }
            }

            parentId == TAB_PLAYLISTS -> {
                state.playlists.forEach { pl ->
                    items.add(browsableItem("$PREFIX_PLAYLIST${pl.id}", pl.name, "${pl.trackIds.size}"))
                }
            }

            parentId.startsWith(PREFIX_PLAYLIST) -> {
                val plId = parentId.removePrefix(PREFIX_PLAYLIST)
                val pl = state.playlists.firstOrNull { it.id == plId }
                val byId = state.libraryTracks.associateBy { it.id }
                pl?.trackIds?.mapNotNull { byId[it] }?.forEach { tr ->
                    items.add(playableTrackItem("$PREFIX_PL_TRACK$plId|${tr.id}", tr))
                }
            }

            parentId == TAB_FAVORITES -> {
                val favs = state.libraryTracks.filter { it.id in state.favoriteTrackIds }
                favs.take(400).forEach { tr ->
                    items.add(playableTrackItem("$PREFIX_FAV_TRACK${tr.id}", tr))
                }
            }

            parentId == TAB_QUEUE -> {
                state.queue.take(200).forEachIndexed { idx, tr ->
                    items.add(playableTrackItem("$PREFIX_QUEUE_IDX$idx", tr))
                }
            }
        }

        result.sendResult(items)
    }

    private fun browsableItem(id: String, title: String, subtitle: String? = null): MediaBrowserCompat.MediaItem {
        val desc = MediaDescriptionCompat.Builder()
            .setMediaId(id)
            .setTitle(title)
            .apply { if (!subtitle.isNullOrBlank()) setSubtitle(subtitle) }
            .build()
        return MediaBrowserCompat.MediaItem(desc, MediaBrowserCompat.MediaItem.FLAG_BROWSABLE)
    }

    private fun playableTrackItem(mediaId: String, track: LibraryTrack): MediaBrowserCompat.MediaItem {
        val desc = MediaDescriptionCompat.Builder()
            .setMediaId(mediaId)
            .setTitle(track.title)
            .setSubtitle(track.artist)
            .setDescription(track.album)
            .build()
        return MediaBrowserCompat.MediaItem(desc, MediaBrowserCompat.MediaItem.FLAG_PLAYABLE)
    }

    private fun initMediaSession() {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivityPi = PendingIntent.getActivity(
            this,
            10,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val session = MediaSessionCompat(this, "HiFiDACPlayerSession").apply {
            setSessionActivity(sessionActivityPi)
            setCallback(object : MediaSessionCompat.Callback() {
                override fun onPlay() {
                    val ctrl = HiFiSessionRegistry.getOrCreate(applicationContext).second
                    val st = ctrl.uiState.value
                    if (st.currentTrack != null) {
                        ctrl.setPlaybackPaused(false)
                    } else {
                        st.libraryTracks.firstOrNull()?.let { ctrl.playTrackFromList(it, st.libraryTracks) }
                    }
                }

                override fun onPause() {
                    HiFiSessionRegistry.controllerOrNull?.setPlaybackPaused(true)
                }

                override fun onSkipToNext() {
                    HiFiSessionRegistry.controllerOrNull?.skipNext()
                }

                override fun onSkipToPrevious() {
                    HiFiSessionRegistry.controllerOrNull?.skipPrevious()
                }

                override fun onSeekTo(pos: Long) {
                    HiFiSessionRegistry.controllerOrNull?.seekTo(pos / 1000.0)
                }

                override fun onStop() {
                    HiFiSessionRegistry.controllerOrNull?.stopPlayback()
                }

                override fun onPlayFromMediaId(mediaId: String?, extras: Bundle?) {
                    if (mediaId.isNullOrBlank()) return
                    val ctrl = HiFiSessionRegistry.getOrCreate(applicationContext).second
                    val st = ctrl.uiState.value
                    when {
                        mediaId.startsWith(PREFIX_TRACK) -> {
                            val id = mediaId.removePrefix(PREFIX_TRACK)
                            val tr = st.libraryTracks.firstOrNull { it.id == id } ?: return
                            ctrl.playTrackFromList(tr, st.libraryTracks)
                        }
                        mediaId.startsWith(PREFIX_ALBUM_TRACK) -> {
                            val payload = mediaId.removePrefix(PREFIX_ALBUM_TRACK)
                            val sep = payload.indexOf('|')
                            if (sep <= 0) return
                            val albumName = payload.substring(0, sep)
                            val trId = payload.substring(sep + 1)
                            val list = st.libraryTracks.filter { it.album.ifBlank { it.folderName } == albumName }
                            val tr = list.firstOrNull { it.id == trId } ?: return
                            ctrl.playTrackFromList(tr, list)
                        }
                        mediaId.startsWith(PREFIX_PL_TRACK) -> {
                            val payload = mediaId.removePrefix(PREFIX_PL_TRACK)
                            val sep = payload.indexOf('|')
                            if (sep <= 0) return
                            val plId = payload.substring(0, sep)
                            val trId = payload.substring(sep + 1)
                            val pl = st.playlists.firstOrNull { it.id == plId } ?: return
                            val byId = st.libraryTracks.associateBy { it.id }
                            val list = pl.trackIds.mapNotNull { byId[it] }
                            val tr = list.firstOrNull { it.id == trId } ?: return
                            ctrl.playTrackFromList(tr, list)
                        }
                        mediaId.startsWith(PREFIX_FAV_TRACK) -> {
                            val id = mediaId.removePrefix(PREFIX_FAV_TRACK)
                            val list = st.libraryTracks.filter { it.id in st.favoriteTrackIds }
                            val tr = list.firstOrNull { it.id == id } ?: return
                            ctrl.playTrackFromList(tr, list)
                        }
                        mediaId.startsWith(PREFIX_QUEUE_IDX) -> {
                            val idx = mediaId.removePrefix(PREFIX_QUEUE_IDX).toIntOrNull() ?: return
                            ctrl.playQueueIndex(idx)
                        }
                    }
                }

                override fun onPlayFromSearch(query: String?, extras: Bundle?) {
                    val ctrl = HiFiSessionRegistry.getOrCreate(applicationContext).second
                    val tracks = ctrl.uiState.value.libraryTracks
                    if (tracks.isEmpty()) return
                    val q = query?.trim().orEmpty()
                    if (q.isEmpty()) {
                        ctrl.playTrackFromList(tracks.first(), tracks)
                        return
                    }
                    val matches = tracks.filter {
                        it.title.contains(q, ignoreCase = true) ||
                            it.artist.contains(q, ignoreCase = true) ||
                            it.album.contains(q, ignoreCase = true)
                    }
                    val list = if (matches.isNotEmpty()) matches else tracks
                    ctrl.playTrackFromList(list.first(), list)
                }

                override fun onCustomAction(action: String?, extras: Bundle?) {
                    when (action) {
                        ACTION_SHUFFLE -> HiFiSessionRegistry.controllerOrNull?.cycleShuffleMode()
                        ACTION_REPEAT -> HiFiSessionRegistry.controllerOrNull?.cycleRepeatMode()
                    }
                }
            })
            isActive = true
        }
        mediaSession = session
        setSessionToken(session.sessionToken)
    }

    private fun updateMediaSession(
        title: String,
        artist: String,
        album: String,
        isPlaying: Boolean,
        positionMs: Long,
        durationMs: Long
    ) {
        val session = mediaSession ?: return
        session.isActive = true

        val metaBuilder = MediaMetadataCompat.Builder()
            .putString(MediaMetadataCompat.METADATA_KEY_TITLE, title)
            .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, artist)
            .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, album)
            .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, durationMs)

        currentArtwork?.let { bmp ->
            metaBuilder.putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, bmp)
        }
        session.setMetadata(metaBuilder.build())

        val actions = PlaybackStateCompat.ACTION_PLAY or
            PlaybackStateCompat.ACTION_PAUSE or
            PlaybackStateCompat.ACTION_PLAY_PAUSE or
            PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
            PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS or
            PlaybackStateCompat.ACTION_SEEK_TO or
            PlaybackStateCompat.ACTION_STOP or
            PlaybackStateCompat.ACTION_PLAY_FROM_MEDIA_ID or
            PlaybackStateCompat.ACTION_PLAY_FROM_SEARCH

        val uiSt = HiFiSessionRegistry.controllerOrNull?.uiState?.value
        val shuffleMode = uiSt?.shuffleMode ?: ShuffleMode.OFF
        val repeatMode = uiSt?.repeatMode ?: RepeatMode.OFF
        val shuffleIcon = when (shuffleMode) {
            ShuffleMode.OFF -> R.drawable.ic_notif_shuffle_off
            ShuffleMode.NORMAL -> R.drawable.ic_notif_shuffle_on
            ShuffleMode.SMART -> R.drawable.ic_notif_shuffle_smart
        }
        val shuffleLabel = when (shuffleMode) {
            ShuffleMode.OFF -> "Shuffle Off"
            ShuffleMode.NORMAL -> "Shuffle On"
            ShuffleMode.SMART -> "Smart Shuffle"
        }
        val repeatIcon = when (repeatMode) {
            RepeatMode.OFF -> R.drawable.ic_notif_repeat_off
            RepeatMode.ALL -> R.drawable.ic_notif_repeat_all
            RepeatMode.ONE -> R.drawable.ic_notif_repeat_one
        }
        val repeatLabel = when (repeatMode) {
            RepeatMode.OFF -> "Repeat Off"
            RepeatMode.ALL -> "Repeat All"
            RepeatMode.ONE -> "Repeat One"
        }

        val state = PlaybackStateCompat.Builder()
            .setActions(actions)
            .addCustomAction(PlaybackStateCompat.CustomAction.Builder(ACTION_SHUFFLE, shuffleLabel, shuffleIcon).build())
            .addCustomAction(PlaybackStateCompat.CustomAction.Builder(ACTION_REPEAT, repeatLabel, repeatIcon).build())
            .setState(
                if (isPlaying) PlaybackStateCompat.STATE_PLAYING else PlaybackStateCompat.STATE_PAUSED,
                positionMs,
                if (isPlaying) 1.0f else 0.0f
            )
            .build()
        session.setPlaybackState(state)
    }

    private fun buildMediaNotification(
        title: String,
        artist: String,
        subtitle: String,
        isPlaying: Boolean
    ): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val uiSt = HiFiSessionRegistry.controllerOrNull?.uiState?.value
        val shuffleMode = uiSt?.shuffleMode ?: ShuffleMode.OFF
        val repeatMode = uiSt?.repeatMode ?: RepeatMode.OFF
        val shuffleIcon = when (shuffleMode) {
            ShuffleMode.OFF -> R.drawable.ic_notif_shuffle_off
            ShuffleMode.NORMAL -> R.drawable.ic_notif_shuffle_on
            ShuffleMode.SMART -> R.drawable.ic_notif_shuffle_smart
        }
        val repeatIcon = when (repeatMode) {
            RepeatMode.OFF -> R.drawable.ic_notif_repeat_off
            RepeatMode.ALL -> R.drawable.ic_notif_repeat_all
            RepeatMode.ONE -> R.drawable.ic_notif_repeat_one
        }

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText("$artist · $subtitle")
            .setOngoing(isPlaying)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(contentPendingIntent)
            .addAction(shuffleIcon, "Shuffle", serviceActionPendingIntent(ACTION_SHUFFLE, 104))
            .addAction(android.R.drawable.ic_media_previous, "Previous", serviceActionPendingIntent(ACTION_PREV, 101))
            .addAction(
                if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                if (isPlaying) "Pause" else "Play",
                serviceActionPendingIntent(ACTION_TOGGLE_PLAY, 102)
            )
            .addAction(android.R.drawable.ic_media_next, "Next", serviceActionPendingIntent(ACTION_NEXT, 103))
            .addAction(repeatIcon, "Repeat", serviceActionPendingIntent(ACTION_REPEAT, 105))

        currentArtwork?.let { builder.setLargeIcon(it) }

        mediaSession?.sessionToken?.let { token ->
            builder.setStyle(
                MediaStyle()
                    .setMediaSession(token)
                    .setShowActionsInCompactView(1, 2, 3)
            )
        }

        return builder.build()
    }

    private fun serviceActionPendingIntent(actionName: String, reqCode: Int): PendingIntent {
        val intent = Intent(this, HiFiPlaybackService::class.java).apply {
            action = actionName
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getService(this, reqCode, intent, flags)
    }

    private fun acquireWakeLock() {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        val existing = wakeLock
        if (existing != null && existing.isHeld) {
            // Renueva con timeout acotado de 45 min para evitar WakeLocks huérfanos
            existing.acquire(45 * 60 * 1000L)
            return
        }
        wakeLock = pm.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "HiFiDACPlayer::UsbIsoAudioLock"
        ).apply {
            setReferenceCounted(false)
            acquire(45 * 60 * 1000L)
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.let {
            if (it.isHeld) it.release()
        }
        wakeLock = null
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "HiFi Media Controls",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Lock screen, notification & Android Auto media controls for Hi-Fi playback"
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
    }
}
