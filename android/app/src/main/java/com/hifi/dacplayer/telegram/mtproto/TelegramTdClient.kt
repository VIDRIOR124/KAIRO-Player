package com.hifi.dacplayer.telegram.mtproto

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.tdlibandroid.ktx.TdClient
import io.github.tdlibandroid.ktx.TdException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.drinkless.tdlib.TdApi
import java.io.File

enum class TdAuthPhase {
    NEED_CREDENTIALS,
    DISCONNECTED,
    CONNECTING,
    WAIT_PHONE,
    WAIT_CODE,
    WAIT_PASSWORD,
    READY,
    LOGGING_OUT
}

data class TgInlineButton(
    val text: String,
    val callbackData: ByteArray? = null,
    val url: String? = null,
    val isWebApp: Boolean = false
)

data class TgAudioAttachment(
    val fileId: Int,
    val fileName: String,
    val extension: String,
    val sizeBytes: Long,
    val durationSec: Int,
    val performer: String,
    val title: String,
    val localPath: String,
    val isDownloading: Boolean,
    val isDownloaded: Boolean,
    val downloadedBytes: Long,
    val coverThumbFileId: Int = 0,
    val coverThumbPath: String = "",
    val miniThumbBytes: ByteArray? = null
) {
    val progress: Float
        get() = if (sizeBytes > 0L) (downloadedBytes.toFloat() / sizeBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

data class TgDiscoveredAudio(
    val chatId: Long,
    val username: String,
    val chatTitle: String,
    val messageId: Long,
    val audio: TgAudioAttachment
)

data class TgChatMessage(
    val id: Long,
    val isOutgoing: Boolean,
    val dateEpochSec: Int,
    val text: String,
    val audio: TgAudioAttachment? = null,
    val inlineRows: List<List<TgInlineButton>> = emptyList()
)

/**
 * Cliente MTProto basado en TDLib (cuenta propia del usuario).
 * Permite interactuar manualmente con bots/chats configurados por el usuario,
 * pulsar inline keyboards y descargar/reproducir archivos Hi-Res grandes (>20 MB).
 * Completamente independiente de TelegramBotManager (Bot API).
 */
object TelegramTdClient {
    private val AUDIO_EXTENSIONS = setOf(
        "flac", "wav", "dsf", "dff", "alac", "mp3", "m4a", "opus", "ogg", "aac", "aiff", "wv", "ape"
    )
    private const val TD_DIR_NAME = "kairo_tdlib"
    private const val REQUEST_TIMEOUT_MS = 15000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var appContext: Context? = null
    private var tdClient: TdClient? = null
    private var updatesJob: Job? = null
    private val pendingPlayCallbacks = mutableMapOf<Int, (File) -> Unit>()
    // Caché en KiB (máx 4 MiB) por allocationByteCount real — evita bombas de RAM nativa con portadas Hi-Res
    private val coverBitmapCache = object : LruCache<Int, Bitmap>(4 * 1024) {
        override fun sizeOf(key: Int, value: Bitmap): Int =
            (value.allocationByteCount / 1024).coerceAtLeast(1)
    }

    fun trimMemory(evictAll: Boolean) {
        if (evictAll) coverBitmapCache.evictAll()
        else coverBitmapCache.trimToSize(coverBitmapCache.maxSize() / 2)
    }

    fun getCachedCoverBitmap(fileId: Int): Bitmap? = coverBitmapCache.get(fileId)

    suspend fun loadCoverBitmap(audio: TgAudioAttachment, maxDimPx: Int = 256): Bitmap? =
        withContext(Dispatchers.IO) { resolveCoverBitmap(audio, maxDimPx) }

    private fun decodeBoundedFile(path: String, maxDimPx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxDimPx) sample *= 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeFile(path, opts)
    }

    private fun decodeBoundedBytes(bytes: ByteArray, maxDimPx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxDimPx) sample *= 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    fun resolveCoverBitmap(audio: TgAudioAttachment, maxDimPx: Int = 256): Bitmap? {
        coverBitmapCache.get(audio.fileId)?.let { return it }
        var bmp: Bitmap? = null
        if (audio.coverThumbPath.isNotBlank()) {
            val f = File(audio.coverThumbPath)
            if (f.exists() && f.length() > 64L) {
                bmp = runCatching { decodeBoundedFile(f.absolutePath, maxDimPx) }.getOrNull()
            }
        }
        if (bmp == null && audio.miniThumbBytes != null && audio.miniThumbBytes.isNotEmpty()) {
            bmp = runCatching { decodeBoundedBytes(audio.miniThumbBytes, maxDimPx) }.getOrNull()
        }
        if (bmp == null && audio.localPath.isNotBlank()) {
            val af = File(audio.localPath)
            if (af.exists() && af.length() > 1024L && audio.extension !in setOf("DSF", "DFF", "ISO")) {
                val mmr = MediaMetadataRetriever()
                bmp = runCatching {
                    mmr.setDataSource(af.absolutePath)
                    val pic = mmr.embeddedPicture
                    if (pic != null && pic.isNotEmpty()) decodeBoundedBytes(pic, maxDimPx) else null
                }.getOrNull()
                runCatching { mmr.release() }
            }
        }
        if (bmp != null) coverBitmapCache.put(audio.fileId, bmp)
        return bmp
    }

    fun ensureCoverFileForPlayback(context: Context, audio: TgAudioAttachment): File? {
        if (audio.coverThumbPath.isNotBlank()) {
            val f = File(audio.coverThumbPath)
            if (f.exists() && f.length() > 64L) return f
        }
        val bytes = audio.miniThumbBytes
        if (bytes != null && bytes.isNotEmpty()) {
            val dir = File(context.cacheDir, "tg_covers").apply { mkdirs() }
            val out = File(dir, "cov_${audio.fileId}.jpg")
            if (!out.exists() || out.length() < 64L) {
                runCatching { out.writeBytes(bytes) }
            }
            if (out.exists() && out.length() > 64L) return out
        }
        return null
    }

    var authPhase by mutableStateOf(TdAuthPhase.DISCONNECTED)
        private set
    var statusText by mutableStateOf("Desconectado")
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set
    var infoBanner by mutableStateOf<String?>(null)
        private set
    var isBusy by mutableStateOf(false)
        private set
    var activeUsername by mutableStateOf<String?>(null)
        private set
    var activeChatTitle by mutableStateOf("")
        private set
    var activeChatId by mutableLongStateOf(0L)
        private set
    var messages by mutableStateOf<List<TgChatMessage>>(emptyList())
        private set
    var discoveredAudios by mutableStateOf<List<TgDiscoveredAudio>>(emptyList())
        private set
    var tempCacheBytes by mutableLongStateOf(0L)
        private set
    var passwordHint by mutableStateOf("")
        private set

    fun init(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        TelegramBotsStore.init(ctx)
        refreshCacheSize(ctx)
        if (!TelegramBotsStore.hasCredentials() && authPhase == TdAuthPhase.DISCONNECTED) {
            authPhase = TdAuthPhase.NEED_CREDENTIALS
            statusText = "Faltan credenciales API (api_id / api_hash)"
        }
    }

    fun startSession(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        TelegramBotsStore.init(ctx)
        errorMessage = null
        infoBanner = null

        val (apiId, apiHash) = TelegramBotsStore.resolveCredentials()
        if (apiId <= 0 || apiHash.isBlank()) {
            authPhase = TdAuthPhase.NEED_CREDENTIALS
            statusText = "Configura tu API ID y API Hash"
            errorMessage = "Ingresa tus credenciales de my.telegram.org o defínelas en local.properties."
            return
        }

        if (tdClient != null && authPhase == TdAuthPhase.READY) return

        shutdownInternal()
        authPhase = TdAuthPhase.CONNECTING
        statusText = "Iniciando cliente MTProto..."
        isBusy = true

        val dir = File(ctx.filesDir, TD_DIR_NAME).apply { mkdirs() }
        val client = TdClient(
            filesDir = dir.absolutePath,
            verbosityLevel = 1,
            apiId = apiId,
            apiHash = apiHash
        )
        tdClient = client
        client.init()

        updatesJob = scope.launch {
            launch {
                client.errors.collect { err ->
                    withContext(Dispatchers.Main) {
                        isBusy = false
                        errorMessage = formatTdError(err)
                        statusText = "Error al inicializar TDLib"
                    }
                }
            }
            client.updates.collect { upd ->
                when (upd) {
                    is TdApi.UpdateAuthorizationState -> handleAuthState(upd.authorizationState)
                    is TdApi.UpdateNewMessage -> {
                        if (upd.message.chatId == activeChatId && activeChatId != 0L) {
                            val parsed = parseMessage(upd.message)
                            withContext(Dispatchers.Main) {
                                if (messages.none { it.id == parsed.id }) {
                                    messages = (messages + parsed).sortedByDescending { it.id }.take(40)
                                    indexChatAudios(activeChatId, activeUsername.orEmpty(), activeChatTitle, listOf(parsed))
                                }
                            }
                        }
                    }
                    is TdApi.UpdateMessageContent -> {
                        if (upd.chatId == activeChatId && activeChatId != 0L) {
                            refreshActiveChatSilent()
                        }
                    }
                    is TdApi.UpdateMessageEdited -> {
                        if (upd.chatId == activeChatId && activeChatId != 0L) {
                            val newRows = parseInlineMarkup(upd.replyMarkup)
                            withContext(Dispatchers.Main) {
                                messages = messages.map { m ->
                                    if (m.id == upd.messageId) m.copy(inlineRows = newRows) else m
                                }
                            }
                        }
                    }
                    is TdApi.UpdateFile -> handleFileUpdate(upd.file)
                }
            }
        }
    }

    private suspend fun handleAuthState(state: TdApi.AuthorizationState) {
        withContext(Dispatchers.Main) {
            isBusy = false
            when (state) {
                is TdApi.AuthorizationStateWaitPhoneNumber -> {
                    authPhase = TdAuthPhase.WAIT_PHONE
                    statusText = "Ingresa tu número de teléfono (+código de país)"
                }
                is TdApi.AuthorizationStateWaitCode -> {
                    authPhase = TdAuthPhase.WAIT_CODE
                    statusText = "Ingresa el código enviado por Telegram"
                }
                is TdApi.AuthorizationStateWaitPassword -> {
                    passwordHint = state.passwordHint ?: ""
                    authPhase = TdAuthPhase.WAIT_PASSWORD
                    statusText = "Ingresa tu contraseña 2FA"
                }
                is TdApi.AuthorizationStateReady -> {
                    authPhase = TdAuthPhase.READY
                    statusText = "Sesión iniciada"
                    errorMessage = null
                    appContext?.let { refreshCacheSize(it) }
                    // Optimización de almacenamiento y menos escrituras flash en TDLib (tope 512 MiB, inmunidad 1 h)
                    tdClient?.let { c ->
                        scope.launch {
                            runCatching { c.send(TdApi.SetOption("use_storage_optimizer", TdApi.OptionValueBoolean(true))) }
                            runCatching { c.send(TdApi.SetOption("disable_persistent_network_statistics", TdApi.OptionValueBoolean(true))) }
                            runCatching { c.send(TdApi.SetOption("disable_time_adjustment_protection", TdApi.OptionValueBoolean(true))) }
                            runCatching {
                                c.send(
                                    TdApi.OptimizeStorage(
                                        512L * 1024L * 1024L,
                                        365 * 24 * 3600,
                                        100000,
                                        3600,
                                        null,
                                        null,
                                        null,
                                        false,
                                        0
                                    )
                                )
                            }
                        }
                    }
                }
                is TdApi.AuthorizationStateLoggingOut -> {
                    authPhase = TdAuthPhase.LOGGING_OUT
                    statusText = "Cerrando sesión..."
                }
                is TdApi.AuthorizationStateClosed -> {
                    authPhase = if (TelegramBotsStore.hasCredentials()) TdAuthPhase.DISCONNECTED else TdAuthPhase.NEED_CREDENTIALS
                    statusText = "Desconectado"
                }
                is TdApi.AuthorizationStateWaitTdlibParameters -> {
                    authPhase = TdAuthPhase.CONNECTING
                    statusText = "Configurando sesión..."
                }
                else -> {}
            }
        }
    }

    fun submitPhone(phone: String) {
        val clean = phone.trim()
        if (clean.isBlank()) {
            errorMessage = "Ingresa un número válido con prefijo internacional (ej. +52...)."
            return
        }
        val client = tdClient ?: return
        isBusy = true
        errorMessage = null
        scope.launch {
            try {
                withTimeout(REQUEST_TIMEOUT_MS) {
                    client.send(TdApi.SetAuthenticationPhoneNumber(clean, null))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    isBusy = false
                    errorMessage = formatTdError(e)
                }
            }
        }
    }

    fun submitCode(code: String) {
        val clean = code.trim()
        if (clean.isBlank()) {
            errorMessage = "Ingresa el código de verificación."
            return
        }
        val client = tdClient ?: return
        isBusy = true
        errorMessage = null
        scope.launch {
            try {
                withTimeout(REQUEST_TIMEOUT_MS) {
                    client.send(TdApi.CheckAuthenticationCode(clean))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    isBusy = false
                    errorMessage = formatTdError(e)
                }
            }
        }
    }

    fun submitPassword(password: String) {
        if (password.isEmpty()) {
            errorMessage = "Ingresa tu contraseña de verificación en dos pasos."
            return
        }
        val client = tdClient ?: return
        isBusy = true
        errorMessage = null
        scope.launch {
            try {
                withTimeout(REQUEST_TIMEOUT_MS) {
                    client.send(TdApi.CheckAuthenticationPassword(password))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    isBusy = false
                    errorMessage = formatTdError(e)
                }
            }
        }
    }

    fun logout(context: Context, onToast: (String) -> Unit) {
        val client = tdClient
        isBusy = true
        errorMessage = null
        infoBanner = null
        scope.launch {
            try {
                if (client != null) {
                    withTimeout(8000L) {
                        runCatching { client.send(TdApi.LogOut()) }
                    }
                }
            } finally {
                shutdownInternal()
                val dir = File(context.applicationContext.filesDir, TD_DIR_NAME)
                runCatching { dir.deleteRecursively() }
                withContext(Dispatchers.Main) {
                    activeUsername = null
                    activeChatTitle = ""
                    activeChatId = 0L
                    messages = emptyList()
                    discoveredAudios = emptyList()
                    tempCacheBytes = 0L
                    isBusy = false
                    authPhase = if (TelegramBotsStore.hasCredentials()) TdAuthPhase.DISCONNECTED else TdAuthPhase.NEED_CREDENTIALS
                    statusText = "Sesión cerrada y caché eliminada"
                    onToast("Sesión de Telegram cerrada")
                }
            }
        }
    }

    fun openTargetByUsername(rawUsername: String, onToast: (String) -> Unit) {
        val clean = TelegramBotsStore.normalizeUsername(rawUsername)
        if (clean.isBlank()) {
            errorMessage = "Escribe un @username válido."
            return
        }
        val client = tdClient
        if (client == null || authPhase != TdAuthPhase.READY) {
            errorMessage = "Inicia sesión primero con tu cuenta de Telegram."
            return
        }
        isBusy = true
        errorMessage = null
        infoBanner = null
        scope.launch {
            try {
                val chat = withTimeout(REQUEST_TIMEOUT_MS) {
                    client.send(TdApi.SearchPublicChat(clean))
                }
                runCatching { client.send(TdApi.OpenChat(chat.id)) }
                val history = withTimeout(REQUEST_TIMEOUT_MS) {
                    client.send(TdApi.GetChatHistory(chat.id, 0L, 0, 30, false))
                }
                val parsed = history.messages
                    .orEmpty()
                    .map { parseMessage(it) }
                    .sortedByDescending { it.id }
                withContext(Dispatchers.Main) {
                    activeUsername = clean
                    activeChatTitle = chat.title.ifBlank { "@$clean" }
                    activeChatId = chat.id
                    messages = parsed
                    indexChatAudios(chat.id, clean, chat.title.ifBlank { "@$clean" }, parsed)
                    isBusy = false
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = formatTdError(e)
                withContext(Dispatchers.Main) {
                    isBusy = false
                    errorMessage = "No se pudo abrir @$clean: $msg"
                    onToast(errorMessage!!)
                }
            }
        }
    }

    fun closeActiveChat() {
        activeUsername = null
        activeChatTitle = ""
        activeChatId = 0L
        messages = emptyList()
        infoBanner = null
        errorMessage = null
    }

    fun refreshActiveChat() {
        val chatId = activeChatId
        val client = tdClient ?: return
        if (chatId == 0L || authPhase != TdAuthPhase.READY) return
        isBusy = true
        errorMessage = null
        scope.launch {
            try {
                val history = withTimeout(REQUEST_TIMEOUT_MS) {
                    client.send(TdApi.GetChatHistory(chatId, 0L, 0, 30, false))
                }
                val parsed = history.messages.orEmpty().map { parseMessage(it) }.sortedByDescending { it.id }
                withContext(Dispatchers.Main) {
                    messages = parsed
                    indexChatAudios(chatId, activeUsername.orEmpty(), activeChatTitle, parsed)
                    isBusy = false
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    isBusy = false
                    errorMessage = formatTdError(e)
                }
            }
        }
    }

    /**
     * Carga hasta 40 mensajes anteriores del chat abierto para explorar más
     * audios en la vista tipo catálogo ("Música") sin salir del reproductor.
     */
    fun loadOlderMessages(onToast: (String) -> Unit = {}) {
        val chatId = activeChatId
        val client = tdClient ?: return
        if (chatId == 0L || authPhase != TdAuthPhase.READY || isBusy) return
        val oldestId = messages.minOfOrNull { it.id } ?: 0L
        isBusy = true
        scope.launch {
            try {
                val history = withTimeout(REQUEST_TIMEOUT_MS) {
                    client.send(TdApi.GetChatHistory(chatId, oldestId, 0, 40, false))
                }
                val older = history.messages.orEmpty().map { parseMessage(it) }
                val merged = (messages + older).distinctBy { it.id }.sortedByDescending { it.id }
                withContext(Dispatchers.Main) {
                    val added = merged.size - messages.size
                    messages = merged
                    indexChatAudios(chatId, activeUsername.orEmpty(), activeChatTitle, merged)
                    isBusy = false
                    if (added <= 0) onToast("No hay más mensajes anteriores")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val err = formatTdError(e)
                withContext(Dispatchers.Main) {
                    isBusy = false
                    onToast(err)
                }
            }
        }
    }

    private fun indexChatAudios(chatId: Long, username: String, title: String, list: List<TgChatMessage>) {
        val incoming = list.mapNotNull { m ->
            val a = m.audio ?: return@mapNotNull null
            TgDiscoveredAudio(chatId = chatId, username = username, chatTitle = title, messageId = m.id, audio = a)
        }
        if (incoming.isEmpty()) return
        val byFileId = LinkedHashMap<Int, TgDiscoveredAudio>()
        for (item in incoming) byFileId[item.audio.fileId] = item
        for (existing in discoveredAudios) {
            byFileId.putIfAbsent(existing.audio.fileId, existing)
        }
        discoveredAudios = byFileId.values.take(200)
    }

    private fun refreshActiveChatSilent() {
        val chatId = activeChatId
        val client = tdClient ?: return
        if (chatId == 0L) return
        scope.launch {
            runCatching {
                val history = withTimeout(REQUEST_TIMEOUT_MS) {
                    client.send(TdApi.GetChatHistory(chatId, 0L, 0, 30, false))
                }
                val parsed = history.messages.orEmpty().map { parseMessage(it) }.sortedByDescending { it.id }
                withContext(Dispatchers.Main) {
                    messages = parsed
                    indexChatAudios(chatId, activeUsername.orEmpty(), activeChatTitle, parsed)
                }
            }
        }
    }

    fun sendUserMessage(text: String, onToast: (String) -> Unit) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val client = tdClient ?: return
        val chatId = activeChatId
        if (chatId == 0L || authPhase != TdAuthPhase.READY) return

        errorMessage = null
        infoBanner = null
        isBusy = true
        scope.launch {
            try {
                val content = TdApi.InputMessageText(TdApi.FormattedText(clean, emptyArray()), null, true)
                val sent = withTimeout(REQUEST_TIMEOUT_MS) {
                    client.send(TdApi.SendMessage(chatId, null, null, null, null, content))
                }
                val parsed = parseMessage(sent)
                withContext(Dispatchers.Main) {
                    if (messages.none { it.id == parsed.id }) {
                        messages = (messages + parsed).sortedByDescending { it.id }.take(40)
                    }
                    isBusy = false
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val err = formatTdError(e)
                withContext(Dispatchers.Main) {
                    isBusy = false
                    errorMessage = err
                    onToast(err)
                }
            }
        }
    }

    fun pressInlineButton(messageId: Long, button: TgInlineButton, onToast: (String) -> Unit) {
        if (button.isWebApp || !button.url.isNullOrBlank()) {
            val notice = "Este botón abre una web externa / Mini App no compatible directamente dentro del reproductor."
            infoBanner = notice
            onToast(notice)
            return
        }
        val data = button.callbackData ?: return
        val client = tdClient ?: return
        val chatId = activeChatId
        if (chatId == 0L || authPhase != TdAuthPhase.READY) return

        isBusy = true
        errorMessage = null
        infoBanner = null
        scope.launch {
            try {
                val answer = withTimeout(REQUEST_TIMEOUT_MS) {
                    client.send(
                        TdApi.GetCallbackQueryAnswer(
                            chatId,
                            messageId,
                            TdApi.CallbackQueryPayloadData(data)
                        )
                    )
                }
                withContext(Dispatchers.Main) {
                    isBusy = false
                    if (!answer.text.isNullOrBlank()) {
                        infoBanner = answer.text
                        onToast(answer.text)
                    }
                }
                refreshActiveChatSilent()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val err = formatTdError(e)
                withContext(Dispatchers.Main) {
                    isBusy = false
                    errorMessage = err
                    onToast(err)
                }
            }
        }
    }

    fun downloadAudioFile(
        audio: TgAudioAttachment,
        onToast: (String) -> Unit,
        onReadyToUse: (File) -> Unit
    ) {
        if (audio.isDownloaded && audio.localPath.isNotBlank()) {
            val existing = File(audio.localPath)
            if (existing.exists() && existing.length() > 128L) {
                onReadyToUse(existing)
                return
            }
        }
        val client = tdClient ?: return
        synchronized(pendingPlayCallbacks) {
            pendingPlayCallbacks[audio.fileId] = onReadyToUse
        }
        messages = messages.map { m ->
            if (m.audio?.fileId == audio.fileId) {
                m.copy(audio = m.audio.copy(isDownloading = true))
            } else m
        }
        scope.launch {
            try {
                val f = withTimeout(REQUEST_TIMEOUT_MS) {
                    client.send(TdApi.DownloadFile(audio.fileId, 32, 0L, 0L, false))
                }
                handleFileUpdate(f)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                synchronized(pendingPlayCallbacks) { pendingPlayCallbacks.remove(audio.fileId) }
                val err = formatTdError(e)
                withContext(Dispatchers.Main) {
                    messages = messages.map { m ->
                        if (m.audio?.fileId == audio.fileId) {
                            m.copy(audio = m.audio.copy(isDownloading = false))
                        } else m
                    }
                    errorMessage = err
                    onToast(err)
                }
            }
        }
    }

    fun cancelDownload(fileId: Int) {
        synchronized(pendingPlayCallbacks) { pendingPlayCallbacks.remove(fileId) }
        messages = messages.map { m ->
            if (m.audio?.fileId == fileId) {
                m.copy(audio = m.audio.copy(isDownloading = false))
            } else m
        }
        val client = tdClient ?: return
        scope.launch {
            runCatching { client.send(TdApi.CancelDownloadFile(fileId, false)) }
        }
    }

    private suspend fun handleFileUpdate(file: TdApi.File) {
        val local = file.local ?: return
        val downloaded = local.downloadedSize.coerceAtLeast(0L)
        val total = maxOf(file.expectedSize, file.size).coerceAtLeast(downloaded)
        val done = local.isDownloadingCompleted && !local.path.isNullOrBlank()
        val active = local.isDownloadingActive

        var callbackToRun: ((File) -> Unit)? = null
        withContext(Dispatchers.Main) {
            messages = messages.map { m ->
                val a = m.audio
                if (a != null && a.fileId == file.id) {
                    m.copy(
                        audio = a.copy(
                            sizeBytes = if (total > 0L) total else a.sizeBytes,
                            downloadedBytes = downloaded,
                            localPath = local.path ?: a.localPath,
                            isDownloading = active && !done,
                            isDownloaded = done
                        )
                    )
                } else if (a != null && a.coverThumbFileId == file.id && done) {
                    coverBitmapCache.remove(a.fileId)
                    m.copy(audio = a.copy(coverThumbPath = local.path ?: a.coverThumbPath))
                } else m
            }
            if (done) {
                discoveredAudios = discoveredAudios.map { d ->
                    if (d.audio.coverThumbFileId == file.id) {
                        coverBitmapCache.remove(d.audio.fileId)
                        d.copy(audio = d.audio.copy(coverThumbPath = local.path ?: d.audio.coverThumbPath))
                    } else d
                }
                appContext?.let { refreshCacheSize(it) }
                callbackToRun = synchronized(pendingPlayCallbacks) { pendingPlayCallbacks.remove(file.id) }
            }
        }
        callbackToRun?.let { cb ->
            val f = File(local.path)
            if (f.exists() && f.length() > 128L) {
                withContext(Dispatchers.Main) { cb(f) }
            }
        }
    }

    fun clearTempCache(context: Context, onToast: (String) -> Unit) {
        scope.launch {
            val base = File(context.applicationContext.filesDir, "$TD_DIR_NAME/files")
            var freed = 0L
            if (base.exists()) {
                listOf("documents", "music", "temp", "audio").forEach { sub ->
                    val d = File(base, sub)
                    if (d.exists()) {
                        d.walkBottomUp().forEach { f ->
                            if (f.isFile) {
                                freed += f.length()
                                runCatching { f.delete() }
                            }
                        }
                    }
                }
            }
            withContext(Dispatchers.Main) {
                messages = messages.map { m ->
                    val a = m.audio
                    if (a != null) m.copy(audio = a.copy(isDownloaded = false, downloadedBytes = 0L, localPath = ""))
                    else m
                }
                refreshCacheSize(context)
                val mb = String.format(java.util.Locale.US, "%.1f MB", freed / (1024.0 * 1024.0))
                onToast("Caché temporal limpiada ($mb liberados)")
            }
        }
    }

    fun refreshCacheSize(context: Context) {
        scope.launch {
            val base = File(context.applicationContext.filesDir, "$TD_DIR_NAME/files")
            var sum = 0L
            if (base.exists()) {
                base.walkTopDown().forEach { f -> if (f.isFile) sum += f.length() }
            }
            withContext(Dispatchers.Main) { tempCacheBytes = sum }
        }
    }

    fun shutdown() {
        shutdownInternal()
    }

    private fun shutdownInternal() {
        updatesJob?.cancel()
        updatesJob = null
        synchronized(pendingPlayCallbacks) { pendingPlayCallbacks.clear() }
        runCatching { tdClient?.close() }
        tdClient = null
    }

    private fun parseMessage(msg: TdApi.Message): TgChatMessage {
        var text = ""
        var audioAtt: TgAudioAttachment? = null
        when (val c = msg.content) {
            is TdApi.MessageText -> text = c.text?.text.orEmpty()
            is TdApi.MessageAudio -> {
                val a = c.audio
                val f = a?.audio
                val rawName = a?.fileName?.ifBlank { null }
                    ?: listOfNotNull(a?.performer?.takeIf { it.isNotBlank() }, a?.title?.takeIf { it.isNotBlank() })
                        .joinToString(" - ")
                        .ifBlank { "audio_${msg.id}.flac" }
                val ext = rawName.substringAfterLast('.', "").lowercase().ifBlank {
                    when {
                        a?.mimeType?.contains("flac", true) == true -> "flac"
                        a?.mimeType?.contains("wav", true) == true -> "wav"
                        a?.mimeType?.contains("opus", true) == true -> "opus"
                        a?.mimeType?.contains("mp4", true) == true -> "m4a"
                        else -> "mp3"
                    }
                }
                val finalName = if (rawName.contains('.')) rawName else "$rawName.$ext"
                if (f != null) {
                    val local = f.local
                    val thumbFile = a.externalAlbumCovers?.firstOrNull()?.file ?: a.albumCoverThumbnail?.file
                    if (thumbFile != null && thumbFile.local?.isDownloadingCompleted != true) {
                        val c = tdClient
                        if (c != null) scope.launch { runCatching { c.send(TdApi.DownloadFile(thumbFile.id, 4, 0L, 0L, false)) } }
                    }
                    audioAtt = TgAudioAttachment(
                        fileId = f.id,
                        fileName = finalName,
                        extension = ext.uppercase(),
                        sizeBytes = maxOf(f.expectedSize, f.size),
                        durationSec = a.duration,
                        performer = a.performer.orEmpty(),
                        title = a.title.orEmpty(),
                        localPath = local?.path.orEmpty(),
                        isDownloading = local?.isDownloadingActive == true,
                        isDownloaded = local?.isDownloadingCompleted == true && !local.path.isNullOrBlank(),
                        downloadedBytes = local?.downloadedSize ?: 0L,
                        coverThumbFileId = thumbFile?.id ?: 0,
                        coverThumbPath = thumbFile?.local?.path.orEmpty(),
                        miniThumbBytes = a.albumCoverMinithumbnail?.data
                    )
                }
                text = c.caption?.text.orEmpty()
            }
            is TdApi.MessageDocument -> {
                val d = c.document
                val f = d?.document
                val rawName = d?.fileName.orEmpty()
                val ext = rawName.substringAfterLast('.', "").lowercase()
                if (f != null && ext in AUDIO_EXTENSIONS) {
                    val local = f.local
                    val thumbFile = d.thumbnail?.file
                    if (thumbFile != null && thumbFile.local?.isDownloadingCompleted != true) {
                        val c = tdClient
                        if (c != null) scope.launch { runCatching { c.send(TdApi.DownloadFile(thumbFile.id, 4, 0L, 0L, false)) } }
                    }
                    audioAtt = TgAudioAttachment(
                        fileId = f.id,
                        fileName = rawName,
                        extension = ext.uppercase(),
                        sizeBytes = maxOf(f.expectedSize, f.size),
                        durationSec = 0,
                        performer = "",
                        title = rawName.substringBeforeLast('.'),
                        localPath = local?.path.orEmpty(),
                        isDownloading = local?.isDownloadingActive == true,
                        isDownloaded = local?.isDownloadingCompleted == true && !local.path.isNullOrBlank(),
                        downloadedBytes = local?.downloadedSize ?: 0L,
                        coverThumbFileId = thumbFile?.id ?: 0,
                        coverThumbPath = thumbFile?.local?.path.orEmpty(),
                        miniThumbBytes = d.minithumbnail?.data
                    )
                }
                text = c.caption?.text.orEmpty()
            }
            else -> {}
        }
        return TgChatMessage(
            id = msg.id,
            isOutgoing = msg.isOutgoing,
            dateEpochSec = msg.date,
            text = text,
            audio = audioAtt,
            inlineRows = parseInlineMarkup(msg.replyMarkup)
        )
    }

    private fun parseInlineMarkup(markup: TdApi.ReplyMarkup?): List<List<TgInlineButton>> {
        val kb = markup as? TdApi.ReplyMarkupInlineKeyboard ?: return emptyList()
        return kb.rows.orEmpty().mapNotNull { row ->
            val btns = row.orEmpty().mapNotNull { b ->
                val label = b?.text?.trim().orEmpty()
                if (label.isEmpty()) return@mapNotNull null
                when (val t = b.type) {
                    is TdApi.InlineKeyboardButtonTypeCallback ->
                        TgInlineButton(text = label, callbackData = t.data)
                    is TdApi.InlineKeyboardButtonTypeCallbackWithPassword ->
                        TgInlineButton(text = label, callbackData = t.data)
                    is TdApi.InlineKeyboardButtonTypeWebApp ->
                        TgInlineButton(text = label, url = t.url, isWebApp = true)
                    is TdApi.InlineKeyboardButtonTypeUrl ->
                        TgInlineButton(text = label, url = t.url, isWebApp = false)
                    else -> null
                }
            }
            btns.takeIf { it.isNotEmpty() }
        }
    }

    private fun formatTdError(e: Throwable): String {
        if (e is TdException) {
            if (e.isFloodWait) {
                return "Demasiadas peticiones (FloodWait). Espera ${e.floodWaitSeconds} s."
            }
            return e.message
        }
        if (e is kotlinx.coroutines.TimeoutCancellationException) {
            return "Tiempo de espera agotado. Intenta de nuevo."
        }
        return e.message?.take(140) ?: "Error inesperado"
    }
}
